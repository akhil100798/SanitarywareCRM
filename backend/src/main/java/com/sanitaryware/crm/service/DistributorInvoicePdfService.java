package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.DistributorInvoiceConfirmRequest;
import com.sanitaryware.crm.dto.DistributorInvoiceDTO;
import com.sanitaryware.crm.dto.DistributorInvoiceItemDTO;
import com.sanitaryware.crm.dto.DistributorInvoicePreviewResponse;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.DistributorInvoice;
import com.sanitaryware.crm.entity.DistributorInvoiceItem;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.DistributorInvoiceRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class DistributorInvoicePdfService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private static final Pattern GSTIN_PATTERN = Pattern.compile("(?i)(?:GSTIN|GST\\s*NO\\.?)\\s*[:\\-]?\\s*([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z])");
    private static final Pattern INVOICE_NO_PATTERN = Pattern.compile("(?i)(?:invoice|inv|bill)\\s*(?:no\\.?|number|#)\\s*[:\\-]\\s*([A-Z0-9][A-Z0-9\\-/]{1,35})");
    private static final Pattern DATE_LABELED_PATTERN = Pattern.compile("(?i)(?:invoice|inv|bill)?\\s*(?:date|dated)\\s*[:\\-]\\s*(\\d{1,2}[\\-/]\\d{1,2}[\\-/]\\d{2,4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\s+[A-Za-z]{3,9}\\s+\\d{2,4})");
    private static final Pattern HEADER_DISCOUNT_PATTERN = Pattern.compile("(?i)(?:trade|dealer|distributor|store|cash|scheme|special|less\\s+disc(?:ount)?|disc(?:ount)?)[^\\d\\n%]{0,18}(\\d{1,2}(?:\\.\\d{1,2})?)(?:\\s*\\+\\s*(\\d{1,2}(?:\\.\\d{1,2})?))?\\s*%");
    private static final Pattern COMPOSITE_DISCOUNT_TOKEN = Pattern.compile("(\\d{1,2}(?:\\.\\d{1,2})?)\\s*\\+\\s*(\\d{1,2}(?:\\.\\d{1,2})?)\\s*%?");
    private static final Pattern PERCENT_TOKEN = Pattern.compile("(\\d{1,2}(?:\\.\\d{1,2})?)\\s*%");
    private static final Pattern HSN_TOKEN_PATTERN = Pattern.compile("(?<![A-Za-z0-9])(\\d{4}|\\d{6}|\\d{8})(?![A-Za-z0-9])");
    private static final Pattern QTY_UNIT_PATTERN = Pattern.compile("(?i)(?<!\\d)(\\d{1,6})\\s*(NOS|PCS|PC|NO|SET|SETS|BOX|BOXES|EA|UNIT|UNITS|MTR|KGS|KG)\\b");
    private static final Pattern SKU_CANDIDATE_PATTERN = Pattern.compile("\\b([A-Z0-9][A-Z0-9\\-/]{2,24})\\b");
    private static final Pattern MONEY_TOKEN_PATTERN = Pattern.compile("(?<![\\d.])(\\d{1,3}(?:,\\d{2,3})*(?:\\.\\d{1,2})|\\d+(?:\\.\\d{1,2})?)(?!\\d)");
    private static final Pattern NOISE_LINE_PATTERN = Pattern.compile("(?i)^(?:total|sub\\s*total|subtotal|grand\\s*total|taxable\\s*value|cgst|sgst|igst|round\\s*off|bank\\s*details|account\\s*no|ifsc|terms|authorised|authorized|signatory|amount\\s*in\\s*words|sr\\.?\\s*no\\.?|sl\\.?\\s*no\\.?|particulars\\s+hsn|item\\s+description|description\\s+hsn|product\\s+(?:name|details)\\s+hsn|page\\s+\\d+|invoice\\s*(?:no|number|date)|inv\\.?\\s*no|bill\\s*(?:no|number|date)|gstin|e-?way\\s*bill|vehicle\\s*no|place\\s*of\\s*supply|buyer|consignee).*");
    private static final Pattern INLINE_DATE_PATTERN = Pattern.compile("\\b(?:\\d{1,2}[\\-/]\\d{1,2}[\\-/]\\d{2,4}|\\d{4}-\\d{2}-\\d{2})\\b");

    private final BrandRepository brandRepository;
    private final DistributorRepository distributorRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final DistributorInvoiceRepository distributorInvoiceRepository;
    private final AuditService auditService;
    private final EntityManager entityManager;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private StoreCacheEvictor storeCacheEvictor;

    @Transactional(readOnly = true)
    public DistributorInvoicePreviewResponse previewInvoice(
            Long brandId,
            Long distributorId,
            String supplierName,
            MultipartFile file) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(brandId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + brandId));

        Distributor distributor = null;
        if (distributorId != null) {
            distributor = distributorRepository.findByIdAndStoreId(distributorId, storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Distributor not found with id: " + distributorId));
        }

        validatePdfFile(file);

        byte[] pdfBytes;
        try {
            pdfBytes = file.getBytes();
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to read distributor invoice PDF", ex);
        }

        String sha256 = sha256Hex(pdfBytes);
        List<String> warnings = new ArrayList<>();

        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String fullText = stripper.getText(document);

            InvoiceMetadata metadata = extractMetadata(fullText, distributor, supplierName);
            List<ParsedInvoiceLine> parsedLines = parseInvoiceLines(fullText, metadata.headerDiscountPct());

            if (parsedLines.isEmpty()) {
                warnings.add("No tabular line items with quantities were automatically detected in this PDF. You can switch to manual entry or check if this PDF is a scanned image.");
            }

            // Include all brand products (including catalog-only isDealt = false) for matching
            List<Product> brandProducts = productRepository.findByStoreIdAndBrandId(storeId, brandId);
            ProductMatcher matcher = new ProductMatcher(brandProducts);

            List<DistributorInvoiceItemDTO> previewItems = new ArrayList<>();
            int matchedCount = 0;
            int totalQty = 0;
            BigDecimal grossSum = ZERO;
            BigDecimal netSum = ZERO;

            for (ParsedInvoiceLine line : parsedLines) {
                ProductMatcher.MatchResult match = matcher.match(line);
                Product p = match.product();
                boolean isMatched = p != null;
                if (isMatched) matchedCount++;

                int qty = Math.max(1, line.quantity());
                totalQty += qty;

                BigDecimal effectiveDiscount = combineDiscounts(line.storeDiscountPercentage(), line.secondaryDiscountPercentage());
                BigDecimal unitRate = line.unitRate() != null ? line.unitRate() : (p != null && p.getMrp() != null ? p.getMrp() : ZERO);
                BigDecimal netUnitCost = line.netUnitCost();
                if (netUnitCost == null || netUnitCost.signum() <= 0) {
                    netUnitCost = applyDiscount(unitRate, effectiveDiscount);
                }
                BigDecimal lineTotal = line.lineTotal() != null && line.lineTotal().signum() > 0
                        ? line.lineTotal()
                        : netUnitCost.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);

                BigDecimal grossLine = unitRate.signum() > 0
                        ? unitRate.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP)
                        : lineTotal;

                grossSum = grossSum.add(grossLine);
                netSum = netSum.add(lineTotal);

                String effectiveHsn = StringUtils.hasText(line.hsnCode())
                        ? line.hsnCode()
                        : (p != null && StringUtils.hasText(p.getHsnCode()) && !"--".equals(p.getHsnCode()) ? p.getHsnCode() : null);

                BigDecimal gstRate = line.gstRate() != null
                        ? line.gstRate()
                        : (p != null && p.getGstRate() != null ? p.getGstRate() : deriveGstRate(effectiveHsn));

                previewItems.add(DistributorInvoiceItemDTO.builder()
                        .productId(p != null ? p.getId() : null)
                        .matchedSku(p != null ? p.getSku() : null)
                        .matchedProductName(p != null ? p.getName() : null)
                        .matchMethod(match.method())
                        .matched(isMatched)
                        .currentlyDealt(p != null ? Boolean.TRUE.equals(p.getIsDealt()) : null)
                        .currentStock(p != null ? p.getStockQuantity() : null)
                        .sku(StringUtils.hasText(line.sku()) ? line.sku() : (p != null ? p.getSku() : null))
                        .hsnCode(effectiveHsn)
                        .productName(line.productName())
                        .quantity(qty)
                        .unitRate(unitRate.setScale(2, RoundingMode.HALF_UP))
                        .mrp(p != null && p.getMrp() != null ? p.getMrp() : unitRate.setScale(2, RoundingMode.HALF_UP))
                        .storeDiscountPercentage(effectiveDiscount)
                        .secondaryDiscountPercentage(line.secondaryDiscountPercentage())
                        .netUnitCost(netUnitCost.setScale(2, RoundingMode.HALF_UP))
                        .gstRate(gstRate)
                        .lineTotal(lineTotal)
                        .createIfMissing(!isMatched && StringUtils.hasText(line.sku()))
                        .build());
            }

            BigDecimal discountAmount = grossSum.compareTo(netSum) > 0
                    ? grossSum.subtract(netSum).setScale(2, RoundingMode.HALF_UP)
                    : ZERO;

            BigDecimal overallDiscountPct = metadata.headerDiscountPct();
            if (overallDiscountPct == null && grossSum.signum() > 0 && discountAmount.signum() > 0) {
                overallDiscountPct = discountAmount.multiply(HUNDRED)
                        .divide(grossSum, 2, RoundingMode.HALF_UP);
            }

            return DistributorInvoicePreviewResponse.builder()
                    .brandId(brand.getId())
                    .brandName(brand.getName())
                    .distributorId(distributor != null ? distributor.getId() : null)
                    .supplierName(metadata.supplierName())
                    .supplierGstin(metadata.gstin())
                    .invoiceNumber(metadata.invoiceNumber())
                    .invoiceDate(metadata.invoiceDate())
                    .fileName(file.getOriginalFilename() != null ? file.getOriginalFilename() : "distributor-invoice.pdf")
                    .fileSha256(sha256)
                    .pageCount(document.getNumberOfPages())
                    .totalParsedLines(previewItems.size())
                    .matchedLinesCount(matchedCount)
                    .unmatchedLinesCount(previewItems.size() - matchedCount)
                    .totalQuantity(totalQty)
                    .grossAmount(grossSum.setScale(2, RoundingMode.HALF_UP))
                    .storeDiscountPercentage(overallDiscountPct)
                    .storeDiscountAmount(discountAmount)
                    .netAmount(netSum.setScale(2, RoundingMode.HALF_UP))
                    .items(previewItems)
                    .warnings(warnings)
                    .build();
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not parse the distributor invoice PDF: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public DistributorInvoiceDTO confirmInvoice(DistributorInvoiceConfirmRequest request) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(request.getBrandId(), storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + request.getBrandId()));

        Distributor distributor = null;
        if (request.getDistributorId() != null) {
            distributor = distributorRepository.findByIdAndStoreId(request.getDistributorId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Distributor not found with id: " + request.getDistributorId()));
        }

        // Collect & resolve productIds deterministically so locks are acquired in ascending ID order
        Map<Long, List<DistributorInvoiceConfirmRequest.ConfirmLine>> linesByProductId = new TreeMap<>();
        List<DistributorInvoiceConfirmRequest.ConfirmLine> unmatchedLines = new ArrayList<>();

        for (DistributorInvoiceConfirmRequest.ConfirmLine line : request.getItems()) {
            if (line.getQuantity() == null || line.getQuantity() <= 0) {
                throw new BusinessValidationException("Quantity must be greater than zero for " + line.getProductName());
            }
            Long targetProductId = line.getProductId();
            if (targetProductId == null && StringUtils.hasText(line.getSku())) {
                Product bySku = productRepository.findBySkuAndStoreId(line.getSku().trim(), storeId).orElse(null);
                if (bySku != null && bySku.getBrand() != null && brand.getId().equals(bySku.getBrand().getId())) {
                    targetProductId = bySku.getId();
                }
            }
            if (targetProductId != null) {
                linesByProductId.computeIfAbsent(targetProductId, k -> new ArrayList<>()).add(line);
            } else {
                unmatchedLines.add(line);
            }
        }

        Category fallbackCategory = null;
        if (unmatchedLines.stream().anyMatch(l -> Boolean.TRUE.equals(l.getCreateIfMissing()))) {
            fallbackCategory = resolveFallbackCategory(storeId, brand.getId());
        }

        DistributorInvoice invoice = DistributorInvoice.builder()
                .storeId(storeId)
                .brand(brand)
                .distributor(distributor)
                .supplierName(StringUtils.hasText(request.getSupplierName())
                        ? request.getSupplierName().trim()
                        : (distributor != null ? distributor.getName() : null))
                .invoiceNumber(StringUtils.hasText(request.getInvoiceNumber()) ? request.getInvoiceNumber().trim() : null)
                .invoiceDate(request.getInvoiceDate())
                .fileName(StringUtils.hasText(request.getFileName()) ? request.getFileName().trim() : "manual-or-pdf.pdf")
                .fileSha256(StringUtils.hasText(request.getFileSha256()) ? request.getFileSha256().trim() : sha256Hex(("MANUAL-" + System.nanoTime()).getBytes(StandardCharsets.UTF_8)))
                .notes(request.getNotes())
                .createdBy(resolveCurrentUserId())
                .items(new ArrayList<>())
                .build();

        int totalItems = 0;
        int totalQuantity = 0;
        BigDecimal grossSum = ZERO;
        BigDecimal netSum = ZERO;

        // Lock & update existing products in sorted ID order
        for (Map.Entry<Long, List<DistributorInvoiceConfirmRequest.ConfirmLine>> entry : linesByProductId.entrySet()) {
            Long productId = entry.getKey();
            Product product = productRepository.findByIdAndStoreIdForUpdate(productId, storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
            entityManager.refresh(product, LockModeType.PESSIMISTIC_WRITE);

            for (DistributorInvoiceConfirmRequest.ConfirmLine line : entry.getValue()) {
                BigDecimal effectiveDiscount = resolveLineDiscount(line, request.getStoreDiscountPercentage());
                BigDecimal unitRate = line.getUnitRate() != null && line.getUnitRate().signum() > 0
                        ? line.getUnitRate()
                        : (product.getMrp() != null ? product.getMrp() : ZERO);
                BigDecimal netUnitCost = resolveNetUnitCost(line, unitRate, effectiveDiscount);
                BigDecimal lineTotal = resolveLineTotal(line, netUnitCost);

                int currentStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
                product.setStockQuantity(currentStock + line.getQuantity());
                // Activating stock makes this SKU an actively dealt store product shown in Products tab
                product.setIsDealt(true);
                product.setIsActive(true);
                product.setIsAvailable(true);
                if (netUnitCost.signum() > 0) {
                    product.setPurchasePrice(netUnitCost);
                }
                if (effectiveDiscount != null) {
                    product.setPurchaseDiscountPercentage(effectiveDiscount);
                }
                if ((!StringUtils.hasText(product.getHsnCode()) || "--".equals(product.getHsnCode()))
                        && isValidHsn(line.getHsnCode())) {
                    product.setHsnCode(line.getHsnCode().trim());
                }
                if (product.getGstRate() == null) {
                    product.setGstRate(line.getGstRate() != null ? line.getGstRate() : deriveGstRate(product.getHsnCode()));
                }

                product = productRepository.save(product);

                DistributorInvoiceItem itemEntity = DistributorInvoiceItem.builder()
                        .distributorInvoice(invoice)
                        .product(product)
                        .sku(product.getSku())
                        .hsnCode(isValidHsn(line.getHsnCode()) ? line.getHsnCode().trim() : product.getHsnCode())
                        .productName(product.getName())
                        .quantity(line.getQuantity())
                        .unitRate(unitRate)
                        .storeDiscountPercentage(effectiveDiscount)
                        .secondaryDiscountPercentage(line.getSecondaryDiscountPercentage())
                        .netUnitCost(netUnitCost)
                        .gstRate(line.getGstRate() != null ? line.getGstRate() : product.getGstRate())
                        .lineTotal(lineTotal)
                        .matched(true)
                        .build();
                invoice.getItems().add(itemEntity);

                totalItems++;
                totalQuantity += line.getQuantity();
                grossSum = grossSum.add(unitRate.multiply(BigDecimal.valueOf(line.getQuantity())));
                netSum = netSum.add(lineTotal);
            }
        }

        // Handle unmatched lines: create new dealt products only when explicitly requested
        for (DistributorInvoiceConfirmRequest.ConfirmLine line : unmatchedLines) {
            BigDecimal effectiveDiscount = resolveLineDiscount(line, request.getStoreDiscountPercentage());
            BigDecimal unitRate = line.getUnitRate() != null ? line.getUnitRate() : ZERO;
            BigDecimal netUnitCost = resolveNetUnitCost(line, unitRate, effectiveDiscount);
            BigDecimal lineTotal = resolveLineTotal(line, netUnitCost);

            Product createdProduct = null;
            boolean matchedOrCreated = false;
            if (Boolean.TRUE.equals(line.getCreateIfMissing()) && fallbackCategory != null) {
                String sku = normalizeOrGenerateSku(line.getSku(), brand.getId(), storeId);
                BigDecimal positiveMrp = unitRate.signum() > 0 ? unitRate : (netUnitCost.signum() > 0 ? netUnitCost : BigDecimal.ONE);
                String hsn = isValidHsn(line.getHsnCode()) ? line.getHsnCode().trim() : null;
                BigDecimal gst = line.getGstRate() != null ? line.getGstRate() : deriveGstRate(hsn);

                Product p = new Product();
                p.setStoreId(storeId);
                p.setSku(sku);
                p.setName(limit(line.getProductName().trim(), 200));
                p.setDescription("Added via Distributor Invoice " + (invoice.getInvoiceNumber() != null ? invoice.getInvoiceNumber() : invoice.getFileName()));
                p.setBrand(brand);
                p.setCategory(fallbackCategory);
                p.setMrp(positiveMrp);
                p.setSellingPrice(positiveMrp);
                p.setPurchasePrice(netUnitCost.signum() > 0 ? netUnitCost : null);
                p.setPurchaseDiscountPercentage(effectiveDiscount);
                p.setStockQuantity(line.getQuantity());
                p.setReorderLevel(10);
                p.setUnit("Piece");
                p.setHsnCode(hsn != null ? hsn : "--");
                p.setGstRate(gst);
                p.setIsDealt(true);
                p.setIsActive(true);
                p.setIsAvailable(true);
                p.setIsFeatured(false);
                createdProduct = productRepository.save(p);
                matchedOrCreated = true;
            }

            DistributorInvoiceItem itemEntity = DistributorInvoiceItem.builder()
                    .distributorInvoice(invoice)
                    .product(createdProduct)
                    .sku(createdProduct != null ? createdProduct.getSku() : (StringUtils.hasText(line.getSku()) ? line.getSku().trim() : null))
                    .hsnCode(isValidHsn(line.getHsnCode()) ? line.getHsnCode().trim() : null)
                    .productName(limit(line.getProductName().trim(), 255))
                    .quantity(line.getQuantity())
                    .unitRate(unitRate)
                    .storeDiscountPercentage(effectiveDiscount)
                    .secondaryDiscountPercentage(line.getSecondaryDiscountPercentage())
                    .netUnitCost(netUnitCost)
                    .gstRate(line.getGstRate())
                    .lineTotal(lineTotal)
                    .matched(matchedOrCreated)
                    .build();
            invoice.getItems().add(itemEntity);

            if (matchedOrCreated) {
                totalItems++;
                totalQuantity += line.getQuantity();
            }
            grossSum = grossSum.add(unitRate.multiply(BigDecimal.valueOf(line.getQuantity())));
            netSum = netSum.add(lineTotal);
        }

        if (totalQuantity <= 0) {
            throw new BusinessValidationException("Select at least one matched product or enable creating new SKU items to update stock.");
        }

        BigDecimal discountAmount = grossSum.compareTo(netSum) > 0
                ? grossSum.subtract(netSum).setScale(2, RoundingMode.HALF_UP)
                : ZERO;
        BigDecimal overallDiscountPct = request.getStoreDiscountPercentage();
        if (overallDiscountPct == null && grossSum.signum() > 0 && discountAmount.signum() > 0) {
            overallDiscountPct = discountAmount.multiply(HUNDRED).divide(grossSum, 2, RoundingMode.HALF_UP);
        }

        invoice.setTotalItems(totalItems);
        invoice.setTotalQuantity(totalQuantity);
        invoice.setGrossAmount(grossSum.setScale(2, RoundingMode.HALF_UP));
        invoice.setStoreDiscountPercentage(overallDiscountPct);
        invoice.setStoreDiscountAmount(discountAmount);
        invoice.setNetAmount(netSum.setScale(2, RoundingMode.HALF_UP));

        DistributorInvoice saved = distributorInvoiceRepository.save(invoice);

        auditService.logEvent(
                "IMPORT_DISTRIBUTOR_INVOICE",
                "DISTRIBUTOR_INVOICE",
                saved.getId(),
                "Imported distributor invoice "
                        + (saved.getInvoiceNumber() != null ? saved.getInvoiceNumber() : saved.getFileName())
                        + " for brand " + brand.getName()
                        + " (+" + saved.getTotalQuantity() + " units across " + saved.getTotalItems() + " SKUs"
                        + (saved.getStoreDiscountPercentage() != null ? ", store discount " + saved.getStoreDiscountPercentage() + "%" : "")
                        + ")"
        );
        if (storeCacheEvictor != null) {
            storeCacheEvictor.evictDashboardStatsForStore(storeId);
        }

        return toDTO(saved);
    }

    @Transactional(readOnly = true)
    public Page<DistributorInvoiceDTO> getInvoices(Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        return distributorInvoiceRepository.findByStoreIdOrderByCreatedAtDesc(storeId, pageable)
                .map(inv -> toSummaryDTO(inv));
    }

    @Transactional(readOnly = true)
    public DistributorInvoiceDTO getInvoiceById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        DistributorInvoice inv = distributorInvoiceRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Distributor invoice not found with id: " + id));
        return toDTO(inv);
    }

    // --- Parsing & matching helpers ---

    static InvoiceMetadata extractMetadata(String fullText, Distributor distributor, String supplierNameOverride) {
        String gstin = null;
        Matcher gstinMatcher = GSTIN_PATTERN.matcher(fullText);
        if (gstinMatcher.find()) {
            gstin = gstinMatcher.group(1).toUpperCase(Locale.ROOT);
        }

        String invoiceNumber = null;
        Matcher invMatcher = INVOICE_NO_PATTERN.matcher(fullText);
        if (invMatcher.find()) {
            invoiceNumber = invMatcher.group(1).trim();
        }

        LocalDate invoiceDate = null;
        Matcher dateMatcher = DATE_LABELED_PATTERN.matcher(fullText);
        if (dateMatcher.find()) {
            invoiceDate = parseFlexibleDate(dateMatcher.group(1).trim());
        }

        BigDecimal headerDiscountPct = null;
        Matcher discMatcher = HEADER_DISCOUNT_PATTERN.matcher(fullText);
        if (discMatcher.find()) {
            BigDecimal d1 = new BigDecimal(discMatcher.group(1));
            BigDecimal d2 = discMatcher.group(2) != null ? new BigDecimal(discMatcher.group(2)) : null;
            headerDiscountPct = combineDiscounts(d1, d2);
        }

        String supplierName = StringUtils.hasText(supplierNameOverride) ? supplierNameOverride.trim() : null;
        if (!StringUtils.hasText(supplierName) && distributor != null) {
            supplierName = distributor.getName();
        }
        if (!StringUtils.hasText(supplierName)) {
            for (String raw : fullText.split("\\R")) {
                String trimmed = raw.trim();
                if (trimmed.length() >= 4
                        && !trimmed.toUpperCase(Locale.ROOT).contains("TAX INVOICE")
                        && !trimmed.toUpperCase(Locale.ROOT).contains("ORIGINAL FOR")
                        && !trimmed.matches("^\\d.*")) {
                    supplierName = limit(trimmed, 180);
                    break;
                }
            }
        }

        return new InvoiceMetadata(supplierName, gstin, invoiceNumber, invoiceDate, headerDiscountPct);
    }

    static List<ParsedInvoiceLine> parseInvoiceLines(String fullText, BigDecimal defaultDiscountPct) {
        List<ParsedInvoiceLine> parsed = new ArrayList<>();
        if (!StringUtils.hasText(fullText)) {
            return parsed;
        }

        String[] rawLines = fullText.split("\\R");
        List<String> lines = new ArrayList<>();
        for (String raw : rawLines) {
            String normalized = raw.replace('\uFFFD', ' ').replaceAll("\\s+", " ").trim();
            if (!normalized.isBlank()) {
                lines.add(normalized);
            }
        }

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (NOISE_LINE_PATTERN.matcher(line).matches()) {
                continue;
            }
            ParsedInvoiceLine candidate = tryParseLine(line, defaultDiscountPct);
            if (candidate == null && i + 1 < lines.size() && !NOISE_LINE_PATTERN.matcher(lines.get(i + 1)).matches()) {
                // Handle wrapped rows where description/SKU sits on line i and numbers/HSN on line i+1
                String combined = line + " " + lines.get(i + 1);
                candidate = tryParseLine(combined, defaultDiscountPct);
                if (candidate != null) {
                    i++;
                }
            }
            if (candidate != null) {
                parsed.add(candidate);
            }
        }

        return parsed;
    }

    private static ParsedInvoiceLine tryParseLine(String rawLine, BigDecimal defaultDiscountPct) {
        String working = rawLine.trim();
        // Strip leading serial number like "1 " or "1. " or "01)"
        working = working.replaceFirst("^\\d{1,3}[.)]?\\s+", "");
        // Strip inline dates so date components are never mistaken for qty or rates
        working = INLINE_DATE_PATTERN.matcher(working).replaceAll(" ");

        // Extract composite or single discount percentages first so they don't confuse qty/price parsing
        BigDecimal d1 = null;
        BigDecimal d2 = null;
        String withoutDiscounts = working;
        Matcher compDisc = COMPOSITE_DISCOUNT_TOKEN.matcher(withoutDiscounts);
        if (compDisc.find()) {
            d1 = parseDecimalSafe(compDisc.group(1));
            d2 = parseDecimalSafe(compDisc.group(2));
            withoutDiscounts = withoutDiscounts.substring(0, compDisc.start()) + " " + withoutDiscounts.substring(compDisc.end());
        } else {
            Matcher pctMatcher = PERCENT_TOKEN.matcher(withoutDiscounts);
            StringBuffer sb = new StringBuffer();
            while (pctMatcher.find()) {
                BigDecimal val = parseDecimalSafe(pctMatcher.group(1));
                if (val != null && d1 == null) {
                    // Use the first percentage token as store discount; leave subsequent tax % values (e.g. 18% GST) separate
                    d1 = val;
                }
                pctMatcher.appendReplacement(sb, " ");
            }
            pctMatcher.appendTail(sb);
            withoutDiscounts = sb.toString();
        }

        // Identify explicit qty+unit (e.g., "10 NOS", "4 PCS")
        Integer explicitQty = null;
        Matcher qtyUnitMatcher = QTY_UNIT_PATTERN.matcher(withoutDiscounts);
        if (qtyUnitMatcher.find()) {
            explicitQty = parseIntSafe(qtyUnitMatcher.group(1));
            withoutDiscounts = withoutDiscounts.substring(0, qtyUnitMatcher.start()) + " " + withoutDiscounts.substring(qtyUnitMatcher.end());
        }

        // Identify HSN (4, 6, or 8 digits) — prefer standard sanitaryware/hardware GST chapters or 8-digit HSNs
        String hsnCode = null;
        Matcher hsnMatcher = HSN_TOKEN_PATTERN.matcher(withoutDiscounts);
        List<String> numericHsnCandidates = new ArrayList<>();
        while (hsnMatcher.find()) {
            numericHsnCandidates.add(hsnMatcher.group(1));
        }
        // Choose most likely HSN candidate (4/6-digit HSN or known 8-digit sanitaryware/plumbing HSN)
        for (String cand : numericHsnCandidates) {
            if (cand.length() == 8 && (cand.startsWith("3917") || cand.startsWith("3922") || cand.startsWith("6910")
                    || cand.startsWith("7307") || cand.startsWith("7324") || cand.startsWith("8481")
                    || cand.startsWith("7412") || cand.startsWith("4016") || cand.startsWith("7318"))) {
                hsnCode = cand;
                break;
            }
        }
        if (hsnCode == null) {
            for (String cand : numericHsnCandidates) {
                if (cand.length() == 4 || cand.length() == 6) {
                    hsnCode = cand;
                    break;
                }
            }
        }

        // Collect decimal/money numbers & trailing numeric quantities
        List<BigDecimal> numbers = new ArrayList<>();
        List<BigDecimal> decimalPrices = new ArrayList<>();
        Matcher numMatcher = MONEY_TOKEN_PATTERN.matcher(withoutDiscounts);
        int firstNumberStart = -1;
        while (numMatcher.find()) {
            String token = numMatcher.group(1).replace(",", "");
            if (token.equals(hsnCode)) {
                continue;
            }
            // Skip tokens that are embedded inside alphanumeric SKUs like E8306 or T9830A1
            int start = numMatcher.start();
            int end = numMatcher.end();
            boolean precededByLetter = start > 0 && Character.isLetter(withoutDiscounts.charAt(start - 1));
            boolean followedByLetter = end < withoutDiscounts.length() && Character.isLetter(withoutDiscounts.charAt(end));
            if (precededByLetter || followedByLetter) {
                continue;
            }
            BigDecimal val = parseDecimalSafe(token);
            if (val != null) {
                if (token.contains(".")) {
                    if (firstNumberStart < 0) {
                        firstNumberStart = start;
                    }
                    decimalPrices.add(val);
                }
                numbers.add(val);
            }
        }

        // Must have either explicitQty + >=1 price OR >=2 numeric fields (qty + rate/amount)
        Integer qty = explicitQty;
        BigDecimal unitRate = null;
        BigDecimal lineTotal = null;

        if (qty == null) {
            // Look for first reasonable integer quantity in numbers list that isn't a 7-10 digit numeric SKU
            for (int idx = 0; idx < numbers.size(); idx++) {
                BigDecimal n = numbers.get(idx);
                if (n.scale() == 0 && n.intValue() > 0 && n.intValue() <= 9999 && idx < numbers.size() - 1) {
                    qty = n.intValue();
                    numbers.remove(idx);
                    break;
                }
            }
        }

        List<BigDecimal> pricePool = !decimalPrices.isEmpty() ? decimalPrices : numbers;
        if (qty == null || qty <= 0 || pricePool.isEmpty()) {
            return null;
        }

        // Last positive decimal is typically Line Total, earliest decimal is Unit Rate
        if (pricePool.size() == 1) {
            unitRate = pricePool.get(0);
            lineTotal = unitRate.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        } else {
            unitRate = pricePool.get(0);
            lineTotal = pricePool.get(pricePool.size() - 1);
        }

        if (unitRate == null || unitRate.signum() <= 0) {
            return null;
        }

        // Identify SKU candidate in the descriptive left portion
        String leftSegment = firstNumberStart > 0 ? withoutDiscounts.substring(0, firstNumberStart) : withoutDiscounts;
        String sku = extractSkuCandidate(leftSegment, hsnCode);

        // Clean product name from leftover tokens
        String name = cleanName(leftSegment, sku, hsnCode);
        if (!StringUtils.hasText(name) && StringUtils.hasText(sku)) {
            name = "Item " + sku;
        }
        if (!StringUtils.hasText(name)) {
            return null;
        }

        // Discount & net cost resolution
        BigDecimal combinedExplicit = combineDiscounts(d1, d2);
        BigDecimal netUnitCost;
        if (combinedExplicit != null) {
            netUnitCost = applyDiscount(unitRate, combinedExplicit);
        } else if (lineTotal != null && unitRate.multiply(BigDecimal.valueOf(qty)).compareTo(lineTotal) > 0) {
            // Infer store discount % directly from gross (rate * qty) vs net invoice line total!
            BigDecimal gross = unitRate.multiply(BigDecimal.valueOf(qty));
            BigDecimal implied = gross.subtract(lineTotal).multiply(HUNDRED).divide(gross, 2, RoundingMode.HALF_UP);
            if (implied.signum() >= 0 && implied.compareTo(new BigDecimal("95")) <= 0) {
                d1 = implied;
                combinedExplicit = implied;
            }
            netUnitCost = lineTotal.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP);
        } else if (defaultDiscountPct != null && defaultDiscountPct.signum() > 0) {
            d1 = defaultDiscountPct;
            combinedExplicit = defaultDiscountPct;
            netUnitCost = applyDiscount(unitRate, defaultDiscountPct);
        } else {
            netUnitCost = lineTotal != null
                    ? lineTotal.divide(BigDecimal.valueOf(qty), 2, RoundingMode.HALF_UP)
                    : unitRate;
        }

        BigDecimal gstRate = deriveGstRate(hsnCode);
        return new ParsedInvoiceLine(
                sku,
                hsnCode,
                limit(name, 255),
                qty,
                unitRate.setScale(2, RoundingMode.HALF_UP),
                d1,
                d2,
                netUnitCost.setScale(2, RoundingMode.HALF_UP),
                gstRate,
                lineTotal != null ? lineTotal.setScale(2, RoundingMode.HALF_UP) : netUnitCost.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP)
        );
    }

    private static String extractSkuCandidate(String segment, String hsnCode) {
        Matcher m = SKU_CANDIDATE_PATTERN.matcher(segment.toUpperCase(Locale.ROOT));
        while (m.find()) {
            String tok = m.group(1);
            if (tok.equals(hsnCode)) continue;
            if ("HSN".equals(tok) || "MRP".equals(tok) || "GST".equals(tok) || "PCS".equals(tok) || "NOS".equals(tok)) continue;
            boolean hasDigit = tok.chars().anyMatch(Character::isDigit);
            if (!hasDigit) continue;
            // Avoid 4-digit plain HSNs treated as SKUs unless alphanumeric
            if (tok.matches("^\\d{4,6}$")) continue;
            return limit(tok, 50);
        }
        return null;
    }

    private static String cleanName(String leftSegment, String sku, String hsnCode) {
        String cleaned = leftSegment;
        if (StringUtils.hasText(sku)) {
            cleaned = cleaned.replaceFirst("(?i)\\b" + Pattern.quote(sku) + "\\b", " ");
        }
        if (StringUtils.hasText(hsnCode)) {
            cleaned = cleaned.replaceFirst("(?i)(?:HSN\\s*[:\\-]?\\s*)?\\b" + Pattern.quote(hsnCode) + "\\b", " ");
        }
        cleaned = cleaned.replaceAll("(?i)\\b(?:HSN|SAC|QTY|MRP|RATE|DISC|AMOUNT)\\b[:\\-]?", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned;
    }

    static BigDecimal combineDiscounts(BigDecimal primary, BigDecimal secondary) {
        if (primary == null && secondary == null) return null;
        BigDecimal d1 = clampPct(primary != null ? primary : BigDecimal.ZERO);
        if (secondary == null || secondary.signum() == 0) {
            return d1.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal d2 = clampPct(secondary);
        BigDecimal mult1 = BigDecimal.ONE.subtract(d1.divide(HUNDRED, 6, RoundingMode.HALF_UP));
        BigDecimal mult2 = BigDecimal.ONE.subtract(d2.divide(HUNDRED, 6, RoundingMode.HALF_UP));
        BigDecimal combined = BigDecimal.ONE.subtract(mult1.multiply(mult2)).multiply(HUNDRED);
        return clampPct(combined).setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal applyDiscount(BigDecimal unitRate, BigDecimal discountPct) {
        if (unitRate == null) return ZERO;
        if (discountPct == null || discountPct.signum() <= 0) {
            return unitRate.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal factor = BigDecimal.ONE.subtract(clampPct(discountPct).divide(HUNDRED, 6, RoundingMode.HALF_UP));
        return unitRate.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal clampPct(BigDecimal value) {
        if (value == null || value.signum() < 0) return BigDecimal.ZERO;
        if (value.compareTo(HUNDRED) > 0) return HUNDRED;
        return value;
    }

    private BigDecimal resolveLineDiscount(DistributorInvoiceConfirmRequest.ConfirmLine line, BigDecimal fallbackInvoiceDiscount) {
        if (line.getStoreDiscountPercentage() != null || line.getSecondaryDiscountPercentage() != null) {
            return combineDiscounts(line.getStoreDiscountPercentage(), line.getSecondaryDiscountPercentage());
        }
        return fallbackInvoiceDiscount != null ? clampPct(fallbackInvoiceDiscount).setScale(2, RoundingMode.HALF_UP) : null;
    }

    private BigDecimal resolveNetUnitCost(DistributorInvoiceConfirmRequest.ConfirmLine line, BigDecimal unitRate, BigDecimal effectiveDiscount) {
        if (line.getNetUnitCost() != null && line.getNetUnitCost().signum() > 0) {
            return line.getNetUnitCost().setScale(2, RoundingMode.HALF_UP);
        }
        if (line.getLineTotal() != null && line.getLineTotal().signum() > 0 && line.getQuantity() > 0) {
            return line.getLineTotal().divide(BigDecimal.valueOf(line.getQuantity()), 2, RoundingMode.HALF_UP);
        }
        return applyDiscount(unitRate, effectiveDiscount);
    }

    private BigDecimal resolveLineTotal(DistributorInvoiceConfirmRequest.ConfirmLine line, BigDecimal netUnitCost) {
        if (line.getLineTotal() != null && line.getLineTotal().signum() > 0) {
            return line.getLineTotal().setScale(2, RoundingMode.HALF_UP);
        }
        return netUnitCost.multiply(BigDecimal.valueOf(line.getQuantity())).setScale(2, RoundingMode.HALF_UP);
    }

    private Category resolveFallbackCategory(Long storeId, Long brandId) {
        List<Category> brandCats = categoryRepository.findAllCategoriesByBrandIdAndStoreId(brandId, storeId);
        if (!brandCats.isEmpty()) {
            return brandCats.get(0);
        }
        List<Category> storeCats = categoryRepository.findByStoreIdAndIsActiveTrue(storeId);
        if (!storeCats.isEmpty()) {
            return storeCats.get(0);
        }
        return categoryRepository.findByNameAndStoreId("General Sanitaryware", storeId)
                .orElseGet(() -> {
                    Category c = new Category();
                    c.setStoreId(storeId);
                    c.setName("General Sanitaryware");
                    c.setDescription("Auto-created default category for distributor invoices");
                    c.setIsActive(true);
                    return categoryRepository.save(c);
                });
    }

    private String normalizeOrGenerateSku(String rawSku, Long brandId, Long storeId) {
        String base = StringUtils.hasText(rawSku)
                ? rawSku.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9\\-/]", "")
                : "INV-" + brandId + "-" + (System.currentTimeMillis() % 100000);
        base = limit(base, 50);
        if (productRepository.findBySkuAndStoreId(base, storeId).isEmpty()) {
            return base;
        }
        for (int attempt = 1; attempt <= 20; attempt++) {
            String cand = limit(base + "-" + attempt, 50);
            if (productRepository.findBySkuAndStoreId(cand, storeId).isEmpty()) {
                return cand;
            }
        }
        return limit("INV-" + System.currentTimeMillis(), 50);
    }

    private Long resolveCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || userRepository == null) return null;
        return userRepository.findByUsernameIgnoreCase(auth.getName())
                .map(User::getId)
                .orElse(null);
    }

    private static DistributorInvoiceDTO toSummaryDTO(DistributorInvoice inv) {
        return DistributorInvoiceDTO.builder()
                .id(inv.getId())
                .brandId(inv.getBrand() != null ? inv.getBrand().getId() : null)
                .brandName(inv.getBrand() != null ? inv.getBrand().getName() : null)
                .distributorId(inv.getDistributor() != null ? inv.getDistributor().getId() : null)
                .distributorName(inv.getDistributor() != null ? inv.getDistributor().getName() : null)
                .supplierName(inv.getSupplierName())
                .invoiceNumber(inv.getInvoiceNumber())
                .invoiceDate(inv.getInvoiceDate())
                .fileName(inv.getFileName())
                .totalItems(inv.getTotalItems())
                .totalQuantity(inv.getTotalQuantity())
                .grossAmount(inv.getGrossAmount())
                .storeDiscountPercentage(inv.getStoreDiscountPercentage())
                .storeDiscountAmount(inv.getStoreDiscountAmount())
                .netAmount(inv.getNetAmount())
                .notes(inv.getNotes())
                .createdAt(inv.getCreatedAt())
                .build();
    }

    private static DistributorInvoiceDTO toDTO(DistributorInvoice inv) {
        DistributorInvoiceDTO dto = toSummaryDTO(inv);
        List<DistributorInvoiceItemDTO> itemDtos = inv.getItems() == null ? List.of() : inv.getItems().stream()
                .map(item -> DistributorInvoiceItemDTO.builder()
                        .id(item.getId())
                        .productId(item.getProduct() != null ? item.getProduct().getId() : null)
                        .matchedSku(item.getProduct() != null ? item.getProduct().getSku() : null)
                        .matchedProductName(item.getProduct() != null ? item.getProduct().getName() : null)
                        .matched(item.getMatched())
                        .sku(item.getSku())
                        .hsnCode(item.getHsnCode())
                        .productName(item.getProductName())
                        .quantity(item.getQuantity())
                        .unitRate(item.getUnitRate())
                        .storeDiscountPercentage(item.getStoreDiscountPercentage())
                        .secondaryDiscountPercentage(item.getSecondaryDiscountPercentage())
                        .netUnitCost(item.getNetUnitCost())
                        .gstRate(item.getGstRate())
                        .lineTotal(item.getLineTotal())
                        .build())
                .toList();
        dto.setItems(itemDtos);
        return dto;
    }

    private static void validatePdfFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please upload a non-empty distributor invoice PDF.");
        }
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
        if (!name.endsWith(".pdf") && !contentType.contains("pdf")) {
            throw new IllegalArgumentException("Distributor invoice file must be a PDF document.");
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static LocalDate parseFlexibleDate(String raw) {
        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("d/M/yyyy"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy"),
                DateTimeFormatter.ofPattern("d-M-yyyy"),
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH),
                DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        );
        for (DateTimeFormatter fmt : formatters) {
            try {
                return LocalDate.parse(raw, fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        return null;
    }

    private static BigDecimal parseDecimalSafe(String raw) {
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private static Integer parseIntSafe(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean isValidHsn(String hsn) {
        return StringUtils.hasText(hsn) && hsn.trim().matches("^[0-9]{4,8}$");
    }

    private static BigDecimal deriveGstRate(String hsnCode) {
        if (!StringUtils.hasText(hsnCode)) return new BigDecimal("18.00");
        if (hsnCode.startsWith("6910") || hsnCode.startsWith("3917") || hsnCode.startsWith("3922") || hsnCode.startsWith("7324") || hsnCode.startsWith("8481")) {
            return new BigDecimal("18.00");
        }
        return new BigDecimal("18.00");
    }

    private static String limit(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }

    // Inner records & matcher
    record InvoiceMetadata(String supplierName, String gstin, String invoiceNumber, LocalDate invoiceDate, BigDecimal headerDiscountPct) { }

    record ParsedInvoiceLine(
            String sku,
            String hsnCode,
            String productName,
            Integer quantity,
            BigDecimal unitRate,
            BigDecimal storeDiscountPercentage,
            BigDecimal secondaryDiscountPercentage,
            BigDecimal netUnitCost,
            BigDecimal gstRate,
            BigDecimal lineTotal
    ) { }

    static final class ProductMatcher {
        private final Map<String, Product> byExactSku = new HashMap<>();
        private final Map<String, Product> byNormalizedSku = new HashMap<>();
        private final Map<String, Product> byItemCode = new HashMap<>();
        private final Map<String, List<Product>> byHsn = new HashMap<>();
        private final List<Product> allProducts;

        ProductMatcher(List<Product> products) {
            this.allProducts = products != null ? products : List.of();
            for (Product p : this.allProducts) {
                if (StringUtils.hasText(p.getSku())) {
                    String upper = p.getSku().trim().toUpperCase(Locale.ROOT);
                    byExactSku.putIfAbsent(upper, p);
                    byNormalizedSku.putIfAbsent(alnum(upper), p);
                }
                if (StringUtils.hasText(p.getItemCode())) {
                    byItemCode.putIfAbsent(p.getItemCode().trim().toUpperCase(Locale.ROOT), p);
                }
                if (StringUtils.hasText(p.getMaterialCode())) {
                    byItemCode.putIfAbsent(p.getMaterialCode().trim().toUpperCase(Locale.ROOT), p);
                }
                if (StringUtils.hasText(p.getHsnCode()) && !"--".equals(p.getHsnCode())) {
                    byHsn.computeIfAbsent(p.getHsnCode().trim(), k -> new ArrayList<>()).add(p);
                }
            }
        }

        MatchResult match(ParsedInvoiceLine line) {
            if (StringUtils.hasText(line.sku())) {
                String upper = line.sku().trim().toUpperCase(Locale.ROOT);
                Product p = byExactSku.get(upper);
                if (p != null) return new MatchResult(p, "EXACT_SKU");
                p = byItemCode.get(upper);
                if (p != null) return new MatchResult(p, "ITEM_CODE");
                p = byNormalizedSku.get(alnum(upper));
                if (p != null) return new MatchResult(p, "NORMALIZED_SKU");
            }

            if (StringUtils.hasText(line.hsnCode())) {
                List<Product> hsnMatches = byHsn.get(line.hsnCode().trim());
                if (hsnMatches != null && !hsnMatches.isEmpty()) {
                    if (hsnMatches.size() == 1) {
                        return new MatchResult(hsnMatches.get(0), "HSN_UNIQUE");
                    }
                    Product best = bestNameMatch(line.productName(), hsnMatches, 0.35);
                    if (best != null) {
                        return new MatchResult(best, "HSN_AND_NAME");
                    }
                }
            }

            Product byName = bestNameMatch(line.productName(), allProducts, 0.55);
            if (byName != null) {
                return new MatchResult(byName, "NAME_SIMILARITY");
            }

            return new MatchResult(null, "UNMATCHED");
        }

        private static Product bestNameMatch(String queryName, List<Product> candidates, double minScore) {
            Set<String> queryTokens = tokens(queryName);
            if (queryTokens.isEmpty()) return null;
            Product best = null;
            double bestScore = 0.0;
            for (Product p : candidates) {
                Set<String> prodTokens = tokens(p.getName() + " " + (p.getSize() != null ? p.getSize() : ""));
                if (prodTokens.isEmpty()) continue;
                int overlap = 0;
                for (String t : queryTokens) {
                    if (prodTokens.contains(t)) overlap++;
                }
                double score = (double) overlap / Math.max(queryTokens.size(), 1);
                if (score >= minScore && score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
            return best;
        }

        private static Set<String> tokens(String s) {
            if (!StringUtils.hasText(s)) return Set.of();
            Set<String> set = new HashSet<>();
            for (String t : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (t.length() >= 2) set.add(t);
            }
            return set;
        }

        private static String alnum(String s) {
            return s.replaceAll("[^A-Z0-9]", "");
        }

        record MatchResult(Product product, String method) { }
    }
}
