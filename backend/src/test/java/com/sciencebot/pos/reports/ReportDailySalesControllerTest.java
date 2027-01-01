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
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /api/v1/reports/daily-sales: administrator only (money figures, like /reports/sales). */
@SpringBootTest
class ReportDailySalesControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @MockitoBean
    private ReportService reportService;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private static final String URL = "/api/v1/reports/daily-sales?dateFrom=2026-12-30&dateTo=2026-12-31";

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void administrator_getsTheSummary() throws Exception {
        LocalDate from = LocalDate.of(2026, 12, 30);
        LocalDate to = LocalDate.of(2026, 12, 31);
        when(reportService.getDailySalesReport(from, to)).thenReturn(new DailySalesReportDto(
                from, to, 3, new BigDecimal("35000"), BigDecimal.ZERO, new BigDecimal("35000"),
                Map.of("CASH", new BigDecimal("35000")), List.of()));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salesCount").value(3))
                .andExpect(jsonPath("$.netTotal").value(35000));
    }

    @Test
    @WithMockUser(roles = "SUPERVISOR")
    void supervisor_isForbidden() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());
        verify(reportService, never()).getDailySalesReport(any(), any());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void seller_isForbidden() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isForbidden());
        verify(reportService, never()).getDailySalesReport(any(), any());
    }
}
