package com.sciencebot.pos.stores;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plan editor (SUPER_ADMIN) and the store-side plan catalog (ADMINISTRATOR). */
@SpringBootTest
class PlanControllerSecurityTest {

    private static final String PUT_URL = "/api/v1/backoffice/plans/PRO";

    /** A valid body, field by field, as raw JSON literals; each invalid case overrides or removes one field. */
    private static final Map<String, String> VALID = new LinkedHashMap<>();
    static {
        VALID.put("name", "\"Profesional\"");
        VALID.put("maxAdditionalUsers", "10");
        VALID.put("monthlyPrice", "89900.50");
        VALID.put("yearlyPrice", "null");
        VALID.put("includedDocumentsPerYear", "1500");
        VALID.put("billingIncluded", "true");
        VALID.put("extraPacks", "[{\"documents\":60,\"price\":26000},{\"documents\":140,\"price\":60000.50}]");
    }

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @MockitoBean
    private StoreFacade storeFacade;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    /** The valid body with {@code field} replaced by {@code rawJson}, or removed when {@code rawJson} is null. */
    private static String body(String field, String rawJson) {
        Map<String, String> fields = new LinkedHashMap<>(VALID);
        if (field != null) {
            if (rawJson == null) {
                fields.remove(field);
            } else {
                fields.put(field, rawJson);
            }
        }
        return fields.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String packs(int count) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            sb.append(i > 1 ? "," : "").append("{\"documents\":").append(i * 10).append(",\"price\":1}");
        }
        return sb.append("]").toString();
    }

    private PlanDto proDto() {
        return new PlanDto("PRO", "Profesional", 10, 11, new BigDecimal("89900.50"), null, 1500, true,
                List.of(new PlanExtraPackDto(60, new BigDecimal("26000")), new PlanExtraPackDto(140, new BigDecimal("60000.50"))));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_updatesThePlan_andTheFacadeGetsTheWholeCommand() throws Exception {
        when(storeFacade.updatePlan(eq("PRO"), any())).thenReturn(proDto());

        mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(body(null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PRO"))
                .andExpect(jsonPath("$.name").value("Profesional"))
                .andExpect(jsonPath("$.maxActiveUsers").value(11))
                .andExpect(jsonPath("$.monthlyPrice").value(89900.50))
                .andExpect(jsonPath("$.yearlyPrice").doesNotExist())
                .andExpect(jsonPath("$.includedDocumentsPerYear").value(1500))
                .andExpect(jsonPath("$.billingIncluded").value(true))
                .andExpect(jsonPath("$.extraPacks.length()").value(2))
                .andExpect(jsonPath("$.extraPacks[0].documents").value(60))
                .andExpect(jsonPath("$.extraPacks[1].price").value(60000.50));
        verify(storeFacade).updatePlan("PRO", new UpdatePlanCommand("Profesional", 10, new BigDecimal("89900.50"), null,
                1500, true, List.of(new UpdatePlanCommand.ExtraPack(60, new BigDecimal("26000")),
                        new UpdatePlanCommand.ExtraPack(140, new BigDecimal("60000.50")))));
    }

    @Test
    @WithMockUser(roles = {"ADMINISTRATOR", "SUPERVISOR", "SELLER"})
    void nonSuperAdmin_cannotUpdateThePlan() throws Exception {
        mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(body(null, null)))
                .andExpect(status().isForbidden());
        verify(storeFacade, never()).updatePlan(any(), any());
    }

    @Test
    void unauthenticated_cannotUpdateThePlan() throws Exception {
        mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(body(null, null)))
                .andExpect(status().is4xxClientError());
        verify(storeFacade, never()).updatePlan(any(), any());
    }

    private static Arguments valid(String label, String field, String rawJson) {
        return Arguments.of(label, body(field, rawJson));
    }

    private static String withoutBilling(String body) {
        return body.replace("\"billingIncluded\":true", "\"billingIncluded\":false");
    }

    static Stream<Arguments> boundaryBodies() {
        return Stream.of(
                valid("name 50 chars", "name", "\"" + "n".repeat(50) + "\""),
                valid("users 0", "maxAdditionalUsers", "0"),
                valid("users 1000", "maxAdditionalUsers", "1000"),
                valid("monthly 0", "monthlyPrice", "0"),
                valid("monthly 10 integers and 2 decimals", "monthlyPrice", "9999999999.99"),
                valid("monthly null", "monthlyPrice", "null"),
                valid("yearly 0", "yearlyPrice", "0"),
                valid("yearly 10 integers and 2 decimals", "yearlyPrice", "9999999999.99"),
                valid("yearly missing", "yearlyPrice", null),
                valid("documents 0", "includedDocumentsPerYear", "0"),
                valid("documents 1000000", "includedDocumentsPerYear", "1000000"),
                Arguments.of("documents null without billing", withoutBilling(body("includedDocumentsPerYear", "null"))),
                Arguments.of("documents missing without billing", withoutBilling(body("includedDocumentsPerYear", null))),
                valid("billing false", "billingIncluded", "false"),
                valid("packs missing", "extraPacks", null),
                valid("packs null", "extraPacks", "null"),
                valid("packs empty", "extraPacks", "[]"),
                valid("5 packs", "extraPacks", packs(5)),
                valid("pack documents 1 and price 0", "extraPacks", "[{\"documents\":1,\"price\":0}]"),
                valid("pack documents 1000000", "extraPacks", "[{\"documents\":1000000,\"price\":9999999999.99}]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("boundaryBodies")
    @WithMockUser(roles = "SUPER_ADMIN")
    void boundaryValues_areAccepted(String label, String body) throws Exception {
        when(storeFacade.updatePlan(eq("PRO"), any())).thenReturn(proDto());

        mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private static Arguments invalid(String label, String field, String rawJson, String messageFragment) {
        return Arguments.of(label, body(field, rawJson), messageFragment);
    }

    static Stream<Arguments> invalidBodies() {
        String twoSame = "[{\"documents\":60,\"price\":1},{\"documents\":60,\"price\":2}]";
        return Stream.of(
                invalid("name empty", "name", "\"\"", "El nombre del plan es obligatorio"),
                invalid("name blank", "name", "\"   \"", "El nombre del plan es obligatorio"),
                invalid("name null", "name", "null", "El nombre del plan es obligatorio"),
                invalid("name missing", "name", null, "El nombre del plan es obligatorio"),
                invalid("name 51 chars", "name", "\"" + "n".repeat(51) + "\"", "hasta 50 caracteres"),
                invalid("users -1", "maxAdditionalUsers", "-1", "entre 0 y 1000"),
                invalid("users 1001", "maxAdditionalUsers", "1001", "entre 0 y 1000"),
                invalid("users null", "maxAdditionalUsers", "null", "límite de usuarios adicionales es obligatorio"),
                invalid("users missing", "maxAdditionalUsers", null, "límite de usuarios adicionales es obligatorio"),
                invalid("monthly negative", "monthlyPrice", "-1", "precio mensual no puede ser negativo"),
                invalid("monthly 3 decimals", "monthlyPrice", "1.123", "precio mensual admite hasta 10 enteros y 2 decimales"),
                invalid("monthly 11 integer digits", "monthlyPrice", "12345678901", "precio mensual admite hasta 10 enteros y 2 decimales"),
                invalid("yearly negative", "yearlyPrice", "-1", "precio anual no puede ser negativo"),
                invalid("yearly 3 decimals", "yearlyPrice", "10.123", "precio anual admite hasta 10 enteros y 2 decimales"),
                invalid("yearly 11 integer digits", "yearlyPrice", "12345678901", "precio anual admite hasta 10 enteros y 2 decimales"),
                invalid("documents -1", "includedDocumentsPerYear", "-1", "entre 0 y 1000000"),
                invalid("documents 1000001", "includedDocumentsPerYear", "1000001", "entre 0 y 1000000"),
                invalid("documents null with billing", "includedDocumentsPerYear", "null", "cuántos documentos incluye por año"),
                invalid("documents missing with billing", "includedDocumentsPerYear", null, "cuántos documentos incluye por año"),
                invalid("billing null", "billingIncluded", "null", "incluye facturación electrónica"),
                invalid("billing missing", "billingIncluded", null, "incluye facturación electrónica"),
                invalid("6 packs", "extraPacks", packs(6), "hasta 5 paquetes"),
                invalid("pack documents 0", "extraPacks", "[{\"documents\":0,\"price\":1}]", "entre 1 y 1000000"),
                invalid("pack documents 1000001", "extraPacks", "[{\"documents\":1000001,\"price\":1}]", "entre 1 y 1000000"),
                invalid("pack documents missing", "extraPacks", "[{\"price\":1}]", "cantidad de documentos del paquete es obligatoria"),
                invalid("pack price negative", "extraPacks", "[{\"documents\":60,\"price\":-1}]", "precio del paquete no puede ser negativo"),
                invalid("pack price 3 decimals", "extraPacks", "[{\"documents\":60,\"price\":1.123}]", "precio del paquete admite hasta 10 enteros y 2 decimales"),
                invalid("pack price 11 integer digits", "extraPacks", "[{\"documents\":60,\"price\":12345678901}]", "precio del paquete admite hasta 10 enteros y 2 decimales"),
                invalid("pack price missing", "extraPacks", "[{\"documents\":60}]", "precio del paquete es obligatorio"),
                invalid("null pack", "extraPacks", "[null]", "paquete adicional no puede ser nulo"),
                invalid("duplicate pack documents", "extraPacks", twoSame, "Los paquetes no pueden repetir la cantidad de documentos"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    @WithMockUser(roles = "SUPER_ADMIN")
    void invalidInput_isRefusedWith400AndASpanishMessage_andNeverReachesTheFacade(String label, String body, String fragment) throws Exception {
        mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(fragment)));
        verify(storeFacade, never()).updatePlan(any(), any());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void emptyBodyOrMalformedTypes_areRefusedWith400() throws Exception {
        for (String bad : new String[]{"{}", "[]", "{\"name\":\"X\",\"maxAdditionalUsers\":\"many\",\"billingIncluded\":true}"}) {
            mockMvc.perform(put(PUT_URL).contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
        }
        verify(storeFacade, never()).updatePlan(any(), any());
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void superAdmin_listsThePlansWithTheCatalogFields() throws Exception {
        when(storeFacade.listPlans()).thenReturn(List.of(proDto()));

        mockMvc.perform(get("/api/v1/backoffice/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].includedDocumentsPerYear").value(1500))
                .andExpect(jsonPath("$[0].billingIncluded").value(true))
                .andExpect(jsonPath("$[0].extraPacks[1].documents").value(140));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_readsTheStorePlanCatalog_withTheCatalogFields() throws Exception {
        when(storeFacade.getOwnPlanCatalog()).thenReturn(new StorePlanCatalogDto("BASIC",
                List.of(new PlanDto("BASIC", "Emprendedor", 1, 2, null, null, null, false, List.of()), proDto())));

        mockMvc.perform(get("/api/v1/stores/me/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentPlanCode").value("BASIC"))
                .andExpect(jsonPath("$.plans[0].maxActiveUsers").value(2))
                .andExpect(jsonPath("$.plans[0].includedDocumentsPerYear").doesNotExist())
                .andExpect(jsonPath("$.plans[0].billingIncluded").value(false))
                .andExpect(jsonPath("$.plans[0].extraPacks.length()").value(0))
                .andExpect(jsonPath("$.plans[1].extraPacks[0].price").value(26000));
    }

    @Test
    @WithMockUser(roles = {"SELLER", "SUPERVISOR"})
    void otherRoles_cannotReadTheStorePlanCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/stores/me/plans")).andExpect(status().isForbidden());
        verify(storeFacade, never()).getOwnPlanCatalog();
    }

    @Test
    @WithMockUser(roles = {"SELLER", "SUPERVISOR", "ADMINISTRATOR"})
    void nonSuperAdmin_cannotListTheBackofficePlans() throws Exception {
        mockMvc.perform(get("/api/v1/backoffice/plans")).andExpect(status().isForbidden());
        verify(storeFacade, never()).listPlans();
    }

    @Test
    void updatePlan_requiresSuperAdminAtMethodLevel() throws NoSuchMethodException {
        var method = com.sciencebot.pos.stores.internal.controllers.StoreController.class
                .getMethod("updatePlan", String.class, UpdatePlanCommand.class);

        assertEquals("hasRole('SUPER_ADMIN')", method.getAnnotation(PreAuthorize.class).value());
    }
}
