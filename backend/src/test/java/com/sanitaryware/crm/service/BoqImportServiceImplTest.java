package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.BoqImportResponseDTO;
import com.sanitaryware.crm.dto.BoqItemMatchDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.service.impl.BoqImportServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BoqImportServiceImplTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private BoqImportServiceImpl boqImportService;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void parseAndMatchBoq_NormalizesPunctuationParenthesesAndQtyInStoreScope() {
        TenantContext.setStoreId(42L);

        Brand cera = new Brand();
        cera.setName("Cera");
        Category wc = new Category();
        wc.setName("Closets");

        Product closet = new Product();
        closet.setId(101L);
        closet.setStoreId(42L);
        closet.setSku("CERA-WH-901");
        closet.setName("Wall Hung Closet (Rimless)");
        closet.setBrand(cera);
        closet.setCategory(wc);
        closet.setSellingPrice(new BigDecimal("11500.00"));
        closet.setIsActive(true);
        closet.setStockQuantity(12);

        Product pipe = new Product();
        pipe.setId(102L);
        pipe.setStoreId(42L);
        pipe.setSku("SUP-SDR11-C1");
        pipe.setName("Pipe SDR 11 (Class 1) 3 mtr length");
        pipe.setBrand(cera);
        pipe.setCategory(wc);
        pipe.setSellingPrice(new BigDecimal("420.00"));
        pipe.setIsActive(true);
        pipe.setStockQuantity(40);

        when(productRepository.findByStoreId(42L)).thenReturn(List.of(closet, pipe));

        String boqText = String.join("\n",
                "1. Wall Hung Closet Rimless - Qty: 2 pcs",
                "2. Pipe SDR 11 Class 1 3 mtr length - Qty: 5 pcs");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "contractor-boq.txt",
                "text/plain",
                boqText.getBytes(StandardCharsets.UTF_8));

        BoqImportResponseDTO response = boqImportService.parseAndMatchBoq(file);

        assertEquals(2, response.getTotalRows());
        assertEquals(0, response.getUnmatchedCount());
        assertEquals(2, response.getMatchedCount() + response.getFuzzyCount());

        BoqItemMatchDTO first = response.getItems().get(0);
        assertEquals(101L, first.getMatchedProductId());
        assertEquals(2, first.getRequestedQuantity());
        assertNotNull(first.getCandidateOptions());

        BoqItemMatchDTO second = response.getItems().get(1);
        assertEquals(102L, second.getMatchedProductId());
        assertEquals(5, second.getRequestedQuantity());
        assertNotNull(second.getCandidateOptions());

        verify(productRepository).findByStoreId(eq(42L));
    }
}
