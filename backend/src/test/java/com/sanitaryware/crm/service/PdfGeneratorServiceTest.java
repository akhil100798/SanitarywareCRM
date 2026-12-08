package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.entity.PurchaseOrderItem;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.QuotationItem;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.SystemSettings;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PdfGeneratorServiceTest {

    @Mock
    private SystemSettingsRepository systemSettingsRepository;

    @Mock
    private StoreRepository storeRepository;

    @InjectMocks
    private PdfGeneratorService pdfGeneratorService;

    @Test
    void generateOrderInvoicePdf_UsesRealStoreSettingsAndOmitsStaticFallbackDataWhenMissing() throws IOException {
        when(systemSettingsRepository.findByStoreId(7L)).thenReturn(Optional.empty());
        Store store = new Store();
        store.setId(7L);
        store.setName("Maruthi Sanitaryware");
        when(storeRepository.findById(7L)).thenReturn(Optional.of(store));

        Order order = sampleOrder(7L);
        byte[] pdf = pdfGeneratorService.generateOrderInvoicePdf(order);
        String text = extractText(pdf);

        assertTrue(text.contains("Maruthi Sanitaryware"));
        assertTrue(text.contains("ORD-2026-101"));
        assertFalse(text.contains("HDFC Bank Ltd"));
        assertFalse(text.contains("50200088992211"));
        assertFalse(text.contains("123 CRM Commercial Hub"));
        assertFalse(text.contains("29ABCDE1234F1Z5"));
        assertFalse(text.contains("billing@sanitarywarecrm.com"));
        assertFalse(text.contains("Sanitaryware CRM Store"));
        assertFalse(text.contains("Place of Supply: Karnataka"));
    }

    @Test
    void generateQuotationAndPoPdf_RendersConfiguredStoreSettingsWithoutFabricatedBankOrHsnDefaults() throws IOException {
        SystemSettings settings = SystemSettings.builder()
                .storeId(8L)
                .companyName("Deccan Bath Fittings")
                .address("42 Station Road")
                .city("Pune")
                .state("Maharashtra")
                .gstNumber("27AABCM1234R1Z2")
                .phone("9822011223")
                .email("sales@deccanbath.in")
                .build();
        when(systemSettingsRepository.findByStoreId(8L)).thenReturn(Optional.of(settings));

        Product p = new Product();
        p.setName("CP Angle Cock");
        p.setSku("AC-100");

        QuotationItem qi = new QuotationItem();
        qi.setProduct(p);
        qi.setQuantity(2);
        qi.setUnitPrice(new BigDecimal("450.00"));
        qi.setDiscountPercentage(BigDecimal.ZERO);
        qi.setLineTotal(new BigDecimal("900.00"));

        Quotation quote = new Quotation();
        quote.setStoreId(8L);
        quote.setQuotationNumber("QT-2026-01");
        quote.setQuotationDate(LocalDate.of(2026, 12, 8));
        quote.setSubtotal(new BigDecimal("900.00"));
        quote.setTaxPercentage(new BigDecimal("18.00"));
        quote.setTaxAmount(new BigDecimal("162.00"));
        quote.setTotal(new BigDecimal("1062.00"));
        quote.setItems(List.of(qi));

        String quoteText = extractText(pdfGeneratorService.generateQuotationPdf(quote));
        assertTrue(quoteText.contains("DECCAN BATH FITTINGS"));
        assertTrue(quoteText.contains("27AABCM1234R1Z2"));
        assertFalse(quoteText.contains("HDFC Bank Ltd"));
        assertFalse(quoteText.contains("69101000"));
        assertFalse(quoteText.contains("PREMIUM SANITARYWARE"));
        assertFalse(quoteText.contains("Prices are valid for 7 days"));

        PurchaseOrder po = new PurchaseOrder();
        po.setStoreId(8L);
        po.setPoNumber("PO-2026-01");
        po.setOrderDate(LocalDate.of(2026, 12, 8));
        po.setStatus(PurchaseOrder.POStatus.DRAFT);
        po.setSubtotal(new BigDecimal("500.00"));
        po.setTaxPercentage(new BigDecimal("18.00"));
        po.setTaxAmount(new BigDecimal("90.00"));
        po.setTotal(new BigDecimal("590.00"));
        po.setPaidAmount(BigDecimal.ZERO);
        po.setBalanceAmount(new BigDecimal("590.00"));
        PurchaseOrderItem poi = new PurchaseOrderItem();
        poi.setProduct(p);
        poi.setQuantity(1);
        poi.setUnitCost(new BigDecimal("500.00"));
        poi.setLineTotal(new BigDecimal("500.00"));
        po.setItems(List.of(poi));

        String poText = extractText(pdfGeneratorService.generatePurchaseOrderPdf(po));
        assertTrue(poText.contains("Deccan Bath Fittings"));
        assertFalse(poText.contains("Main Warehouse Hub"));
        assertFalse(poText.contains("Net 30 Days"));
    }

    private static Order sampleOrder(Long storeId) {
        Product product = new Product();
        product.setName("Wall Closet");
        product.setSku("WC-01");

        Customer customer = new Customer();
        customer.setName("Ramesh Traders");

        OrderItem oi = new OrderItem();
        oi.setProduct(product);
        oi.setQuantity(1);
        oi.setUnitPrice(new BigDecimal("4000.00"));
        oi.setDiscountPercentage(BigDecimal.ZERO);
        oi.setLineTotal(new BigDecimal("4000.00"));

        Order order = new Order();
        order.setStoreId(storeId);
        order.setOrderNumber("ORD-2026-101");
        order.setOrderDate(LocalDate.of(2026, 12, 8));
        order.setStatus(Order.OrderStatus.CONFIRMED);
        order.setCustomer(customer);
        order.setSubtotal(new BigDecimal("4000.00"));
        order.setTaxPercentage(new BigDecimal("18.00"));
        order.setTaxAmount(new BigDecimal("720.00"));
        order.setDiscount(BigDecimal.ZERO);
        order.setShippingCharge(BigDecimal.ZERO);
        order.setTotal(new BigDecimal("4720.00"));
        order.setPaidAmount(BigDecimal.ZERO);
        order.setBalanceAmount(new BigDecimal("4720.00"));
        order.setItems(List.of(oi));
        return order;
    }

    private static String extractText(byte[] bytes) throws IOException {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            return new PDFTextStripper().getText(doc);
        }
    }
}
