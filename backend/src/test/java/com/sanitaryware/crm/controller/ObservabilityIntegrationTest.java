package com.sanitaryware.crm.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.security.TenantUserDetails;
import com.sanitaryware.crm.service.PdfGeneratorService;
import com.sanitaryware.crm.service.ReportService;
import io.sentry.Sentry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
class ObservabilityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PdfGeneratorService pdfGeneratorService;
    @Autowired private ReportService reportService;

    @Test
    void echoesXRequestIdAndIncludesRequestIdInApiErrors() throws Exception {
        TenantUserDetails adminPrincipal = new TenantUserDetails(
                "obs_admin", "unused", true, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")), 1L);
        MvcResult result = mockMvc.perform(get("/api/customers/99999999")
                        .with(SecurityMockMvcRequestPostProcessors.user(adminPrincipal))
                        .header("X-Request-Id", "req-trace-98765"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Request-Id", "req-trace-98765"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals("req-trace-98765", body.get("requestId").asText());

        // Generates a valid UUID when header is omitted or unsafe
        MvcResult generated = mockMvc.perform(get("/api/health")
                        .header("X-Request-Id", "bad header\nwith spaces"))
                .andExpect(status().isOk())
                .andReturn();
        String assignedId = generated.getResponse().getHeader("X-Request-Id");
        assertNotNull(assignedId);
        assertFalse(assignedId.contains("bad header"));
    }

    @Test
    @WithMockUser(username = "obs_admin", roles = "ADMIN")
    void actuatorPrometheusExposesPdfReportAndLoginTimers() throws Exception {
        assertFalse(Sentry.isEnabled(), "Sentry must remain disabled when SENTRY_DSN is blank");

        // Trigger login timer
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"missing_obs_user\",\"password\":\"WrongPass1!\"}"))
                .andExpect(status().isUnauthorized());

        // Trigger report timer
        TenantContext.runWithStore(1L, () ->
                reportService.getSalesSummary(LocalDate.now().minusDays(7), LocalDate.now(), null, null));

        // Trigger PDF generation timer
        Customer customer = new Customer();
        customer.setName("Obs Customer");
        customer.setPhoneNumber("9876501234");
        Quotation quotation = new Quotation();
        quotation.setStoreId(1L);
        quotation.setQuotationNumber("QT-OBS-1");
        quotation.setQuotationDate(LocalDate.now());
        quotation.setValidUntil(LocalDate.now().plusDays(15));
        quotation.setCustomer(customer);
        quotation.setSubtotal(BigDecimal.valueOf(1000));
        quotation.setTaxPercentage(BigDecimal.valueOf(18));
        quotation.setTaxAmount(BigDecimal.valueOf(180));
        quotation.setTotal(BigDecimal.valueOf(1180));
        quotation.setItems(List.of());
        byte[] pdf = pdfGeneratorService.generateQuotationPdf(quotation);
        assertTrue(pdf.length > 0);

        MvcResult prom = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();

        String metrics = prom.getResponse().getContentAsString();
        assertTrue(metrics.contains("crm_pdf_generation_seconds"), "Missing PDF timer metric");
        assertTrue(metrics.contains("crm_report_generation_seconds"), "Missing report timer metric");
        assertTrue(metrics.contains("crm_auth_login_seconds"), "Missing login timer metric");
    }
}
