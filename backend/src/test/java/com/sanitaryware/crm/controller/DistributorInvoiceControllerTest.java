package com.sanitaryware.crm.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.dto.DistributorInvoiceConfirmRequest;
import com.sanitaryware.crm.dto.DistributorInvoiceDTO;
import com.sanitaryware.crm.dto.DistributorInvoicePreviewResponse;
import com.sanitaryware.crm.exception.GlobalExceptionHandler;
import com.sanitaryware.crm.security.CustomUserDetailsService;
import com.sanitaryware.crm.security.JwtTokenProvider;
import com.sanitaryware.crm.security.TokenRevocationService;
import com.sanitaryware.crm.service.DistributorInvoicePdfService;
import com.sanitaryware.crm.service.DistributorService;
import com.sanitaryware.crm.web.PaginationFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {DistributorInvoiceController.class, DistributorController.class})
@Import({DistributorInvoiceControllerTest.TestSecurityConfig.class, GlobalExceptionHandler.class, PaginationFactory.class})
class DistributorInvoiceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private DistributorInvoicePdfService distributorInvoicePdfService;

    @MockBean
    private DistributorService distributorService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private TokenRevocationService tokenRevocationService;

    @MockBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    @WithMockUser(roles = "WAREHOUSE")
    void warehouseCanListActiveDistributorsAndPreviewConfirmDistributorInvoices() throws Exception {
        when(distributorService.getAllActiveDistributors()).thenReturn(List.of());
        when(distributorInvoicePdfService.previewInvoice(eq(10L), any(), any(), any()))
                .thenReturn(DistributorInvoicePreviewResponse.builder()
                        .brandId(10L)
                        .brandName("Parryware")
                        .totalParsedLines(1)
                        .matchedLinesCount(1)
                        .totalQuantity(5)
                        .build());

        mockMvc.perform(get("/api/distributors/active"))
                .andExpect(status().isOk());

        MockMultipartFile file = new MockMultipartFile(
                "file", "invoice.pdf", "application/pdf", "%PDF-1.4".getBytes());

        mockMvc.perform(multipart("/api/distributor-invoices/preview")
                        .file(file)
                        .param("brandId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brandId").value(10));

        DistributorInvoiceConfirmRequest confirmReq = DistributorInvoiceConfirmRequest.builder()
                .brandId(10L)
                .invoiceNumber("INV-100")
                .items(List.of(DistributorInvoiceConfirmRequest.ConfirmLine.builder()
                        .productId(101L)
                        .productName("Extension Nipple")
                        .quantity(5)
                        .unitRate(new BigDecimal("1000.00"))
                        .storeDiscountPercentage(new BigDecimal("25.00"))
                        .build()))
                .build();

        when(distributorInvoicePdfService.confirmInvoice(any()))
                .thenReturn(DistributorInvoiceDTO.builder()
                        .id(901L)
                        .brandId(10L)
                        .totalItems(1)
                        .totalQuantity(5)
                        .build());

        mockMvc.perform(post("/api/distributor-invoices/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(901));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void managerCanListDistributorInvoices() throws Exception {
        when(distributorInvoicePdfService.getInvoices(any())).thenReturn(new PageImpl<>(List.of()));
        mockMvc.perform(get("/api/distributor-invoices?page=0&size=20"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "SALES")
    void salesIsDeniedDistributorInvoicesAndDistributors() throws Exception {
        mockMvc.perform(get("/api/distributors/active"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/distributor-invoices"))
                .andExpect(status().isForbidden());
    }

    @TestConfiguration
    @EnableMethodSecurity
    static class TestSecurityConfig {
        @Bean
        SecurityFilterChain testSecurityFilterChain(HttpSecurity http) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                    .build();
        }
    }
}
