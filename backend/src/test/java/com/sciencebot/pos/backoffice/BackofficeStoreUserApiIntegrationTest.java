package com.sciencebot.pos.backoffice;

import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.UpdateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SUPER_ADMIN creating the users of a store, through the real HTTP layer, security and database. */
@SpringBootTest
@Transactional
class BackofficeStoreUserApiIntegrationTest {

    private static final String URL = "/api/v1/backoffice/users";

    @Autowired private StoreFacade storeFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;
    private Long storeId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        storeId = storeFacade.createStore(new CreateStoreCommand("Tienda usuarios", null, null,
                "usuarios@backoffice.test", null, null, null)).id();
    }

    private ResultActions create(String username, String email, String role, Long store) throws Exception {
        String body = "{\"fullName\":\"Ana Perez\",\"username\":\"" + username + "\",\"email\":"
                + (email == null ? "null" : "\"" + email + "\"")
                + ",\"password\":\"Clave1234\",\"role\":\"" + role + "\",\"storeId\":" + store + "}";
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions createWithDocument(String username, String type, String number) throws Exception {
        String body = "{\"fullName\":\"Ana Perez\",\"username\":\"" + username + "\",\"email\":\"" + username
                + "@backoffice.test\",\"password\":\"Clave1234\",\"role\":\"SELLER\",\"storeId\":" + storeId
                + ",\"documentType\":\"" + type + "\",\"documentNumber\":\"" + number + "\"}";
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void documentIsStored_listedAndSearchable() throws Exception {
        createWithDocument("doc.bo", "cc", " 1020304050 ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentType").value("CC"))
                .andExpect(jsonPath("$.documentNumber").value("1020304050"));

        mockMvc.perform(get(URL).param("q", "1020304050"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].documentType").value("CC"))
                .andExpect(jsonPath("$.content[0].documentNumber").value("1020304050"));
    }

    @ParameterizedTest
    @CsvSource({"CC,''", "'',123456", "XX,123456", "CC,12", "CC,12 34", "CC,123456789012345678901"})
    @WithMockUser(roles = "SUPER_ADMIN")
    void invalidDocument_isRefused(String type, String number) throws Exception {
        createWithDocument("bad.bo", type, number).andExpect(status().isBadRequest());

        assertFalse(userFacade.findByUsername("bad.bo").isPresent());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void update_keepsTheDocumentWhenOmitted_andClearsItWhenBlank() throws Exception {
        createWithDocument("upd.bo", "CE", "AB12345").andExpect(status().isCreated());
        Long id = userFacade.findByUsername("upd.bo").orElseThrow().id();

        userFacade.updateUser(id, new UpdateUserCommand("Ana P", "upd.bo@backoffice.test", "SELLER"));
        assertEquals("AB12345", userFacade.getById(id).documentNumber());

        userFacade.updateUser(id, new UpdateUserCommand("Ana P", "upd.bo@backoffice.test", "SELLER", "", ""));
        assertNull(userFacade.getById(id).documentType());
        assertNull(userFacade.getById(id).documentNumber());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMINISTRATOR", "SELLER"})
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_createsAVerifiedUserInTheStore(String role) throws Exception {
        create("ana.bo", "ana@backoffice.test", role, storeId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.storeId").value(storeId));

        assertTrue(userFacade.findByUsername("ana.bo").isPresent());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdminRole_isRefused() throws Exception {
        create("root.bo", "root@backoffice.test", "SUPER_ADMIN", null).andExpect(status().isBadRequest());

        assertFalse(userFacade.findByUsername("root.bo").isPresent());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void unknownStore_isRefusedWith404() throws Exception {
        create("ghost.bo", "ghost@backoffice.test", "SELLER", 999999L).andExpect(status().isNotFound());

        assertFalse(userFacade.findByUsername("ghost.bo").isPresent());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void missingEmail_isRefused() throws Exception {
        create("noemail.bo", null, "SELLER", storeId).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = {"ADMINISTRATOR", "SUPERVISOR", "SELLER"})
    void otherRoles_areForbidden() throws Exception {
        create("intruso.bo", "intruso@backoffice.test", "SELLER", storeId).andExpect(status().isForbidden());

        assertFalse(userFacade.findByUsername("intruso.bo").isPresent());
    }
}
