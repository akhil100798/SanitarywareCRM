package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.CatalogVersion;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.ProductPriceHistory;
import com.sanitaryware.crm.repository.CatalogVersionRepository;
import com.sanitaryware.crm.repository.ProductPriceHistoryRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.service.impl.CatalogVersionServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogVersionServiceImplTest {

    @Mock
    private CatalogVersionRepository catalogVersionRepository;

    @Mock
    private ProductPriceHistoryRepository productPriceHistoryRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private AuditService auditService;

    @InjectMocks
    private CatalogVersionServiceImpl catalogVersionService;

    @BeforeEach
    void setUpTenant() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDownTenant() {
        TenantContext.clear();
    }

    @Test
    void generatePriceRevisionCsv_SanitizesFormulasAndEscapesQuotes() {
        CatalogVersion version = CatalogVersion.builder()
                .id(10L)
                .status("=ACTIVE")
                .build();

        Product maliciousProduct1 = new Product();
        maliciousProduct1.setName("+SUM(1,2) \"Quoted\" Sink");

        Product maliciousProduct2 = new Product();
        maliciousProduct2.setName("-1+1 Basin");

        Product maliciousProduct3 = new Product();
        maliciousProduct3.setName("@SUM(A1) Tap");

        ProductPriceHistory h1 = ProductPriceHistory.builder()
                .sku("=CMD|'/C calc'!A0")
                .product(maliciousProduct1)
                .changeType("+UPDATED")
                .oldMrp(new BigDecimal("100.00"))
                .newMrp(new BigDecimal("120.00"))
                .build();

        ProductPriceHistory h2 = ProductPriceHistory.builder()
                .sku("-SKU-2")
                .product(maliciousProduct2)
                .changeType("-UPDATED")
                .oldMrp(new BigDecimal("200.00"))
                .newMrp(new BigDecimal("150.00"))
                .build();

        ProductPriceHistory h3 = ProductPriceHistory.builder()
                .sku("@SKU-3")
                .product(maliciousProduct3)
                .changeType("CREATED")
                .oldMrp(BigDecimal.ZERO)
                .newMrp(new BigDecimal("500.00"))
                .build();

        when(catalogVersionRepository.findByIdAndStoreId(10L, 1L)).thenReturn(Optional.of(version));
        when(productPriceHistoryRepository.findByCatalogVersionIdOrderBySkuAsc(10L))
                .thenReturn(List.of(h1, h2, h3));

        String csv = new String(catalogVersionService.generatePriceRevisionCsv(10L), StandardCharsets.UTF_8);

        assertTrue(csv.contains("\"'=CMD|'/C calc'!A0\""));
        assertTrue(csv.contains("\"'+SUM(1,2) \"\"Quoted\"\" Sink\""));
        assertTrue(csv.contains("\"'+UPDATED\""));
        assertTrue(csv.contains("\"'-SKU-2\""));
        assertTrue(csv.contains("\"'-1+1 Basin\""));
        assertTrue(csv.contains("\"'-UPDATED\""));
        assertTrue(csv.contains("\"'@SKU-3\""));
        assertTrue(csv.contains("\"'@SUM(A1) Tap\""));
        assertTrue(csv.contains("\"'-25.0%\""));
        assertTrue(csv.contains("\"'=ACTIVE\""));
        assertFalse(csv.contains("\"=CMD"));
        assertFalse(csv.contains("\"+SUM"));
        assertFalse(csv.contains("\"-1+1"));
        assertFalse(csv.contains("\"@SUM"));
    }
}
