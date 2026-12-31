package com.sciencebot.pos.stores;

import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import com.sciencebot.pos.stores.internal.repositories.PlanExtraPackRepository;
import com.sciencebot.pos.stores.internal.repositories.PlanRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The plan catalog endpoints against the real facade and database (the schema keeps the unique key of V51). */
@SpringBootTest
class PlanCatalogEndpointsIntegrationTest {

    private static final String CODE = "ZZTESTPLAN";
    private static final String PLAN = "$[?(@.code=='" + CODE + "')]";

    @Autowired private WebApplicationContext context;
    @Autowired private PlanRepository planRepository;
    @Autowired private PlanExtraPackRepository packRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        cleanUp();
        PlanEntity plan = new PlanEntity();
        plan.setCode(CODE);
        plan.setName("Plan de prueba");
        plan.setMaxAdditionalUsers(2);
        plan.setSortOrder(9999);
        plan.setIncludedDocumentsPerYear(300);
        plan.setBillingIncluded(true);
        planRepository.saveAndFlush(plan);
        packRepository.saveAndFlush(pack(140, "60000.00"));
        packRepository.saveAndFlush(pack(60, "26000.00"));
    }

    @AfterEach
    void cleanUp() {
        packRepository.deleteAll(packRepository.findByPlanCodeOrderByDocumentsAsc(CODE));
        planRepository.findById(CODE).ifPresent(planRepository::delete);
        planRepository.flush();
    }

    private static PlanExtraPack pack(int documents, String price) {
        PlanExtraPack pack = new PlanExtraPack();
        pack.setPlanCode(CODE);
        pack.setDocuments(documents);
        pack.setPrice(new BigDecimal(price));
        return pack;
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void getBackofficePlans_returnsDocumentsBillingAndTheOrderedPacks() throws Exception {
        mockMvc.perform(get("/api/v1/backoffice/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PLAN + ".includedDocumentsPerYear").value(300))
                .andExpect(jsonPath(PLAN + ".billingIncluded").value(true))
                .andExpect(jsonPath(PLAN + ".extraPacks[0].documents").value(60))
                .andExpect(jsonPath(PLAN + ".extraPacks[0].price").value(26000.0))
                .andExpect(jsonPath(PLAN + ".extraPacks[1].documents").value(140));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void putReplacesEverything_includingAPackWithTheSameDocuments_andTheListingReadsItBack() throws Exception {
        String body = "{\"name\":\"  Renombrado  \",\"maxAdditionalUsers\":7,\"monthlyPrice\":10000.50,"
                + "\"yearlyPrice\":null,\"includedDocumentsPerYear\":null,\"billingIncluded\":false,"
                + "\"extraPacks\":[{\"documents\":60,\"price\":27000},{\"documents\":200,\"price\":90000}]}";

        mockMvc.perform(put("/api/v1/backoffice/plans/ " + CODE.toLowerCase() + " ").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(CODE))
                .andExpect(jsonPath("$.name").value("Renombrado"))
                .andExpect(jsonPath("$.maxActiveUsers").value(8))
                .andExpect(jsonPath("$.includedDocumentsPerYear").doesNotExist())
                .andExpect(jsonPath("$.billingIncluded").value(false))
                .andExpect(jsonPath("$.extraPacks.length()").value(2));

        mockMvc.perform(get("/api/v1/backoffice/plans"))
                .andExpect(jsonPath(PLAN + ".name").value("Renombrado"))
                .andExpect(jsonPath(PLAN + ".monthlyPrice").value(10000.5))
                .andExpect(jsonPath(PLAN + ".billingIncluded").value(false))
                .andExpect(jsonPath(PLAN + ".extraPacks[0].documents").value(60))
                .andExpect(jsonPath(PLAN + ".extraPacks[0].price").value(27000.0))
                .andExpect(jsonPath(PLAN + ".extraPacks[1].documents").value(200));
        assertEquals(2, packRepository.findByPlanCodeOrderByDocumentsAsc(CODE).size());
        assertEquals(9999, planRepository.findById(CODE).orElseThrow().getSortOrder());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void putWithNoPacksRemovesThem_andAnUnknownPlanIs404() throws Exception {
        String body = "{\"name\":\"Sin paquetes\",\"maxAdditionalUsers\":2,\"includedDocumentsPerYear\":300,\"billingIncluded\":true,\"extraPacks\":[]}";

        mockMvc.perform(put("/api/v1/backoffice/plans/" + CODE).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraPacks.length()").value(0));
        assertEquals(0, packRepository.findByPlanCodeOrderByDocumentsAsc(CODE).size());

        mockMvc.perform(put("/api/v1/backoffice/plans/NOPE").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }
}
