package com.sanitaryware.crm.service;

import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.layout.LayoutArea;
import com.itextpdf.layout.layout.LayoutContext;
import com.itextpdf.layout.layout.LayoutResult;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import com.sanitaryware.crm.entity.*;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class PdfGeneratorService {

    @Autowired
    private SystemSettingsRepository systemSettingsRepository;

    @Autowired(required = false)
    private StoreRepository storeRepository;

    @Autowired(required = false)
    private CrmMetricsService crmMetricsService;

    @Value("${app.portal.base-url:http://localhost:5173}")
    private String portalBaseUrl;

    // Monochrome Ink-Friendly ERP/Tally Ledger Palette
    private static final DeviceRgb LEDGER_BORDER_COLOR = new DeviceRgb(17, 24, 39);   // #111827
    private static final DeviceRgb LEDGER_HEADER_BG = new DeviceRgb(229, 231, 235);   // #E5E7EB
    private static final float LEDGER_BORDER_WIDTH = 0.65f;
    private static final float LEDGER_PAGE_MARGIN = 24f;
    private static final float[] LEDGER_COL_WIDTHS = new float[]{6f, 40f, 12f, 10f, 8f, 11f, 13f};
    private static final DateTimeFormatter INDIAN_DATE_FORMAT = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private static final String[] ONES = {
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
            "Seventeen", "Eighteen", "Nineteen"
    };
    private static final String[] TENS = {
            "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    };

    public static String formatIndianNumber(BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;
        String plain = scaled.abs().toPlainString();
        int dotIndex = plain.indexOf('.');
        String intPart = dotIndex >= 0 ? plain.substring(0, dotIndex) : plain;
        String fracPart = dotIndex >= 0 ? plain.substring(dotIndex + 1) : "00";
        if (fracPart.length() == 1) {
            fracPart = fracPart + "0";
        } else if (fracPart.isEmpty()) {
            fracPart = "00";
        }

        String groupedInt;
        if (intPart.length() <= 3) {
            groupedInt = intPart;
        } else {
            String lastThree = intPart.substring(intPart.length() - 3);
            String remaining = intPart.substring(0, intPart.length() - 3);
            StringBuilder sb = new StringBuilder();
            int len = remaining.length();
            for (int i = 0; i < len; i++) {
                if (i > 0 && (len - i) % 2 == 0) {
                    sb.append(',');
                }
                sb.append(remaining.charAt(i));
            }
            sb.append(',').append(lastThree);
            groupedInt = sb.toString();
        }
        return (negative ? "-" : "") + groupedInt + "." + fracPart;
    }

    public static String formatIndianCurrency(BigDecimal amount) {
        return "Rs. " + formatIndianNumber(amount);
    }

    public static String amountToIndianWords(BigDecimal amount) {
        if (amount == null) {
            return "Zero only.";
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
        if (scaled.signum() == 0) {
            return "Zero only.";
        }
        boolean negative = scaled.signum() < 0;
        BigDecimal abs = scaled.abs();
        long rupees = abs.longValue();
        int paise = abs.remainder(BigDecimal.ONE).movePointRight(2).intValue();

        StringBuilder words = new StringBuilder();
        if (negative) {
            words.append("Minus ");
        }
        if (rupees > 0) {
            words.append(convertIndianInteger(rupees));
        } else if (paise == 0) {
            words.append("Zero");
        }
        if (paise > 0) {
            if (rupees > 0) {
                words.append(" and ");
            }
            words.append(convertIndianInteger(paise)).append(" Paise");
        }
        words.append(" only.");
        return words.toString().trim();
    }

    private static String convertIndianInteger(long n) {
        if (n == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        long crores = n / 10_000_000L;
        n %= 10_000_000L;
        long lakhs = n / 100_000L;
        n %= 100_000L;
        long thousands = n / 1_000L;
        n %= 1_000L;
        long hundreds = n / 100L;
        long remainder = n % 100L;

        if (crores > 0) {
            sb.append(convertIndianInteger(crores)).append(" Crore ");
        }
        if (lakhs > 0) {
            sb.append(convertTwoDigits((int) lakhs)).append(" Lakh ");
        }
        if (thousands > 0) {
            sb.append(convertTwoDigits((int) thousands)).append(" Thousand ");
        }
        if (hundreds > 0) {
            sb.append(ONES[(int) hundreds]).append(" Hundred ");
        }
        if (remainder > 0) {
            sb.append(convertTwoDigits((int) remainder));
        }
        return sb.toString().trim();
    }

    private static String convertTwoDigits(int n) {
        if (n < 20) {
            return ONES[n];
        }
        int ten = n / 10;
        int one = n % 10;
        return one == 0 ? TENS[ten] : TENS[ten] + " " + ONES[one];
    }

    public byte[] generateQuotationPdf(Quotation quotation) {
        return CrmMetricsService.timePdf(crmMetricsService, "quotation", () -> buildQuotationPdf(quotation));
    }

    private byte[] buildQuotationPdf(Quotation quotation) {
        Customer customer = quotation != null ? quotation.getCustomer() : null;
        StoreProfile profile = loadStoreProfile(quotation != null ? quotation.getStoreId() : null);

        String voucherNo = quotation != null && hasText(quotation.getQuotationNumber())
                ? quotation.getQuotationNumber().trim()
                : "";
        LocalDate docDate = quotation != null && quotation.getQuotationDate() != null
                ? quotation.getQuotationDate()
                : (quotation != null && quotation.getCreatedAt() != null
                        ? quotation.getCreatedAt().toLocalDate()
                        : LocalDate.now());

        List<LedgerItemRow> rows = new ArrayList<>();
        BigDecimal sumLineTotals = BigDecimal.ZERO;
        if (quotation != null && quotation.getItems() != null) {
            for (QuotationItem item : quotation.getItems()) {
                if (item == null) {
                    continue;
                }
                String desc = formatItemDescription(item.getProduct());
                String remark = hasText(item.getNotes()) ? item.getNotes().trim() : "";
                BigDecimal qty = item.getQuantity() != null ? BigDecimal.valueOf(item.getQuantity()) : BigDecimal.ZERO;
                String unit = resolveItemUnit(item.getProduct());
                BigDecimal rate = item.getUnitPrice() != null ? item.getUnitPrice() : BigDecimal.ZERO;
                BigDecimal lineTotal = item.getLineTotal() != null ? item.getLineTotal() : BigDecimal.ZERO;
                sumLineTotals = sumLineTotals.add(lineTotal);
                rows.add(new LedgerItemRow(desc, remark, qty, unit, rate, lineTotal));
            }
        }

        BigDecimal netAmount = (quotation != null && quotation.getSubtotal() != null && quotation.getSubtotal().compareTo(BigDecimal.ZERO) > 0)
                ? quotation.getSubtotal()
                : sumLineTotals;
        BigDecimal discount = quotation != null && quotation.getDiscount() != null ? quotation.getDiscount() : BigDecimal.ZERO;
        BigDecimal taxAmount = quotation != null && quotation.getTaxAmount() != null ? quotation.getTaxAmount() : BigDecimal.ZERO;
        BigDecimal taxPercentage = quotation != null && quotation.getTaxPercentage() != null ? quotation.getTaxPercentage() : BigDecimal.ZERO;
        String taxLabel = resolveTaxLabel(profile, customer, taxPercentage);

        LedgerDocumentData data = new LedgerDocumentData(
                "ESTIMATE",
                profile != null ? profile.companyName() : "",
                resolvePartyName(customer),
                resolvePartyLocation(customer),
                voucherNo,
                docDate,
                rows,
                netAmount,
                BigDecimal.ZERO,
                discount,
                taxAmount,
                taxLabel,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                null,
                null,
                null,
                null,
                null
        );
        return buildLedgerPdf(data);
    }

    private SystemSettings loadSettingsForStore(Long entityStoreId) {
        Long storeId = entityStoreId != null ? entityStoreId : com.sanitaryware.crm.security.TenantContext.getStoreId();
        if (storeId != null) {
            return systemSettingsRepository.findByStoreId(storeId).orElse(null);
        }
        return null;
    }

    public byte[] generateOrderInvoicePdf(Order order) {
        return CrmMetricsService.timePdf(crmMetricsService, "order_invoice", () -> buildOrderInvoicePdf(order));
    }

    private byte[] buildOrderInvoicePdf(Order order) {
        Customer customer = order != null ? order.getCustomer() : null;
        StoreProfile profile = loadStoreProfile(order != null ? order.getStoreId() : null);

        BigDecimal taxAmount = order != null && order.getTaxAmount() != null ? order.getTaxAmount() : BigDecimal.ZERO;
        BigDecimal taxPercentage = order != null && order.getTaxPercentage() != null ? order.getTaxPercentage() : BigDecimal.ZERO;
        boolean hasTax = taxAmount.compareTo(BigDecimal.ZERO) > 0;
        String title = hasTax ? "TAX INVOICE" : "INVOICE";

        String voucherNo = order != null && hasText(order.getOrderNumber())
                ? order.getOrderNumber().trim()
                : "";
        LocalDate docDate = order != null && order.getOrderDate() != null
                ? order.getOrderDate()
                : (order != null && order.getCreatedAt() != null
                        ? order.getCreatedAt().toLocalDate()
                        : LocalDate.now());

        List<LedgerItemRow> rows = new ArrayList<>();
        BigDecimal sumLineTotals = BigDecimal.ZERO;
        if (order != null && order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                if (item == null) {
                    continue;
                }
                String desc = formatItemDescription(item.getProduct());
                String remark = hasText(item.getNotes()) ? item.getNotes().trim() : "";
                int returnedQty = item.getReturnedQuantity() != null ? item.getReturnedQuantity() : 0;
                if (returnedQty > 0) {
                    String retText = "Returned Qty: " + returnedQty;
                    remark = hasText(remark) ? remark + " | " + retText : retText;
                }
                BigDecimal qty = item.getQuantity() != null ? BigDecimal.valueOf(item.getQuantity()) : BigDecimal.ZERO;
                String unit = resolveItemUnit(item.getProduct());
                BigDecimal rate = item.getUnitPrice() != null ? item.getUnitPrice() : BigDecimal.ZERO;
                BigDecimal lineTotal = item.getLineTotal() != null ? item.getLineTotal() : BigDecimal.ZERO;
                sumLineTotals = sumLineTotals.add(lineTotal);
                rows.add(new LedgerItemRow(desc, remark, qty, unit, rate, lineTotal));
            }
        }

        BigDecimal netAmount = (order != null && order.getSubtotal() != null && order.getSubtotal().compareTo(BigDecimal.ZERO) > 0)
                ? order.getSubtotal()
                : sumLineTotals;
        BigDecimal freight = order != null && order.getShippingCharge() != null ? order.getShippingCharge() : BigDecimal.ZERO;
        BigDecimal discount = order != null && order.getDiscount() != null ? order.getDiscount() : BigDecimal.ZERO;
        String taxLabel = resolveTaxLabel(profile, customer, taxPercentage);

        LedgerDocumentData data = new LedgerDocumentData(
                title,
                profile != null ? profile.companyName() : "",
                resolvePartyName(customer),
                resolvePartyLocation(customer),
                voucherNo,
                docDate,
                rows,
                netAmount,
                freight,
                discount,
                taxAmount,
                taxLabel,
                order != null && order.getReturnedTotal() != null ? order.getReturnedTotal() : BigDecimal.ZERO,
                order != null && order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO,
                order != null ? order.getPaidAmount() : null,
                order != null ? order.getBalanceAmount() : null,
                null,
                null,
                null
        );
        return buildLedgerPdf(data);
    }

    private byte[] buildLedgerPdf(LedgerDocumentData data) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = new PdfWriter(baos);
        PdfDocument pdfDoc = new PdfDocument(writer);
        Document doc = new Document(pdfDoc, PageSize.A4);
        doc.setMargins(LEDGER_PAGE_MARGIN, LEDGER_PAGE_MARGIN, LEDGER_PAGE_MARGIN, LEDGER_PAGE_MARGIN);

        PdfFont regular = createStandardFont(StandardFonts.HELVETICA);
        PdfFont bold = createStandardFont(StandardFonts.HELVETICA_BOLD);
        SolidBorder border = new SolidBorder(LEDGER_BORDER_COLOR, LEDGER_BORDER_WIDTH);

        float usableWidth = PageSize.A4.getWidth() - (LEDGER_PAGE_MARGIN * 2f);

        // A. Document Title (above outer border)
        Paragraph titlePara = new Paragraph(data.title())
                .setFont(bold)
                .setFontSize(13.5f)
                .setFontColor(LEDGER_BORDER_COLOR)
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginTop(0f)
                .setMarginBottom(hasText(data.storeName()) ? 1f : 6f);
        doc.add(titlePara);
        if (hasText(data.storeName())) {
            doc.add(new Paragraph(data.storeName().trim())
                    .setFont(regular)
                    .setFontSize(8.5f)
                    .setFontColor(LEDGER_BORDER_COLOR)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginTop(0f)
                    .setMarginBottom(5f));
        }

        // B/C/D. Unified Header Box + Items Table with repeating headers on multi-page docs
        Table itemsTable = new Table(UnitValue.createPercentArray(LEDGER_COL_WIDTHS))
                .useAllAvailableWidth()
                .setMargin(0f);

        // C. Header Box (2 columns: 65% Left / 35% Right) inside repeating header row
        Table headerInner = new Table(UnitValue.createPercentArray(new float[]{65f, 35f}))
                .useAllAvailableWidth()
                .setMargin(0f);

        Cell leftHeaderCell = new Cell()
                .setBorderTop(Border.NO_BORDER)
                .setBorderLeft(Border.NO_BORDER)
                .setBorderBottom(Border.NO_BORDER)
                .setBorderRight(border)
                .setPaddingTop(6f)
                .setPaddingBottom(6f)
                .setPaddingLeft(7f)
                .setPaddingRight(7f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE);
        leftHeaderCell.add(new Paragraph(data.partyName().toUpperCase())
                .setFont(bold)
                .setFontSize(12f)
                .setFontColor(LEDGER_BORDER_COLOR)
                .setMargin(0f));
        if (hasText(data.partyLocation())) {
            leftHeaderCell.add(new Paragraph(data.partyLocation().toUpperCase())
                    .setFont(regular)
                    .setFontSize(8.5f)
                    .setFontColor(LEDGER_BORDER_COLOR)
                    .setMarginTop(2f)
                    .setMarginBottom(0f));
        }
        headerInner.addCell(leftHeaderCell);

        Cell rightHeaderCell = new Cell()
                .setBorder(Border.NO_BORDER)
                .setPaddingTop(6f)
                .setPaddingBottom(6f)
                .setPaddingLeft(8f)
                .setPaddingRight(7f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE);

        Table metaKv = new Table(UnitValue.createPercentArray(new float[]{28f, 7f, 65f}))
                .useAllAvailableWidth()
                .setMargin(0f);
        addMetaRow(metaKv, bold, regular, "V NO", data.voucherNo());
        addMetaRow(metaKv, bold, regular, "DATE", data.date() != null ? data.date().format(INDIAN_DATE_FORMAT) : "");
        rightHeaderCell.add(metaKv);
        headerInner.addCell(rightHeaderCell);

        Cell headerFrameCell = new Cell(1, 7)
                .setBorderTop(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setBorderBottom(border)
                .setPadding(0f)
                .add(headerInner);
        itemsTable.addHeaderCell(headerFrameCell);

        // D. Items Table Header Row (light-grey shading, bold centered uppercase)
        String[] headers = new String[]{"S.NO.", "DESCRIPTION", "REMARK", "QTY", "UNIT", "RATE", "AMOUNT"};
        for (String h : headers) {
            Cell th = new Cell()
                    .setBackgroundColor(LEDGER_HEADER_BG)
                    .setBorderTop(border)
                    .setBorderBottom(border)
                    .setBorderLeft(border)
                    .setBorderRight(border)
                    .setPaddingTop(4f)
                    .setPaddingBottom(4f)
                    .setPaddingLeft(3f)
                    .setPaddingRight(3f)
                    .setVerticalAlignment(VerticalAlignment.MIDDLE)
                    .add(new Paragraph(h)
                            .setFont(bold)
                            .setFontSize(8f)
                            .setFontColor(LEDGER_BORDER_COLOR)
                            .setTextAlignment(TextAlignment.CENTER)
                            .setMargin(0f));
            itemsTable.addHeaderCell(th);
        }

        // Data Rows (vertical column dividers only)
        BigDecimal totalQty = BigDecimal.ZERO;
        int serialNo = 1;
        for (LedgerItemRow item : data.items()) {
            BigDecimal qty = item.qty() != null ? item.qty() : BigDecimal.ZERO;
            totalQty = totalQty.add(qty);

            itemsTable.addCell(createLedgerDataCell(String.valueOf(serialNo++), regular, 8f, TextAlignment.CENTER, border));
            itemsTable.addCell(createLedgerDataCell(item.description().toUpperCase(), regular, 8f, TextAlignment.LEFT, border));
            itemsTable.addCell(createLedgerDataCell(hasText(item.remark()) ? item.remark() : "", regular, 7.5f, TextAlignment.LEFT, border));
            itemsTable.addCell(createLedgerDataCell(formatIndianNumber(qty), regular, 8f, TextAlignment.RIGHT, border));
            itemsTable.addCell(createLedgerDataCell(item.unit().toUpperCase(), regular, 8f, TextAlignment.CENTER, border));
            itemsTable.addCell(createLedgerDataCell(formatIndianNumber(item.rate()), regular, 8f, TextAlignment.RIGHT, border));
            itemsTable.addCell(createLedgerDataCell(formatIndianNumber(item.amount()), regular, 8f, TextAlignment.RIGHT, border));
        }

        doc.add(itemsTable);

        // E. Build Footer / Totals Box (aligned to the exact same 7 columns)
        Table footerTable = buildLedgerFooterTable(data, totalQty, regular, bold, border);

        // F. Signature Row (outside/below outer box, 3 evenly spaced columns, no borders)
        Table sigTable = new Table(UnitValue.createPercentArray(new float[]{34f, 32f, 34f}))
                .useAllAvailableWidth()
                .setKeepTogether(true)
                .setMarginTop(26f);
        sigTable.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0f)
                .add(new Paragraph("Customer's Signature")
                        .setFont(regular).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.LEFT).setMargin(0f)));
        sigTable.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0f)
                .add(new Paragraph("Supervisor")
                        .setFont(regular).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.CENTER).setMargin(0f)));
        sigTable.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(0f)
                .add(new Paragraph("Authorised Signatory")
                        .setFont(regular).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f)));

        // Measure footer + signature height and add filler row extending vertical gridlines
        float footerHeight = measureTableHeight(footerTable, doc, usableWidth);
        float sigHeight = measureTableHeight(sigTable, doc, usableWidth);
        float reservedBottom = footerHeight + sigHeight + 28f;
        LayoutArea currentArea = doc.getRenderer().getCurrentArea();
        float remainingHeight = currentArea != null ? currentArea.getBBox().getHeight() : 0f;

        if (remainingHeight > reservedBottom + 8f) {
            float fillerHeight = remainingHeight - reservedBottom;
            Table fillerTable = new Table(UnitValue.createPercentArray(LEDGER_COL_WIDTHS))
                    .useAllAvailableWidth()
                    .setMargin(0f);
            for (int c = 0; c < 7; c++) {
                fillerTable.addCell(new Cell()
                        .setHeight(fillerHeight)
                        .setBorderTop(Border.NO_BORDER)
                        .setBorderBottom(Border.NO_BORDER)
                        .setBorderLeft(border)
                        .setBorderRight(border)
                        .setPadding(0f));
            }
            doc.add(fillerTable);
        }

        doc.add(footerTable);
        doc.add(sigTable);

        doc.close();
        return baos.toByteArray();
    }

    private Table buildLedgerFooterTable(
            LedgerDocumentData data,
            BigDecimal totalQty,
            PdfFont regular,
            PdfFont bold,
            SolidBorder border
    ) {
        Table footer = new Table(UnitValue.createPercentArray(LEDGER_COL_WIDTHS))
                .useAllAvailableWidth()
                .setKeepTogether(true)
                .setMargin(0f);

        // 1. Net Amount Summary Row
        footer.addCell(new Cell(1, 3)
                .setBorderTop(border)
                .setBorderBottom(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPadding(4f));
        footer.addCell(new Cell()
                .setBorderTop(border)
                .setBorderBottom(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(4f).setPaddingBottom(4f).setPaddingLeft(3f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph(formatIndianNumber(totalQty))
                        .setFont(bold).setFontSize(8.2f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f)));
        footer.addCell(new Cell(1, 2)
                .setBorderTop(border)
                .setBorderBottom(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(4f).setPaddingBottom(4f).setPaddingLeft(4f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph("Net Amount")
                        .setFont(bold).setFontSize(8.2f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f)));
        footer.addCell(new Cell()
                .setBackgroundColor(LEDGER_HEADER_BG)
                .setBorderTop(border)
                .setBorderBottom(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(4f).setPaddingBottom(4f).setPaddingLeft(3f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph(formatIndianNumber(data.netAmount()))
                        .setFont(bold).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f)));

        // Reconcile totals cleanly
        BigDecimal netAmount = data.netAmount() != null ? data.netAmount() : BigDecimal.ZERO;
        BigDecimal freight = data.freight() != null ? data.freight() : BigDecimal.ZERO;
        BigDecimal discount = data.discount() != null ? data.discount() : BigDecimal.ZERO;
        BigDecimal taxAmount = data.taxAmount() != null ? data.taxAmount() : BigDecimal.ZERO;

        BigDecimal preRoundTotal = netAmount.add(freight).subtract(discount).add(taxAmount);
        if (preRoundTotal.compareTo(BigDecimal.ZERO) < 0) {
            preRoundTotal = BigDecimal.ZERO;
        }
        BigDecimal roundedTotal = preRoundTotal.setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
        BigDecimal roundOff = roundedTotal.subtract(preRoundTotal).setScale(2, RoundingMode.HALF_UP);

        boolean hasDiscount = discount.compareTo(BigDecimal.ZERO) > 0;
        boolean hasTax = taxAmount.compareTo(BigDecimal.ZERO) > 0;

        // 2. Split Adjustment / Dispatch Rows
        // Row: L R No | Freight
        addLedgerDispatchTotalRow(
                footer,
                "L R No : " + (hasText(data.lrNo()) ? data.lrNo().trim() : ""),
                "Freight",
                formatIndianNumber(freight),
                regular,
                regular,
                8f,
                border,
                false,
                false
        );

        // Optional Discount row
        if (hasDiscount) {
            addLedgerDispatchTotalRow(
                    footer,
                    "",
                    "Discount",
                    "-" + formatIndianNumber(discount),
                    regular,
                    regular,
                    8f,
                    border,
                    false,
                    false
            );
        }

        // Optional Tax row (GST / CGST + SGST / IGST)
        if (hasTax) {
            String taxLabel = hasText(data.taxLabel()) ? data.taxLabel() : "GST";
            addLedgerDispatchTotalRow(
                    footer,
                    "",
                    taxLabel,
                    formatIndianNumber(taxAmount),
                    regular,
                    regular,
                    8f,
                    border,
                    false,
                    false
            );
        }

        // Row: Transport | Rounded OFF
        addLedgerDispatchTotalRow(
                footer,
                "Transport : " + (hasText(data.transport()) ? data.transport().trim() : ""),
                "Rounded OFF",
                formatIndianNumber(roundOff),
                regular,
                regular,
                8f,
                border,
                false,
                false
        );

        // Row: Lot No | TOTAL
        addLedgerDispatchTotalRow(
                footer,
                "Lot No : " + (hasText(data.lotNo()) ? data.lotNo().trim() : ""),
                "TOTAL",
                formatIndianNumber(roundedTotal),
                regular,
                bold,
                9f,
                border,
                true,
                true
        );

        // Optional Return / Settlement Summary for invoices with returns, refunds, or payments
        BigDecimal returnedTotal = data.returnedTotal() != null ? data.returnedTotal() : BigDecimal.ZERO;
        BigDecimal refundedAmount = data.refundedAmount() != null ? data.refundedAmount() : BigDecimal.ZERO;
        BigDecimal paidAmount = data.paidAmount() != null ? data.paidAmount() : BigDecimal.ZERO;
        BigDecimal balanceAmount = data.balanceAmount();
        boolean showSettlement = returnedTotal.compareTo(BigDecimal.ZERO) > 0
                || refundedAmount.compareTo(BigDecimal.ZERO) > 0
                || paidAmount.compareTo(BigDecimal.ZERO) > 0;
        if (showSettlement) {
            StringBuilder settlement = new StringBuilder();
            if (returnedTotal.compareTo(BigDecimal.ZERO) > 0) {
                settlement.append("Returned Adj.: -").append(formatIndianNumber(returnedTotal));
            }
            if (refundedAmount.compareTo(BigDecimal.ZERO) > 0) {
                if (settlement.length() > 0) settlement.append("  |  ");
                settlement.append("Refunded to Customer: ").append(formatIndianNumber(refundedAmount));
            }
            if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
                if (settlement.length() > 0) settlement.append("  |  ");
                settlement.append("Paid: ").append(formatIndianNumber(paidAmount));
            }
            if (balanceAmount != null) {
                if (settlement.length() > 0) settlement.append("  |  ");
                settlement.append("Balance Due: ").append(formatIndianNumber(balanceAmount));
            }
            footer.addCell(new Cell(1, 7)
                    .setBorderTop(border)
                    .setBorderBottom(Border.NO_BORDER)
                    .setBorderLeft(border)
                    .setBorderRight(border)
                    .setPaddingTop(3f).setPaddingBottom(3f).setPaddingLeft(7f).setPaddingRight(7f)
                    .add(new Paragraph(settlement.toString())
                            .setFont(regular).setFontSize(7.5f).setFontColor(LEDGER_BORDER_COLOR).setMargin(0f)));
        }

        // 3. Amount in Words Row
        Cell wordsCell = new Cell(1, 7)
                .setBorderTop(border)
                .setBorderBottom(border)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(5f)
                .setPaddingBottom(5f)
                .setPaddingLeft(7f)
                .setPaddingRight(7f)
                .add(new Paragraph("Rupees : " + amountToIndianWords(roundedTotal))
                        .setFont(bold)
                        .setFontSize(8.2f)
                        .setFontColor(LEDGER_BORDER_COLOR)
                        .setMargin(0f));
        footer.addCell(wordsCell);

        return footer;
    }

    private void addLedgerDispatchTotalRow(
            Table footer,
            String leftText,
            String rightLabel,
            String rightValue,
            PdfFont leftFont,
            PdfFont rightFont,
            float rightFontSize,
            SolidBorder border,
            boolean topBorderOnRight,
            boolean bottomBorder
    ) {
        Cell leftCell = new Cell(1, 4)
                .setBorderTop(Border.NO_BORDER)
                .setBorderBottom(bottomBorder ? border : Border.NO_BORDER)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(2.5f).setPaddingBottom(2.5f).setPaddingLeft(7f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph(leftText)
                        .setFont(leftFont).setFontSize(8f).setFontColor(LEDGER_BORDER_COLOR).setMargin(0f));
        footer.addCell(leftCell);

        Cell labelCell = new Cell(1, 2)
                .setBorderTop(topBorderOnRight ? border : Border.NO_BORDER)
                .setBorderBottom(bottomBorder ? border : Border.NO_BORDER)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(2.5f).setPaddingBottom(2.5f).setPaddingLeft(4f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph(rightLabel)
                        .setFont(rightFont).setFontSize(rightFontSize).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f));
        footer.addCell(labelCell);

        Cell valueCell = new Cell()
                .setBorderTop(topBorderOnRight ? border : Border.NO_BORDER)
                .setBorderBottom(bottomBorder ? border : Border.NO_BORDER)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(2.5f).setPaddingBottom(2.5f).setPaddingLeft(3f).setPaddingRight(4f)
                .setVerticalAlignment(VerticalAlignment.MIDDLE)
                .add(new Paragraph(rightValue)
                        .setFont(rightFont).setFontSize(rightFontSize).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.RIGHT).setMargin(0f));
        footer.addCell(valueCell);
    }

    private void addMetaRow(Table metaKv, PdfFont bold, PdfFont regular, String label, String value) {
        metaKv.addCell(new Cell().setBorder(Border.NO_BORDER).setPaddingTop(1.5f).setPaddingBottom(1.5f).setPaddingLeft(0f).setPaddingRight(2f)
                .add(new Paragraph(label).setFont(bold).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR).setMargin(0f)));
        metaKv.addCell(new Cell().setBorder(Border.NO_BORDER).setPaddingTop(1.5f).setPaddingBottom(1.5f).setPaddingLeft(0f).setPaddingRight(2f)
                .add(new Paragraph(":").setFont(bold).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(TextAlignment.CENTER).setMargin(0f)));
        metaKv.addCell(new Cell().setBorder(Border.NO_BORDER).setPaddingTop(1.5f).setPaddingBottom(1.5f).setPaddingLeft(2f).setPaddingRight(0f)
                .add(new Paragraph(value != null ? value : "").setFont(regular).setFontSize(8.5f).setFontColor(LEDGER_BORDER_COLOR).setMargin(0f)));
    }

    private Cell createLedgerDataCell(String text, PdfFont font, float fontSize, TextAlignment align, SolidBorder border) {
        return new Cell()
                .setBorderTop(Border.NO_BORDER)
                .setBorderBottom(Border.NO_BORDER)
                .setBorderLeft(border)
                .setBorderRight(border)
                .setPaddingTop(3f)
                .setPaddingBottom(3f)
                .setPaddingLeft(3.5f)
                .setPaddingRight(3.5f)
                .setVerticalAlignment(VerticalAlignment.TOP)
                .add(new Paragraph(text != null ? text : "")
                        .setFont(font)
                        .setFontSize(fontSize)
                        .setFontColor(LEDGER_BORDER_COLOR)
                        .setTextAlignment(align)
                        .setMultipliedLeading(1.1f)
                        .setMargin(0f));
    }

    private float measureTableHeight(Table table, Document doc, float usableWidth) {
        try {
            LayoutResult result = table.createRendererSubTree()
                    .setParent(doc.getRenderer())
                    .layout(new LayoutContext(new LayoutArea(1, new Rectangle(0, 0, usableWidth, 1000))));
            return result != null && result.getOccupiedArea() != null
                    ? result.getOccupiedArea().getBBox().getHeight()
                    : 0f;
        } catch (Exception e) {
            return 0f;
        }
    }

    private PdfFont createStandardFont(String fontName) {
        try {
            return PdfFontFactory.createFont(fontName);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load standard PDF font: " + fontName, e);
        }
    }

    private String resolvePartyName(Customer customer) {
        if (customer == null) {
            return "Walk-in Customer";
        }
        if (hasText(customer.getCompany())) {
            return customer.getCompany().trim();
        }
        if (hasText(customer.getName())) {
            return customer.getName().trim();
        }
        return "Walk-in Customer";
    }

    private String resolvePartyLocation(Customer customer) {
        if (customer == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (hasText(customer.getCity())) {
            sb.append(customer.getCity().trim());
        }
        if (hasText(customer.getState())) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(customer.getState().trim());
        }
        if (sb.length() == 0 && hasText(customer.getBillingAddress())) {
            sb.append(customer.getBillingAddress().trim().replaceAll("\\s*\\r?\\n\\s*", ", "));
        }
        return sb.toString();
    }

    private String formatItemDescription(Product product) {
        if (product == null) {
            return "ITEM";
        }
        String name = hasText(product.getName()) ? product.getName().trim() : "ITEM";
        if (hasText(product.getSize())) {
            String size = product.getSize().trim();
            if (!name.toUpperCase().contains(size.toUpperCase())) {
                return name + " " + size;
            }
        }
        return name;
    }

    private String resolveItemUnit(Product product) {
        if (product != null && hasText(product.getUnit())) {
            return product.getUnit().trim().toUpperCase();
        }
        return "NOS";
    }

    private String resolveTaxLabel(StoreProfile profile, Customer customer, BigDecimal taxPercentage) {
        String storeGst = profile != null && profile.gstNumber() != null ? profile.gstNumber().trim() : "";
        String storeState = profile != null && profile.state() != null ? profile.state().trim() : "";
        String storeStateCode = storeGst.length() >= 2 ? storeGst.substring(0, 2) : "";

        String custGst = customer != null && customer.getGstNumber() != null ? customer.getGstNumber().trim() : "";
        String custState = customer != null && customer.getState() != null ? customer.getState().trim() : "";
        String custStateCode = custGst.length() >= 2 ? custGst.substring(0, 2) : "";

        boolean isInterState = false;
        if (!storeStateCode.isEmpty() && !custStateCode.isEmpty()) {
            isInterState = !storeStateCode.equalsIgnoreCase(custStateCode);
        } else if (!storeState.isEmpty() && !custState.isEmpty()) {
            isInterState = !storeState.equalsIgnoreCase(custState);
        }

        String rateStr = "";
        if (taxPercentage != null && taxPercentage.compareTo(BigDecimal.ZERO) > 0) {
            rateStr = " (" + taxPercentage.stripTrailingZeros().toPlainString() + "%)";
        }
        return (isInterState ? "IGST" : "CGST + SGST") + rateStr;
    }

    private record LedgerItemRow(
            String description,
            String remark,
            BigDecimal qty,
            String unit,
            BigDecimal rate,
            BigDecimal amount
    ) {}

    private record LedgerDocumentData(
            String title,
            String storeName,
            String partyName,
            String partyLocation,
            String voucherNo,
            LocalDate date,
            List<LedgerItemRow> items,
            BigDecimal netAmount,
            BigDecimal freight,
            BigDecimal discount,
            BigDecimal taxAmount,
            String taxLabel,
            BigDecimal returnedTotal,
            BigDecimal refundedAmount,
            BigDecimal paidAmount,
            BigDecimal balanceAmount,
            String lrNo,
            String transport,
            String lotNo
    ) {}

    public byte[] generatePurchaseOrderPdf(PurchaseOrder po) {
        return CrmMetricsService.timePdf(crmMetricsService, "purchase_order", () -> buildPurchaseOrderPdf(po));
    }

    private byte[] buildPurchaseOrderPdf(PurchaseOrder po) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfWriter writer = new PdfWriter(baos);
        PdfDocument pdfDoc = new PdfDocument(writer);
        Document doc = new Document(pdfDoc);

        StoreProfile profile = loadStoreProfile(po != null ? po.getStoreId() : null);

        // Header Table
        Table headerTable = new Table(UnitValue.createPercentArray(new float[]{60, 40})).useAllAvailableWidth();
        Cell poOrgCell = new Cell().setBorder(com.itextpdf.layout.borders.Border.NO_BORDER);
        if (hasText(profile.companyName())) {
            poOrgCell.add(new Paragraph(profile.companyName()).setBold().setFontSize(18));
        }
        String poOrgDetails = profile.formattedDetails(false);
        if (hasText(poOrgDetails)) {
            poOrgCell.add(new Paragraph(poOrgDetails).setFontSize(9));
        }
        headerTable.addCell(poOrgCell);
        
        headerTable.addCell(new Cell().add(new Paragraph("PURCHASE ORDER").setBold().setFontSize(20).setTextAlignment(TextAlignment.RIGHT))
                .add(new Paragraph("PO #: " + po.getPoNumber()).setBold().setFontSize(10).setTextAlignment(TextAlignment.RIGHT))
                .add(new Paragraph("Date: " + po.getOrderDate().toString()).setFontSize(9).setTextAlignment(TextAlignment.RIGHT))
                .add(new Paragraph("Status: " + po.getStatus().name()).setFontSize(9).setTextAlignment(TextAlignment.RIGHT))
                .setBorder(com.itextpdf.layout.borders.Border.NO_BORDER));
        
        doc.add(headerTable);
        doc.add(new Paragraph("\n"));

        // Distributor Info Table
        Table distTable = new Table(UnitValue.createPercentArray(new float[]{100})).useAllAvailableWidth();
        Distributor distributor = po.getDistributor();
        String distName = distributor != null ? distributor.getName() : "N/A";
        String distContact = distributor != null && distributor.getContactPerson() != null ? distributor.getContactPerson() : "";
        String distPhone = distributor != null && distributor.getPhoneNumber() != null ? distributor.getPhoneNumber() : "";
        String distEmail = distributor != null && distributor.getEmail() != null ? distributor.getEmail() : "";
        String distAddr = distributor != null && distributor.getAddress() != null ? distributor.getAddress() : "";
        String distGst = distributor != null && distributor.getGstNumber() != null ? distributor.getGstNumber() : "";

        distTable.addCell(new Cell().add(new Paragraph("VENDOR / DISTRIBUTOR:").setBold().setFontSize(10))
                .add(new Paragraph(distName).setBold().setFontSize(11))
                .add(new Paragraph((!distContact.isBlank() ? "Attn: " + distContact + "\n" : "") +
                        (!distAddr.isBlank() ? distAddr + "\n" : "") +
                        "Phone: " + distPhone + " | Email: " + distEmail +
                        (!distGst.isBlank() ? " | GSTIN: " + distGst : "")).setFontSize(9))
                .setPadding(8));
        
        doc.add(distTable);
        doc.add(new Paragraph("\n"));

        // Items Table
        Table itemsTable = new Table(UnitValue.createPercentArray(new float[]{40, 15, 15, 15, 15})).useAllAvailableWidth();
        itemsTable.addHeaderCell(new Cell().add(new Paragraph("Product / SKU").setBold()).setFontSize(9));
        itemsTable.addHeaderCell(new Cell().add(new Paragraph("Ordered").setBold().setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
        itemsTable.addHeaderCell(new Cell().add(new Paragraph("Unit Cost").setBold().setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
        itemsTable.addHeaderCell(new Cell().add(new Paragraph("GST %").setBold().setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
        itemsTable.addHeaderCell(new Cell().add(new Paragraph("Total").setBold().setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));

        if (po.getItems() != null) {
            for (PurchaseOrderItem item : po.getItems()) {
                String prodName = item.getProduct() != null ? item.getProduct().getName() : "Item";
                String prodSku = item.getProduct() != null ? item.getProduct().getSku() : "";
                StringBuilder desc = new StringBuilder(prodName);
                if (!prodSku.isBlank()) desc.append("\nSKU: ").append(prodSku);
                if (item.getHsnCode() != null && !item.getHsnCode().isBlank()) {
                    desc.append(" | HSN: ").append(item.getHsnCode());
                }
                if (item.getBarcode() != null && !item.getBarcode().isBlank()) {
                    desc.append(" | Barcode: ").append(item.getBarcode());
                }
                itemsTable.addCell(new Cell().add(new Paragraph(desc.toString())).setFontSize(8));
                itemsTable.addCell(new Cell().add(new Paragraph(String.valueOf(item.getQuantity())).setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
                itemsTable.addCell(new Cell().add(new Paragraph("Rs. " + item.getUnitCost()).setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
                itemsTable.addCell(new Cell().add(new Paragraph((item.getGstRate() != null ? item.getGstRate() + "%" : "0%")).setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
                itemsTable.addCell(new Cell().add(new Paragraph("Rs. " + item.getLineTotal()).setTextAlignment(TextAlignment.RIGHT)).setFontSize(9));
            }
        }
        doc.add(itemsTable);
        doc.add(new Paragraph("\n"));

        // Totals Table
        Table totalsTable = new Table(UnitValue.createPercentArray(new float[]{55, 45})).useAllAvailableWidth();
        Cell poNotesCell = new Cell().setBorder(com.itextpdf.layout.borders.Border.NO_BORDER);
        if (hasText(po.getNotes())) {
            poNotesCell.add(new Paragraph("Notes / Delivery Terms:\n" + org.springframework.web.util.HtmlUtils.htmlUnescape(po.getNotes())).setFontSize(8));
        }
        totalsTable.addCell(poNotesCell);
        
        Table amountTable = new Table(UnitValue.createPercentArray(new float[]{60, 40})).useAllAvailableWidth();
        amountTable.addCell(new Cell().add(new Paragraph("Subtotal:")).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(9));
        amountTable.addCell(new Cell().add(new Paragraph("Rs. " + po.getSubtotal()).setTextAlignment(TextAlignment.RIGHT)).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(9));
        
        amountTable.addCell(new Cell().add(new Paragraph("Tax (" + po.getTaxPercentage() + "%):")).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(9));
        amountTable.addCell(new Cell().add(new Paragraph("Rs. " + po.getTaxAmount()).setTextAlignment(TextAlignment.RIGHT)).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(9));

        amountTable.addCell(new Cell().add(new Paragraph("Grand Total:")).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(10).setBold());
        amountTable.addCell(new Cell().add(new Paragraph("Rs. " + po.getTotal()).setTextAlignment(TextAlignment.RIGHT)).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(10).setBold());

        amountTable.addCell(new Cell().add(new Paragraph("Paid Amount:")).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(10).setBold());
        amountTable.addCell(new Cell().add(new Paragraph("Rs. " + po.getPaidAmount()).setTextAlignment(TextAlignment.RIGHT)).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(10).setBold());

        amountTable.addCell(new Cell().add(new Paragraph("Balance Due:")).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(11).setBold());
        amountTable.addCell(new Cell().add(new Paragraph("Rs. " + po.getBalanceAmount()).setTextAlignment(TextAlignment.RIGHT)).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER).setFontSize(11).setBold());

        totalsTable.addCell(new Cell().add(amountTable).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER));
        
        doc.add(totalsTable);

        doc.close();
        return baos.toByteArray();
    }

    private StoreProfile loadStoreProfile(Long entityStoreId) {
        Long storeId = entityStoreId != null ? entityStoreId : com.sanitaryware.crm.security.TenantContext.getStoreId();
        SystemSettings settings = loadSettingsForStore(storeId);
        Store store = (storeId != null && storeRepository != null)
                ? storeRepository.findById(storeId).orElse(null)
                : null;

        String companyName = firstText(
                settings != null ? settings.getCompanyName() : null,
                store != null ? store.getName() : null);
        String address = settings != null && hasText(settings.getAddress()) ? settings.getAddress().trim() : "";
        String city = settings != null && hasText(settings.getCity()) ? settings.getCity().trim() : "";
        String state = settings != null && hasText(settings.getState()) ? settings.getState().trim() : "";
        String pincode = settings != null && hasText(settings.getPincode()) ? settings.getPincode().trim() : "";
        String phone = firstText(
                settings != null ? settings.getPhone() : null,
                store != null ? store.getContactPhone() : null);
        String email = firstText(
                settings != null ? settings.getEmail() : null,
                store != null ? store.getContactEmail() : null);
        String gstNumber = firstText(
                settings != null ? settings.getGstNumber() : null,
                store != null ? store.getGstNumber() : null);
        String website = settings != null && hasText(settings.getWebsite()) ? settings.getWebsite().trim() : "";

        return new StoreProfile(companyName, address, city, state, pincode, phone, email, gstNumber, website);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String firstText(String primary, String secondary) {
        if (hasText(primary)) return primary.trim();
        if (hasText(secondary)) return secondary.trim();
        return "";
    }

    private record StoreProfile(
            String companyName,
            String address,
            String city,
            String state,
            String pincode,
            String phone,
            String email,
            String gstNumber,
            String website
    ) {
        String formattedDetails(boolean includeWebsite) {
            StringBuilder sb = new StringBuilder();
            if (hasText(address)) {
                sb.append(address);
            }
            StringBuilder cityLine = new StringBuilder();
            if (hasText(city)) cityLine.append(city);
            if (hasText(state)) {
                if (cityLine.length() > 0) cityLine.append(", ");
                cityLine.append(state);
            }
            if (hasText(pincode)) {
                if (cityLine.length() > 0) cityLine.append(" - ");
                cityLine.append(pincode);
            }
            if (cityLine.length() > 0) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(cityLine);
            }
            StringBuilder contactLine = new StringBuilder();
            if (hasText(phone)) contactLine.append("Phone: ").append(phone);
            if (hasText(email)) {
                if (contactLine.length() > 0) contactLine.append(" | ");
                contactLine.append("Email: ").append(email);
            }
            if (contactLine.length() > 0) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(contactLine);
            }
            StringBuilder regLine = new StringBuilder();
            if (hasText(gstNumber)) regLine.append("GSTIN: ").append(gstNumber);
            if (includeWebsite && hasText(website)) {
                if (regLine.length() > 0) regLine.append(" | ");
                regLine.append("Web: ").append(website);
            }
            if (regLine.length() > 0) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(regLine);
            }
            return sb.toString();
        }
    }
}
