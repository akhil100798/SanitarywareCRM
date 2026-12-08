package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.DistributorInvoiceConfirmRequest;
import com.sanitaryware.crm.dto.DistributorInvoiceDTO;
import com.sanitaryware.crm.dto.DistributorInvoiceItemDTO;
import com.sanitaryware.crm.dto.DistributorInvoicePreviewResponse;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.DistributorInvoice;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.DistributorInvoiceRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DistributorInvoicePdfServiceTest {

    @Mock
    private BrandRepository brandRepository;
    @Mock
    private DistributorRepository distributorRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private DistributorInvoiceRepository distributorInvoiceRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private DistributorInvoicePdfService service;

    private Brand brand;
    private Category category;
    private Distributor distributor;
    private Product catalogOnlyProduct;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);

        brand = new Brand();
        brand.setId(10L);
        brand.setStoreId(1L);
        brand.setName("Parryware");

        category = new Category();
        category.setId(20L);
        category.setStoreId(1L);
        category.setName("Sanitaryware");

        distributor = new Distributor();
        distributor.setId(30L);
        distributor.setStoreId(1L);
        distributor.setName("Sri Balaji Distributors");
        distributor.setIsActive(true);

        catalogOnlyProduct = new Product();
        catalogOnlyProduct.setId(101L);
        catalogOnlyProduct.setStoreId(1L);
        catalogOnlyProduct.setBrand(brand);
        catalogOnlyProduct.setCategory(category);
        catalogOnlyProduct.setSku("T9830A1");
        catalogOnlyProduct.setName("Extension Nipple 1 inch");
        catalogOnlyProduct.setHsnCode("7307");
        catalogOnlyProduct.setMrp(new BigDecimal("2500.00"));
        catalogOnlyProduct.setSellingPrice(new BigDecimal("2500.00"));
        catalogOnlyProduct.setStockQuantity(0);
        catalogOnlyProduct.setIsDealt(false);
        catalogOnlyProduct.setIsActive(true);
        catalogOnlyProduct.setIsAvailable(true);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void previewInvoice_MatchesCatalogOnlyProductsAndExtractsStoreDiscountStructure() throws IOException {
        when(brandRepository.findByIdAndStoreId(10L, 1L)).thenReturn(Optional.of(brand));
        when(distributorRepository.findByIdAndStoreId(30L, 1L)).thenReturn(Optional.of(distributor));
        when(productRepository.findByStoreIdAndBrandId(1L, 10L)).thenReturn(List.of(catalogOnlyProduct));

        byte[] pdfBytes = buildPdf(List.of(
                "Sri Balaji Distributors",
                "GSTIN: 29ABCDE1234F1Z5",
                "Invoice No: INV-2026-109 Date: 08/12/2026",
                "Item Description HSN Qty Rate Disc Amount",
                "1 T9830A1 Extension Nipple 7307 10 NOS 2500.00 25+5% 17812.50",
                "2 E9901 Wall Hung Closet 69101000 4 PCS 9000.00 20% 28800.00"
        ));
        MockMultipartFile file = new MockMultipartFile(
                "file", "bill.pdf", "application/pdf", pdfBytes);

        DistributorInvoicePreviewResponse preview = service.previewInvoice(10L, 30L, null, file);

        assertEquals(10L, preview.getBrandId());
        assertEquals("INV-2026-109", preview.getInvoiceNumber());
        assertEquals("29ABCDE1234F1Z5", preview.getSupplierGstin());
        assertEquals(2, preview.getTotalParsedLines());
        assertEquals(1, preview.getMatchedLinesCount());
        assertEquals(1, preview.getUnmatchedLinesCount());
        assertEquals(14, preview.getTotalQuantity());

        DistributorInvoiceItemDTO first = preview.getItems().get(0);
        assertTrue(Boolean.TRUE.equals(first.getMatched()));
        assertEquals(101L, first.getProductId());
        assertFalse(Boolean.TRUE.equals(first.getCurrentlyDealt()));
        assertEquals("T9830A1", first.getMatchedSku());
        assertEquals("7307", first.getHsnCode());
        assertEquals(10, first.getQuantity());
        assertEquals(new BigDecimal("28.75"), first.getStoreDiscountPercentage());
        assertEquals(new BigDecimal("1781.25"), first.getNetUnitCost());

        DistributorInvoiceItemDTO second = preview.getItems().get(1);
        assertFalse(Boolean.TRUE.equals(second.getMatched()));
        assertEquals("E9901", second.getSku());
        assertEquals("69101000", second.getHsnCode());
        assertEquals(new BigDecimal("20.00"), second.getStoreDiscountPercentage());
        assertEquals(new BigDecimal("7200.00"), second.getNetUnitCost());
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    void confirmInvoice_IncrementsStockActivatesDealtFlagAndSavesStorePurchaseDiscountWithoutCustomerRuleMutation() {
        when(brandRepository.findByIdAndStoreId(10L, 1L)).thenReturn(Optional.of(brand));
        when(distributorRepository.findByIdAndStoreId(30L, 1L)).thenReturn(Optional.of(distributor));
        when(productRepository.findByIdAndStoreIdForUpdate(101L, 1L)).thenReturn(Optional.of(catalogOnlyProduct));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        when(categoryRepository.findAllCategoriesByBrandIdAndStoreId(10L, 1L)).thenReturn(List.of(category));
        when(productRepository.findBySkuAndStoreId("E9901", 1L)).thenReturn(Optional.empty());
        when(distributorInvoiceRepository.save(any(DistributorInvoice.class))).thenAnswer(inv -> {
            DistributorInvoice saved = inv.getArgument(0);
            saved.setId(500L);
            return saved;
        });

        DistributorInvoiceConfirmRequest request = DistributorInvoiceConfirmRequest.builder()
                .brandId(10L)
                .distributorId(30L)
                .supplierName("Sri Balaji Distributors")
                .invoiceNumber("INV-2026-109")
                .fileName("bill.pdf")
                .fileSha256("abc123")
                .storeDiscountPercentage(new BigDecimal("28.75"))
                .items(List.of(
                        DistributorInvoiceConfirmRequest.ConfirmLine.builder()
                                .productId(101L)
                                .sku("T9830A1")
                                .hsnCode("7307")
                                .productName("Extension Nipple")
                                .quantity(10)
                                .unitRate(new BigDecimal("2500.00"))
                                .storeDiscountPercentage(new BigDecimal("25.00"))
                                .secondaryDiscountPercentage(new BigDecimal("5.00"))
                                .netUnitCost(new BigDecimal("1781.25"))
                                .createIfMissing(false)
                                .build(),
                        DistributorInvoiceConfirmRequest.ConfirmLine.builder()
                                .sku("E9901")
                                .hsnCode("69101000")
                                .productName("Wall Hung Closet")
                                .quantity(4)
                                .unitRate(new BigDecimal("9000.00"))
                                .storeDiscountPercentage(new BigDecimal("20.00"))
                                .netUnitCost(new BigDecimal("7200.00"))
                                .createIfMissing(true)
                                .build()
                ))
                .build();

        DistributorInvoiceDTO result = service.confirmInvoice(request);

        assertEquals(500L, result.getId());
        assertEquals(14, result.getTotalQuantity());
        assertEquals(2, result.getTotalItems());
        assertTrue(Boolean.TRUE.equals(catalogOnlyProduct.getIsDealt()));
        assertEquals(10, catalogOnlyProduct.getStockQuantity());
        assertEquals(new BigDecimal("1781.25"), catalogOnlyProduct.getPurchasePrice());
        assertEquals(new BigDecimal("28.75"), catalogOnlyProduct.getPurchaseDiscountPercentage());
        verify(entityManager).refresh(catalogOnlyProduct, LockModeType.PESSIMISTIC_WRITE);

        ArgumentCaptor<Product> savedCaptor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository, org.mockito.Mockito.times(2)).save(savedCaptor.capture());
        Product newlyCreated = savedCaptor.getAllValues().get(1);
        assertEquals("E9901", newlyCreated.getSku());
        assertEquals("69101000", newlyCreated.getHsnCode());
        assertEquals(4, newlyCreated.getStockQuantity());
        assertTrue(Boolean.TRUE.equals(newlyCreated.getIsDealt()));
        assertEquals(new BigDecimal("20.00"), newlyCreated.getPurchaseDiscountPercentage());
        assertEquals(new BigDecimal("7200.00"), newlyCreated.getPurchasePrice());
        verify(auditService).logEvent(eq("IMPORT_DISTRIBUTOR_INVOICE"), eq("DISTRIBUTOR_INVOICE"), eq(500L), any(String.class));
    }

    private static byte[] buildPdf(List<String> lines) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(40, 740);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLineAtOffset(0, -18);
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
