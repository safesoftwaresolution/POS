package com.sciencebot.pos.brochures;

import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Managing the catalog is for the store administrator; the public page needs no login and shows only the files. */
@SpringBootTest
class BrochureControllerSecurityTest {

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private BrochureFacade brochures;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_listsUploadsAndDeletes() throws Exception {
        when(brochures.list()).thenReturn(List.of(new BrochureFileDto(1L, "Lista", "https://cdn.test/a.pdf",
                "application/pdf", 3L, 1)));

        mockMvc.perform(get("/api/v1/brochures")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Lista"));
        mockMvc.perform(multipart("/api/v1/brochures").file(
                new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[] {1}))).andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/brochures/1")).andExpect(status().isNoContent());
        verify(brochures).delete(1L);
    }

    @Test
    @WithMockUser(roles = {"SUPERVISOR"})
    void supervisor_isForbiddenEverywhere() throws Exception {
        mockMvc.perform(get("/api/v1/brochures")).andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/v1/brochures").file(
                new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[] {1})))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/brochures/link/regenerate")).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/brochures/1")).andExpect(status().isForbidden());
        verify(brochures, never()).upload(any(), any());
        verify(brochures, never()).delete(any());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_isForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/brochures/link")).andExpect(status().isForbidden());
    }

    @Test
    void managementWithoutSession_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/brochures")).andExpect(status().isUnauthorized());
    }

    @Test
    void publicPage_needsNoLogin_andIsNeverCached() throws Exception {
        when(brochures.getPublic("abcdefghjkmn")).thenReturn(new PublicBrochureDto("Mi tienda",
                List.of(new PublicBrochureDto.File("Lista", "https://cdn.test/a.pdf", "application/pdf"))));

        mockMvc.perform(get("/api/v1/public/brochures/abcdefghjkmn"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.storeName").value("Mi tienda"))
                .andExpect(jsonPath("$.files[0].url").value("https://cdn.test/a.pdf"));
    }

    @Test
    void publicPage_ofAnUnknownCode_is404() throws Exception {
        when(brochures.getPublic("zzzzzzzzzzzz")).thenThrow(new EntityNotFoundException("x"));

        mockMvc.perform(get("/api/v1/public/brochures/zzzzzzzzzzzz")).andExpect(status().isNotFound());
    }
}
