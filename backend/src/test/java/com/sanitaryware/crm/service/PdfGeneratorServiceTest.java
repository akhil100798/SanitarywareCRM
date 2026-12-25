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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void formatIndianNumberAndCurrency_GroupsInIndianSystem() {
        assertEquals("0.00", PdfGeneratorService.formatIndianNumber(null));
        assertEquals("0.00", PdfGeneratorService.formatIndianNumber(BigDecimal.ZERO));
        assertEquals("83.00", PdfGeneratorService.formatIndianNumber(new BigDecimal("83")));
        assertEquals("500.00", PdfGeneratorService.formatIndianNumber(new BigDecimal("500.00")));
        assertEquals("1,678.00", PdfGeneratorService.formatIndianNumber(new BigDecimal("1678")));
        assertEquals("12,752.54", PdfGeneratorService.formatIndianNumber(new BigDecimal("12752.54")));
        assertEquals("12,34,567.89", PdfGeneratorService.formatIndianNumber(new BigDecimal("1234567.89")));
        assertEquals("-1,23,456.78", PdfGeneratorService.formatIndianNumber(new BigDecimal("-123456.78")));

        assertEquals("Rs. 0.00", PdfGeneratorService.formatIndianCurrency(null));
        assertEquals("Rs. 12,752.54", PdfGeneratorService.formatIndianCurrency(new BigDecimal("12752.54")));
        assertEquals("Rs. 12,34,567.89", PdfGeneratorService.formatIndianCurrency(new BigDecimal("1234567.89")));
    }

    @Test
    void amountToIndianWords_FormatsZeroThousandsLakhsCroresAndPaise() {
        assertEquals("Zero only.", PdfGeneratorService.amountToIndianWords(null));
        assertEquals("Zero only.", PdfGeneratorService.amountToIndianWords(BigDecimal.ZERO));
        assertEquals("Zero only.", PdfGeneratorService.amountToIndianWords(new BigDecimal("0.00")));
        assertEquals("Twelve Thousand Eight Hundred Ten only.",
                PdfGeneratorService.amountToIndianWords(new BigDecimal("12810.00")));
        assertEquals("Twelve Lakh Thirty Four Thousand Five Hundred Sixty Seven and Eighty Nine Paise only.",
                PdfGeneratorService.amountToIndianWords(new BigDecimal("1234567.89")));
        assertEquals("Two Crore Five Lakh One Thousand Forty and Five Paise only.",
                PdfGeneratorService.amountToIndianWords(new BigDecimal("20501040.05")));
        assertEquals("Fifty Paise only.",
                PdfGeneratorService.amountToIndianWords(new BigDecimal("0.50")));
    }

    @Test
    void generateOrderInvoicePdf_TaxInvoiceLedgerLayoutMatchesSpecification() throws IOException {
        SystemSettings settings = SystemSettings.builder()
                .storeId(7L)
                .companyName("Maruthi Sanitaryware")
                .state("Telangana")
                .gstNumber("36ABCDE1234F1Z5")
                .build();
        when(systemSettingsRepository.findByStoreId(7L)).thenReturn(Optional.of(settings));

        Order order = sampleOrder(7L, new BigDecimal("720.00"), new BigDecimal("18.00"));
        order.setShippingCharge(new BigDecimal("57.00"));
        order.setOrderDate(LocalDate.of(2026, 10, 7));

        byte[] pdf = pdfGeneratorService.generateOrderInvoicePdf(order);
        assertTrue(pdf.length > 0);
        String text = extractText(pdf);

        assertTrue(text.contains("TAX INVOICE"));
        assertTrue(text.contains("MARUTHI SANITARY"));
        assertTrue(text.contains("KORUTLA, TELANGANA"));
        assertTrue(text.contains("V NO"));
        assertTrue(text.contains("ORD-2026-101"));
        assertTrue(text.contains("DATE"));
        assertTrue(text.contains("07-10-2026"));

        assertLedgerHeadersAndFooter(text);

        assertTrue(text.contains("500.00"));
        assertTrue(text.contains("83.00"));
        assertTrue(text.contains("4,150.00"));
        assertTrue(text.contains("CGST + SGST"));
        assertTrue(text.contains("57.00"));
        assertTrue(text.contains("L R No"));
        assertTrue(text.contains("Transport"));
        assertTrue(text.contains("Lot No"));
        assertFalse(text.contains("HDFC Bank Ltd"));
        assertFalse(text.contains("50200088992211"));
        assertFalse(text.contains("Frieght"));
        assertFalse(text.contains("Authorised Signature1"));
    }

    @Test
    void generateOrderInvoicePdf_UsesInvoiceTitleWhenTaxIsZeroAndHandlesNullCustomer() throws IOException {
        when(systemSettingsRepository.findByStoreId(9L)).thenReturn(Optional.empty());
        when(storeRepository.findById(9L)).thenReturn(Optional.empty());

        Order order = sampleOrder(9L, BigDecimal.ZERO, BigDecimal.ZERO);
        order.setCustomer(null);
        order.setShippingCharge(null);
        order.setDiscount(new BigDecimal("100.00"));
        order.setTotal(new BigDecimal("4050.00"));

        byte[] pdf = pdfGeneratorService.generateOrderInvoicePdf(order);
        String text = extractText(pdf);

        assertTrue(text.contains("INVOICE"));
        assertFalse(text.contains("TAX INVOICE"));
        assertTrue(text.contains("WALK-IN CUSTOMER"));
        assertTrue(text.contains("Discount"));
        assertTrue(text.contains("-100.00"));
        assertLedgerHeadersAndFooter(text);
    }

    @Test
    void generateQuotationPdf_EstimateLedgerLayoutAndMultiPagePagination() throws IOException {
        when(systemSettingsRepository.findByStoreId(8L)).thenReturn(Optional.empty());
        when(storeRepository.findById(8L)).thenReturn(Optional.empty());

        Customer customer = new Customer();
        customer.setName("Ramesh");
        customer.setCompany("Maruthi Sanitary");
        customer.setCity("Korutla");
        customer.setState("Telangana");

        Product p = new Product();
        p.setName("CP Angle Cock");
        p.setSize("1/2 inch");
        p.setUnit("PCS");

        List<QuotationItem> items = new ArrayList<>();
        for (int i = 0; i < 65; i++) {
            QuotationItem qi = new QuotationItem();
            qi.setProduct(p);
            qi.setQuantity(2);
            qi.setUnitPrice(new BigDecimal("450.00"));
            qi.setDiscountPercentage(BigDecimal.ZERO);
            qi.setLineTotal(new BigDecimal("900.00"));
            if (i == 0) {
                qi.setNotes("Urgent");
            }
            items.add(qi);
        }

        Quotation quote = new Quotation();
        quote.setStoreId(8L);
        quote.setCustomer(customer);
        quote.setQuotationNumber("QT-2026-01");
        quote.setQuotationDate(LocalDate.of(2026, 10, 7));
        quote.setSubtotal(new BigDecimal("58500.00"));
        quote.setTaxPercentage(BigDecimal.ZERO);
        quote.setTaxAmount(BigDecimal.ZERO);
        quote.setDiscount(BigDecimal.ZERO);
        quote.setTotal(new BigDecimal("58500.00"));
        quote.setItems(items);

        byte[] pdf = pdfGeneratorService.generateQuotationPdf(quote);
        assertTrue(pdf.length > 0);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertTrue(doc.getNumberOfPages() >= 2, "Expected multi-page PDF for 65 line items");
            String text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("ESTIMATE"));
            assertTrue(text.contains("MARUTHI SANITARY"));
            assertTrue(text.contains("KORUTLA, TELANGANA"));
            assertTrue(text.contains("QT-2026-01"));
            assertTrue(text.contains("07-10-2026"));
            assertTrue(text.contains("CP ANGLE COCK 1/2 INCH"));
            assertTrue(text.contains("Urgent"));
            assertTrue(text.contains("PCS"));
            assertTrue(text.contains("58,500.00"));
            assertTrue(text.contains("Fifty Eight Thousand Five Hundred only."));
            assertLedgerHeadersAndFooter(text);
        }
    }

    @Test
    void generatePurchaseOrderPdf_RemainsUnchanged() throws IOException {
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
        assertTrue(poText.contains("PURCHASE ORDER"));
        assertTrue(poText.contains("Deccan Bath Fittings"));
        assertFalse(poText.contains("Main Warehouse Hub"));
        assertFalse(poText.contains("Net 30 Days"));
    }

    private static void assertLedgerHeadersAndFooter(String text) {
        assertTrue(text.contains("S.NO."));
        assertTrue(text.contains("DESCRIPTION"));
        assertTrue(text.contains("REMARK"));
        assertTrue(text.contains("QTY"));
        assertTrue(text.contains("UNIT"));
        assertTrue(text.contains("RATE"));
        assertTrue(text.contains("AMOUNT"));
        assertTrue(text.contains("Net Amount"));
        assertTrue(text.contains("Freight"));
        assertTrue(text.contains("Rounded OFF"));
        assertTrue(text.contains("TOTAL"));
        assertTrue(text.contains("Rupees :"));
        assertTrue(text.contains("Customer's Signature"));
        assertTrue(text.contains("Supervisor"));
        assertTrue(text.contains("Authorised Signatory"));
        assertFalse(text.contains("Frieght"));
        assertFalse(text.contains("Authorised Signature1"));
    }

    private static Order sampleOrder(Long storeId, BigDecimal taxAmount, BigDecimal taxPercentage) {
        Product product = new Product();
        product.setName("Wall Closet");
        product.setSku("WC-01");
        product.setUnit(null);

        Customer customer = new Customer();
        customer.setName("Ramesh");
        customer.setCompany("Maruthi Sanitary");
        customer.setCity("Korutla");
        customer.setState("Telangana");

        OrderItem oi = new OrderItem();
        oi.setProduct(product);
        oi.setQuantity(500);
        oi.setUnitPrice(new BigDecimal("83.00"));
        oi.setDiscountPercentage(BigDecimal.ZERO);
        oi.setLineTotal(new BigDecimal("4150.00"));

        Order order = new Order();
        order.setStoreId(storeId);
        order.setOrderNumber("ORD-2026-101");
        order.setOrderDate(LocalDate.of(2026, 10, 7));
        order.setStatus(Order.OrderStatus.CONFIRMED);
        order.setCustomer(customer);
        order.setSubtotal(new BigDecimal("4150.00"));
        order.setTaxPercentage(taxPercentage);
        order.setTaxAmount(taxAmount);
        order.setDiscount(BigDecimal.ZERO);
        order.setShippingCharge(BigDecimal.ZERO);
        order.setTotal(new BigDecimal("4150.00").add(taxAmount));
        order.setPaidAmount(BigDecimal.ZERO);
        order.setBalanceAmount(order.getTotal());
        order.setItems(List.of(oi));
        return order;
    }

    private static String extractText(byte[] bytes) throws IOException {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            return new PDFTextStripper().getText(doc);
        }
    }
}
