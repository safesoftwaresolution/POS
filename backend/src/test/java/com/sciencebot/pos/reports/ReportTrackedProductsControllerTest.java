package com.sciencebot.pos.reports;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/v1/reports/tracked-products: only the administrator (money data, like /reports/sales); sellers only get today. */
@SpringBootTest
class ReportTrackedProductsControllerTest {

    private static final String URL = "/api/v1/reports/tracked-products";

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @MockitoBean
    private ReportService reportService;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_getsTheRows() throws Exception {
        when(reportService.getTrackedProductsRevenue(any(), any())).thenReturn(List.of(
                new TrackedProductRevenueDto(7L, "Volador", false, 7, 2,
                        new BigDecimal("7000.00"), new BigDecimal("1000.00"), new BigDecimal("6000.00"),
                        List.of(new TrackedProductPaymentDto("NEQUI", 2, new BigDecimal("6000.00"))),
                        List.of(new TrackedProductPresentationDto("Pack x6", 1)))));

        mockMvc.perform(get(URL).param("dateFrom", "2026-10-01T00:00:00").param("dateTo", "2026-10-31T23:59:59"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productId").value(7))
                .andExpect(jsonPath("$[0].productName").value("Volador"))
                .andExpect(jsonPath("$[0].quantitySold").value(7))
                .andExpect(jsonPath("$[0].salesCount").value(2))
                .andExpect(jsonPath("$[0].netAmount").value(6000.00))
                .andExpect(jsonPath("$[0].payments[0].method").value("NEQUI"))
                .andExpect(jsonPath("$[0].payments[0].salesCount").value(2))
                .andExpect(jsonPath("$[0].payments[0].amount").value(6000.00))
                .andExpect(jsonPath("$[0].presentations[0].name").value("Pack x6"))
                .andExpect(jsonPath("$[0].presentations[0].quantity").value(1));
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_isForbidden() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());
        verify(reportService, never()).getTrackedProductsRevenue(any(), any());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_isForbidden() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());
        verify(reportService, never()).getTrackedProductsRevenue(any(), any());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_getsOnlyTodayEvenWhenAskingForAnotherRange() throws Exception {
        LocalDate today = LocalDate.now();

        mockMvc.perform(get(URL + "/today").param("dateFrom", "2020-01-01T00:00:00").param("dateTo", "2020-12-31T23:59:59"))
                .andExpect(status().isOk());

        verify(reportService).getTrackedProductsRevenue(today.atStartOfDay(), today.atTime(23, 59, 59));
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_cannotUseTheSellerReceipt() throws Exception {
        mockMvc.perform(get(URL + "/today")).andExpect(status().isForbidden());
        verify(reportService, never()).getTrackedProductsRevenue(any(), any());
    }
}
