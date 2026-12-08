package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.BulkUploadResponse;
import com.sanitaryware.crm.dto.CatalogImportPreviewItem;
import com.sanitaryware.crm.dto.CatalogImportPreviewResponse;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.CatalogVersion;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.ProductImage;
import com.sanitaryware.crm.entity.ProductPriceHistory;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.CatalogVersionRepository;
import com.sanitaryware.crm.repository.ProductImageRepository;
import com.sanitaryware.crm.repository.ProductPriceHistoryRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.PDFTextStripperByArea;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.extern.slf4j.Slf4j;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class CatalogPdfImportService {

    static {
        try {
            java.util.logging.Logger.getLogger("org.apache.pdfbox").setLevel(java.util.logging.Level.OFF);
            java.util.logging.Logger.getLogger("org.apache.fontbox").setLevel(java.util.logging.Level.OFF);
            if (org.slf4j.LoggerFactory.getLogger("org.apache.pdfbox") instanceof ch.qos.logback.classic.Logger rootPdf) {
                rootPdf.setLevel(ch.qos.logback.classic.Level.OFF);
            }
            if (org.slf4j.LoggerFactory.getLogger("org.apache.fontbox") instanceof ch.qos.logback.classic.Logger rootFont) {
                rootFont.setLevel(ch.qos.logback.classic.Level.OFF);
            }
        } catch (Throwable ignored) {}
    }

    private static final Pattern ROW_PATTERN = Pattern.compile("^(.*?)\\s+(\\d{7,10})\\s+([\\d,]+\\.\\d{2})$");
    private static final Pattern LEGACY_SKU_CANDIDATE = Pattern.compile("(?<!\\d)\\d{7,10}(?!\\d)");
    private static final Pattern HSN_PATTERN = Pattern.compile("(?i)HSN\\s*CODE\\s*[:\\s]+([0-9]{4,10})");

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductImageRepository productImageRepository;
    private final FileUploadService fileUploadService;
    private final CatalogVersionRepository catalogVersionRepository;
    private final ProductPriceHistoryRepository productPriceHistoryRepository;

    public CatalogPdfImportService(ProductRepository productRepository, CategoryRepository categoryRepository) {
        this(productRepository, categoryRepository, null, null, null, null);
    }

    @Autowired
    public CatalogPdfImportService(ProductRepository productRepository,
                                   CategoryRepository categoryRepository,
                                   @Autowired(required = false) ProductImageRepository productImageRepository,
                                   @Autowired(required = false) FileUploadService fileUploadService,
                                   @Autowired(required = false) CatalogVersionRepository catalogVersionRepository,
                                   @Autowired(required = false) ProductPriceHistoryRepository productPriceHistoryRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.productImageRepository = productImageRepository;
        this.fileUploadService = fileUploadService;
        this.catalogVersionRepository = catalogVersionRepository;
        this.productPriceHistoryRepository = productPriceHistoryRepository;
    }

    @FunctionalInterface
    public interface CatalogProgressListener {
        void onProgress(int currentPage, int totalPages, String stageMessage, int productsFound, int imagesCropped);
    }

    @Transactional(readOnly = true)
    public CatalogImportPreviewResponse previewCatalog(Brand brand, MultipartFile file) {
        return previewCatalog(brand, file, null);
    }

    @Transactional(readOnly = true)
    public CatalogImportPreviewResponse previewCatalog(Brand brand, MultipartFile file, CatalogProgressListener listener) {
        validateBrand(brand);
        validatePdf(file);
        try (TemporaryCatalogPdf temporaryPdf = TemporaryCatalogPdf.copyOf(file);
             PDDocument document = Loader.loadPDF(temporaryPdf.path().toFile())) {
            if (listener != null) {
                listener.onProgress(0, document.getNumberOfPages(), "Initializing catalog parser...", 0, 0);
            }
            CatalogParseResult catalog = parseCatalogRows(document, listener);
            List<String> warnings = new ArrayList<>(catalog.warnings());
            Map<String, Product> existingProducts = findProductsBySku(resolveBrandStoreId(brand), catalog.rows());
            List<CatalogImportPreviewItem> items = new ArrayList<>();
            int creates = 0;
            int updates = 0;
            int conflicts = 0;
            int priceIncreases = 0;
            int priceDecreases = 0;
            int priceUnchanged = 0;

            int thumbnailBudget = 15;
            int thumbnailsGenerated = 0;
            for (CatalogRow row : catalog.rows()) {
                Product existing = existingProducts.get(row.sku().toUpperCase(Locale.ROOT));
                String action;
                BigDecimal priceDifference = null;
                Double priceDiffPercentage = null;
                String priceChangeType = "NEW";

                if (existing == null) {
                    action = "CREATE";
                    creates++;
                } else if (existing.getBrand() == null
                        || !brand.getId().equals(existing.getBrand().getId())) {
                    action = "CONFLICT";
                    conflicts++;
                    warnings.add("SKU " + row.sku() + " on page " + row.sourcePage()
                            + " already belongs to a different brand and cannot be updated.");
                } else {
                    action = "UPDATE";
                    updates++;
                    if (existing.getMrp() != null && row.mrp() != null) {
                        priceDifference = row.mrp().subtract(existing.getMrp());
                        if (existing.getMrp().compareTo(BigDecimal.ZERO) > 0) {
                            priceDiffPercentage = Math.round(((priceDifference.doubleValue() / existing.getMrp().doubleValue()) * 100.0) * 10.0) / 10.0;
                        }
                        if (priceDifference.compareTo(BigDecimal.ZERO) > 0) {
                            priceChangeType = "INCREASE";
                            priceIncreases++;
                        } else if (priceDifference.compareTo(BigDecimal.ZERO) < 0) {
                            priceChangeType = "DECREASE";
                            priceDecreases++;
                        } else {
                            priceChangeType = "UNCHANGED";
                            priceUnchanged++;
                        }
                    } else {
                        priceChangeType = "UNCHANGED";
                        priceUnchanged++;
                    }
                }

                boolean hasImage = row.hasImage();
                String imagePreviewUrl = null;
                if (hasImage && thumbnailsGenerated < thumbnailBudget) {
                    byte[] thumb = row.effectiveThumbnailBytes();
                    if (thumb != null && thumb.length > 0) {
                        imagePreviewUrl = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(thumb);
                        thumbnailsGenerated++;
                    }
                }

                items.add(new CatalogImportPreviewItem(
                        row.sku(), row.name(), row.mrp(), row.mrp(),
                        row.size() != null ? row.size() : "--",
                        row.systemName() != null ? row.systemName() : "General Catalogue",
                        row.description() != null ? row.description() : "--",
                        action, row.sourcePage(),
                        existing == null ? null : existing.getName(),
                        existing == null ? null : existing.getMrp(),
                        existing == null || existing.getBrand() == null
                                ? null : existing.getBrand().getName(),
                        row.hsnCode(), row.material(), row.materialCode(), row.itemCode(),
                        existing == null || existing.getIsAvailable() == null
                                ? true : existing.getIsAvailable(),
                        hasImage, imagePreviewUrl,
                        priceDifference, priceDiffPercentage, priceChangeType));
            }

            int rejected = catalog.skippedRows() + conflicts;
            if (items.isEmpty() && warnings.isEmpty()) {
                warnings.add("No supported product rows were found in the catalogue PDF.");
            }
            if (listener != null) {
                listener.onProgress(document.getNumberOfPages(), document.getNumberOfPages(), "Preview analysis complete!", items.size(), thumbnailsGenerated);
            }
            return new CatalogImportPreviewResponse(
                    brand.getId(), brand.getName(), file.getOriginalFilename(), file.getSize(),
                    reviewToken(temporaryPdf.path(), brand.getId()), document.getNumberOfPages(),
                    items.size() + catalog.skippedRows(), creates, updates, conflicts, rejected,
                    (creates + updates) > 0, List.copyOf(items), List.copyOf(warnings),
                    priceIncreases, priceDecreases, priceUnchanged);
        } catch (IOException exception) {
            throw new IllegalArgumentException("The catalogue PDF could not be read", exception);
        }
    }

    @Transactional
    public BulkUploadResponse importCatalog(Brand brand, MultipartFile file, String reviewedSha256) {
        return importCatalog(brand, file, reviewedSha256, null, Set.of(), null);
    }

    @Transactional
    public BulkUploadResponse importCatalog(Brand brand, MultipartFile file, String reviewedSha256,
                                            List<String> selectedSkus, Set<String> unavailableSkus) {
        return importCatalog(brand, file, reviewedSha256, selectedSkus, unavailableSkus, null);
    }

    @Transactional
    public BulkUploadResponse importCatalog(Brand brand, MultipartFile file, String reviewedSha256,
                                            List<String> selectedSkus, Set<String> unavailableSkus,
                                            CatalogProgressListener listener) {
        validateBrand(brand);
        validatePdf(file);
        if (reviewedSha256 == null || reviewedSha256.isBlank()) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                    "Preview the catalogue and confirm its review before importing.");
        }
        ImportCounters counters = new ImportCounters();
        try (TemporaryCatalogPdf temporaryPdf = TemporaryCatalogPdf.copyOf(file);
             PDDocument document = Loader.loadPDF(temporaryPdf.path().toFile())) {
            String currentSha256 = reviewToken(temporaryPdf.path(), brand.getId());
            if (!MessageDigest.isEqual(currentSha256.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                    reviewedSha256.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "The selected PDF changed after preview. Run the preview again before importing.");
            }

            if (listener != null) {
                listener.onProgress(0, document.getNumberOfPages(), "Analyzing catalog for import...", 0, 0);
            }
            CatalogParseResult catalog = parseCatalogRows(document, listener);
            if (selectedSkus == null && !catalog.warnings().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        buildValidationMessage(catalog));
            }
            if (catalog.rows().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        buildValidationMessage(catalog));
            }
            List<CatalogRow> rowsToImport = selectRows(catalog.rows(), selectedSkus).stream()
                    .filter(row -> row.mrp() != null && row.mrp().signum() > 0)
                    .toList();
            if (rowsToImport.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "No valid products with positive MRP were found in the catalogue PDF.");
            }
            if (selectedSkus == null) {
                Map<String, Product> existingBySku = findProductsBySku(resolveBrandStoreId(brand), rowsToImport);
                rowsToImport = rowsToImport.stream()
                        .filter(r -> {
                            Product ex = existingBySku.get(r.sku().toUpperCase(Locale.ROOT));
                            return ex == null || ex.getBrand() == null || brand.getId().equals(ex.getBrand().getId());
                        })
                        .toList();
            }
            Set<String> normalizedUnavailable = normalizeSkuSet(unavailableSkus);
            Set<String> selectedSkuSet = rowsToImport.stream()
                    .map(row -> row.sku().toUpperCase(Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
            if (!selectedSkuSet.containsAll(normalizedUnavailable)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unavailable selections must be among the selected preview products.");
            }
            validateBrandOwnership(brand, rowsToImport);
            Long storeId = resolveBrandStoreId(brand);

            CatalogVersion catalogVersion = null;
            if (catalogVersionRepository != null) {
                catalogVersion = CatalogVersion.builder()
                        .storeId(storeId)
                        .brand(brand)
                        .fileName(file.getOriginalFilename() != null ? file.getOriginalFilename() : "catalog.pdf")
                        .versionTag(brand.getName() + " - " + (file.getOriginalFilename() != null ? file.getOriginalFilename().replace(".pdf", "") : "Catalog"))
                        .sha256(currentSha256)
                        .totalProducts(0)
                        .createdCount(0)
                        .updatedCount(0)
                        .status("ACTIVE")
                        .build();
                catalogVersion = catalogVersionRepository.save(catalogVersion);
            }

            if (listener != null) {
                listener.onProgress(0, rowsToImport.size(), "Saving products to database...", 0, 0);
            }

            importCatalogRows(brand, document, rowsToImport, counters, listener, catalogVersion);
            if (!normalizedUnavailable.isEmpty()) {
                for (Product product : productRepository.findByStoreIdAndSkuIn(storeId, normalizedUnavailable)) {
                    if (brand.getId().equals(product.getBrand().getId())) {
                        product.setIsAvailable(false);
                        productRepository.save(product);
                    }
                }
            }

            if (catalogVersion != null && catalogVersionRepository != null) {
                catalogVersion.setTotalProducts(counters.created + counters.updated);
                catalogVersion.setCreatedCount(counters.created);
                catalogVersion.setUpdatedCount(counters.updated);
                catalogVersionRepository.save(catalogVersion);
            }

            if (listener != null) {
                listener.onProgress(rowsToImport.size(), rowsToImport.size(), "Import complete!", counters.created + counters.updated, counters.imagesLinked);
            }
            return buildResponse(counters, List.of());
        } catch (IOException exception) {
            throw new IllegalArgumentException("The catalogue PDF could not be read", exception);
        }
    }

    private List<CatalogRow> selectRows(List<CatalogRow> rows, List<String> selectedSkus) {
        if (selectedSkus == null) {
            return rows;
        }
        Set<String> selected = normalizeSkuSet(selectedSkus);
        if (selected.isEmpty() || selected.size() != selectedSkus.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select at least one unique product from the reviewed preview.");
        }
        Map<String, CatalogRow> rowsBySku = new HashMap<>();
        for (CatalogRow row : rows) {
            rowsBySku.put(row.sku().toUpperCase(Locale.ROOT), row);
        }
        if (!rowsBySku.keySet().containsAll(selected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The selected SKUs no longer match the reviewed catalog. Run preview again.");
        }
        return rows.stream().filter(row -> selected.contains(row.sku().toUpperCase(Locale.ROOT))).toList();
    }

    private Set<String> normalizeSkuSet(java.util.Collection<String> skus) {
        if (skus == null || skus.isEmpty()) {
            return Set.of();
        }
        return skus.stream().filter(sku -> sku != null && !sku.isBlank())
                .map(sku -> sku.trim().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }

    private String buildValidationMessage(CatalogParseResult catalog) {
        if (catalog.rows().isEmpty() && catalog.warnings().isEmpty()) {
            return "No supported product rows were found in the catalogue PDF.";
        }
        List<String> details = catalog.warnings().stream().limit(10).toList();
        String detail = details.isEmpty() ? "" : " " + String.join(" ", details);
        if (catalog.warnings().size() > details.size()) {
            detail += " Additional diagnostics were omitted from this error response.";
        }
        return "Catalogue import stopped before saving products because some candidate rows were ambiguous."
                + detail;
    }

    private Long resolveBrandStoreId(Brand brand) {
        if (brand != null && brand.getStoreId() != null) {
            return brand.getStoreId();
        }
        return com.sanitaryware.crm.security.TenantContext.requireStoreId();
    }

    private void validateBrandOwnership(Brand brand, List<CatalogRow> rows) {
        Long storeId = resolveBrandStoreId(brand);
        for (Product existing : findProductsBySku(storeId, rows).values()) {
            if (existing.getBrand() != null && !brand.getId().equals(existing.getBrand().getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "SKU " + existing.getSku()
                                + " already belongs to brand \"" + existing.getBrand().getName()
                                + "\"; please deselect conflicting products before importing.");
            }
        }
    }

    private Map<String, Product> findProductsBySku(Long storeId, List<CatalogRow> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<String, Product> productsBySku = new HashMap<>();
        for (int start = 0; start < rows.size(); start += 500) {
            List<String> skus = rows.subList(start, Math.min(start + 500, rows.size()))
                    .stream().map(CatalogRow::sku).toList();
            for (Product product : productRepository.findByStoreIdAndSkuIn(storeId, skus)) {
                productsBySku.put(product.getSku().toUpperCase(Locale.ROOT), product);
            }
        }
        return productsBySku;
    }

    private String reviewToken(Path path, Long brandId) {
        try (var input = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(("brand:" + brandId + "\n")
                    .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not verify the uploaded catalogue file", exception);
        }
    }

    private void validateBrand(Brand brand) {
        if (brand == null || brand.getId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a valid product brand.");
        }
    }

    CatalogParseResult parseCatalogRows(PDDocument document) throws IOException {
        return parseCatalogRows(document, null);
    }

    private CatalogParseResult parseCatalogRows(PDDocument document, CatalogProgressListener listener) throws IOException {
        CatalogParseResult generic = parseGenericCatalogRows(document, listener);
        // If generic matching returned no usable rows or only sparse false-positives, check tabular 7-10 digit legacy layout (e.g., FlowGuard/CPVC)
        if (generic.rows().size() < 25 && generic.warnings().isEmpty()) {
            CatalogParseResult legacy = parseLegacyCatalogRows(document);
            if (legacy.rows().size() > generic.rows().size()) {
                return legacy;
            }
        }
        if (!generic.rows().isEmpty() || generic.skippedRows() > 0) {
            return generic;
        }
        return parseLegacyCatalogRows(document);
    }

    private BulkUploadResponse buildResponse(ImportCounters counters, List<String> warnings) {
        if (counters.created + counters.updated == 0) {
            List<String> details = warnings.stream().limit(10).toList();
            String detail = details.isEmpty() ? "" : ". " + String.join(" ", details);
            if (warnings.size() > details.size()) {
                detail += " Additional unsupported rows were found on " + (warnings.size() - details.size())
                        + " more pages.";
            }
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No supported product rows were found in the catalogue PDF" + detail);
        }

        return BulkUploadResponse.builder()
                .createdCount(counters.created)
                .updatedCount(counters.updated)
                .totalProcessed(counters.created + counters.updated)
                .imagesLinkedCount(counters.imagesLinked)
                .skippedCount(counters.skipped)
                .errors(warnings)
                .build();
    }

    CatalogParseResult parseGenericCatalogRows(PDDocument document) throws IOException {
        return parseGenericCatalogRows(document, null);
    }

    CatalogParseResult parseGenericCatalogRows(PDDocument document, CatalogProgressListener listener) throws IOException {
        List<PositionedTextLine> lines = extractPositionedLines(document);

        Set<Integer> candidatePages = lines.stream()
                .map(PositionedTextLine::pageNumber)
                .collect(java.util.stream.Collectors.toSet());

        List<ImageCandidate> images = extractImages(document, candidatePages);
        CatalogParseResult initialResult = CatalogLineParser.parsePositionedCandidates(lines, images, true, document, listener);
        List<CatalogRow> updatedRows = new ArrayList<>(initialResult.rows().size());
        Map<Integer, String> systemNameByPage = new HashMap<>();
        for (CatalogRow row : initialResult.rows()) {
            if (row.systemName() == null || row.systemName().equals("General Catalogue")) {
                String sys = systemNameByPage.computeIfAbsent(row.sourcePage(), pageNo -> {
                    try {
                        if (document != null && pageNo <= document.getNumberOfPages()) {
                            return detectSystemName(document.getPage(pageNo - 1));
                        }
                    } catch (Exception ignored) {}
                    return "General Catalogue";
                });
                updatedRows.add(new CatalogRow(row.sku(), row.name(), row.mrp(), row.sourcePage(), sys, row.size(), row.description(), row.hsnCode(), row.material(), row.materialCode(), row.itemCode(), row.color(), row.imageBytes(), row.imageCandidate()));
            } else {
                updatedRows.add(row);
            }
        }
        return new CatalogParseResult(updatedRows, initialResult.warnings(), initialResult.skippedRows());
    }

    private List<PositionedTextLine> extractPositionedLines(PDDocument document) throws IOException {
        List<PositionedTextLine> lines = new ArrayList<>();
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> positions) {
                List<TextPosition> run = new ArrayList<>();
                double runEnd = Double.NaN;
                double baseline = Double.NaN;
                for (TextPosition position : positions) {
                    double x = position.getXDirAdj();
                    double y = position.getYDirAdj();
                    boolean newRun = !run.isEmpty()
                            && (Math.abs(y - baseline) > 2.5 || x - runEnd > 18);
                    if (newRun) {
                        addPositionedLine(lines, getCurrentPageNo(), run);
                        run.clear();
                    }
                    if (run.isEmpty()) {
                        baseline = y;
                    }
                    run.add(position);
                    runEnd = x + position.getWidthDirAdj();
                }
                addPositionedLine(lines, getCurrentPageNo(), run);
            }
        };
        stripper.setSortByPosition(true);
        stripper.getText(document);
        return lines;
    }

    private record LegacyFamilyPlacement(int pageNumber, boolean leftColumn, String systemName,
                                         ProductFamily family, double topY, double bottomY) { }

    private CatalogParseResult parseLegacyCatalogRows(PDDocument document) throws IOException {
        List<PositionedTextLine> positionedLines = extractPositionedLines(document);
        Map<Integer, List<PositionedTextLine>> linesByPage = new HashMap<>();
        for (PositionedTextLine line : positionedLines) {
            linesByPage.computeIfAbsent(line.pageNumber(), ignored -> new ArrayList<>()).add(line);
        }

        List<LegacyFamilyPlacement> placements = new ArrayList<>();
        List<String> unsupportedRows = new ArrayList<>();
        Set<Integer> pagesWithRows = new HashSet<>();
        Map<Integer, Float> pageMiddleByPage = new HashMap<>();

        for (int pageIndex = 0; pageIndex < document.getNumberOfPages(); pageIndex++) {
            int pageNumber = pageIndex + 1;
            PDPage page = document.getPage(pageIndex);
            String systemName = detectSystemName(page);
            org.apache.pdfbox.pdmodel.common.PDRectangle box = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
            float middle = box.getWidth() / 2f;
            pageMiddleByPage.put(pageNumber, middle);

            String left = extractColumn(page, "left", 0, middle);
            String right = extractColumn(page, "right", middle, box.getWidth() - middle);
            detectUnsupportedLegacyRows(left, pageNumber, unsupportedRows);
            detectUnsupportedLegacyRows(right, pageNumber, unsupportedRows);

            List<ProductFamily> leftFamilies = parseFamilies(left, pageNumber);
            List<ProductFamily> rightFamilies = parseFamilies(right, pageNumber);
            if (!leftFamilies.isEmpty() || !rightFamilies.isEmpty()) {
                pagesWithRows.add(pageNumber);
            }
            List<PositionedTextLine> pageLines = linesByPage.getOrDefault(pageNumber, List.of());
            collectLegacyPlacements(placements, leftFamilies, pageLines, pageNumber, systemName, true, middle);
            collectLegacyPlacements(placements, rightFamilies, pageLines, pageNumber, systemName, false, middle);
        }

        List<CatalogRow> rows = new ArrayList<>();
        if (!placements.isEmpty()) {
            List<ImageCandidate> legacyImages = extractImages(document, pagesWithRows);
            Map<Integer, List<ImageCandidate>> imagesByPage = new HashMap<>();
            for (ImageCandidate img : legacyImages) {
                imagesByPage.computeIfAbsent(img.pageNumber(), ignored -> new ArrayList<>()).add(img);
            }
            Map<LegacyFamilyPlacement, ImageCandidate> familyImages = assignImagesToLegacyFamilies(
                    placements, imagesByPage, pageMiddleByPage);

            for (LegacyFamilyPlacement placement : placements) {
                ImageCandidate picked = familyImages.get(placement);
                ProductFamily family = placement.family();
                String resolvedCategory = classifyLegacyCategory(placement.systemName(), family.name());
                String inferredMaterial = inferLegacyMaterial(placement.systemName(), family.name());
                for (CatalogVariant variant : family.variants()) {
                    if (variant.mrp() == null || variant.mrp().signum() <= 0) {
                        continue;
                    }
                    rows.add(new CatalogRow(variant.sku(), family.name(), variant.mrp(), placement.pageNumber(),
                            resolvedCategory, variant.size(), variant.description(), family.hsnCode(),
                            inferredMaterial, null, null, variant.color(), null, picked));
                }
            }
        }

        Map<String, CatalogRow> bySku = new LinkedHashMap<>();
        Set<String> conflicts = new HashSet<>();
        List<String> warnings = new ArrayList<>(unsupportedRows);
        for (CatalogRow row : rows) {
            String key = row.sku().toUpperCase(Locale.ROOT);
            CatalogRow existing = bySku.putIfAbsent(key, row);
            if (existing == null || conflicts.contains(key)) {
                continue;
            }
            if (!existing.name().equalsIgnoreCase(row.name())
                    || existing.mrp().compareTo(row.mrp()) != 0
                    || !java.util.Objects.equals(existing.size(), row.size())
                    || !java.util.Objects.equals(existing.hsnCode(), row.hsnCode())
                    || !java.util.Objects.equals(existing.material(), row.material())
                    || !java.util.Objects.equals(existing.materialCode(), row.materialCode())
                    || !java.util.Objects.equals(existing.itemCode(), row.itemCode())) {
                bySku.remove(key);
                conflicts.add(key);
                warnings.add("Conflicting catalogue SKU " + row.sku() + " on pages "
                        + existing.sourcePage() + " and " + row.sourcePage() + ": \""
                        + existing.name() + "\" at " + existing.mrp() + " vs \""
                        + row.name() + "\" at " + row.mrp() + ".");
            }
        }
        return new CatalogParseResult(new ArrayList<>(bySku.values()), warnings,
                unsupportedRows.size() + conflicts.size());
    }

    private static void collectLegacyPlacements(List<LegacyFamilyPlacement> target,
                                                List<ProductFamily> families,
                                                List<PositionedTextLine> pageLines,
                                                int pageNumber,
                                                String systemName,
                                                boolean leftColumn,
                                                float middle) {
        if (families.isEmpty()) {
            return;
        }
        List<PositionedTextLine> columnLines = pageLines.stream()
                .filter(l -> leftColumn ? l.startX() < middle : l.startX() >= middle)
                .toList();

        List<LegacyFamilyPlacement> columnPlacements = new ArrayList<>(families.size());
        for (ProductFamily family : families) {
            double minY = Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            for (CatalogVariant variant : family.variants()) {
                if (variant.sku() == null || variant.sku().isBlank()) continue;
                Pattern skuPat = Pattern.compile("(?:^|\\D)" + Pattern.quote(variant.sku()) + "(?:$|\\D)");
                for (PositionedTextLine line : columnLines) {
                    if (skuPat.matcher(line.text()).find()) {
                        minY = Math.min(minY, line.y());
                        maxY = Math.max(maxY, line.y());
                    }
                }
            }
            if (minY == Double.MAX_VALUE) {
                minY = 120.0;
                maxY = 200.0;
            }
            double topY = Math.max(70.0, minY - 30.0);
            String headingWord = family.name() != null ? family.name().split("\\s+")[0].toLowerCase(Locale.ROOT) : "";
            for (PositionedTextLine line : columnLines) {
                double dy = minY - line.y();
                if (dy > 4.0 && dy <= 52.0 && !headingWord.isEmpty()
                        && line.text().toLowerCase(Locale.ROOT).contains(headingWord)) {
                    topY = Math.min(topY, line.y());
                }
            }
            double bottomY = maxY + 14.0;
            columnPlacements.add(new LegacyFamilyPlacement(pageNumber, leftColumn, systemName, family, topY, bottomY));
        }

        // Clamp overlapping vertical bands within the same column using natural family order
        for (int i = 0; i < columnPlacements.size(); i++) {
            LegacyFamilyPlacement curr = columnPlacements.get(i);
            double bandTop = curr.topY();
            double bandBottom = curr.bottomY();
            if (i > 0) {
                LegacyFamilyPlacement prev = columnPlacements.get(i - 1);
                if (bandTop < prev.bottomY()) {
                    bandTop = (prev.bottomY() + curr.topY()) / 2.0;
                }
            }
            if (i + 1 < columnPlacements.size()) {
                LegacyFamilyPlacement next = columnPlacements.get(i + 1);
                if (bandBottom > next.topY()) {
                    bandBottom = (curr.bottomY() + next.topY()) / 2.0;
                }
            }
            target.add(new LegacyFamilyPlacement(
                    curr.pageNumber(), curr.leftColumn(), curr.systemName(), curr.family(),
                    bandTop, Math.max(bandTop + 20.0, bandBottom)));
        }
    }

    private static Map<LegacyFamilyPlacement, ImageCandidate> assignImagesToLegacyFamilies(
            List<LegacyFamilyPlacement> placements,
            Map<Integer, List<ImageCandidate>> imagesByPage,
            Map<Integer, Float> pageMiddleByPage) {
        Map<LegacyFamilyPlacement, ImageCandidate> assigned = new HashMap<>();
        record LegacyMatch(LegacyFamilyPlacement placement, ImageCandidate image, double score) { }

        Map<Integer, List<LegacyFamilyPlacement>> byPage = new HashMap<>();
        for (LegacyFamilyPlacement p : placements) {
            byPage.computeIfAbsent(p.pageNumber(), ignored -> new ArrayList<>()).add(p);
        }

        for (Map.Entry<Integer, List<LegacyFamilyPlacement>> entry : byPage.entrySet()) {
            int pageNo = entry.getKey();
            List<ImageCandidate> pageImages = imagesByPage.get(pageNo);
            if (pageImages == null || pageImages.isEmpty()) continue;
            float middle = pageMiddleByPage.getOrDefault(pageNo, 297.5f);

            List<LegacyMatch> pairs = new ArrayList<>();
            for (LegacyFamilyPlacement placement : entry.getValue()) {
                double familyCenterY = (placement.topY() + placement.bottomY()) / 2.0;
                for (ImageCandidate img : pageImages) {
                    boolean imgIsLeft = img.centerX() < middle;
                    if (imgIsLeft != placement.leftColumn()) {
                        continue; // Never cross column boundaries between left and right tables
                    }
                    double imgTop = img.y();
                    double imgBottom = img.y() + img.height();
                    double vGap = 0.0;
                    if (imgBottom < placement.topY() - 10.0) {
                        vGap = (placement.topY() - 10.0) - imgBottom;
                    } else if (imgTop > placement.bottomY() + 10.0) {
                        vGap = imgTop - (placement.bottomY() + 10.0);
                    }
                    if (vGap > 140.0) {
                        continue;
                    }
                    double score = vGap + Math.abs(img.centerY() - familyCenterY) * 0.15;
                    pairs.add(new LegacyMatch(placement, img, score));
                }
            }
            pairs.sort(java.util.Comparator.comparingDouble(LegacyMatch::score));
            Set<ImageCandidate> used = new HashSet<>();
            for (LegacyMatch match : pairs) {
                if (assigned.containsKey(match.placement()) || used.contains(match.image())) {
                    continue;
                }
                assigned.put(match.placement(), match.image());
                used.add(match.image());
            }
        }
        return assigned;
    }

    record ImageCandidate(int pageNumber, float x, float y, float width, float height, PDImage pdImage, byte[] preloadedBytes,
                           Supplier<BufferedImage> canvasSupplier, Rectangle cropBox, Rectangle secondaryCropBox,
                           Map<Integer, BufferedImage> canvasCache, List<Rectangle> maskedTextBoxesPx,
                           java.util.concurrent.atomic.AtomicReference<byte[]> thumbCache,
                           java.util.concurrent.atomic.AtomicReference<byte[]> imgCache) {
        ImageCandidate(int pageNumber, float x, float y, float width, float height, PDImage pdImage, byte[] preloadedBytes) {
            this(pageNumber, x, y, width, height, pdImage, preloadedBytes, null, null, null, null, List.of(),
                    new java.util.concurrent.atomic.AtomicReference<>(),
                    new java.util.concurrent.atomic.AtomicReference<>());
        }

        ImageCandidate(int pageNumber, float x, float y, float width, float height,
                       Supplier<BufferedImage> canvasSupplier, Rectangle cropBox,
                       Map<Integer, BufferedImage> canvasCache) {
            this(pageNumber, x, y, width, height, canvasSupplier, cropBox, null, canvasCache, List.of());
        }

        ImageCandidate(int pageNumber, float x, float y, float width, float height,
                       Supplier<BufferedImage> canvasSupplier, Rectangle cropBox, Rectangle secondaryCropBox,
                       Map<Integer, BufferedImage> canvasCache) {
            this(pageNumber, x, y, width, height, canvasSupplier, cropBox, secondaryCropBox, canvasCache, List.of());
        }

        ImageCandidate(int pageNumber, float x, float y, float width, float height,
                       Supplier<BufferedImage> canvasSupplier, Rectangle cropBox, Rectangle secondaryCropBox,
                       Map<Integer, BufferedImage> canvasCache, List<Rectangle> maskedTextBoxesPx) {
            this(pageNumber, x, y, width, height, null, null, canvasSupplier, cropBox, secondaryCropBox, canvasCache,
                    maskedTextBoxesPx != null ? maskedTextBoxesPx : List.of(),
                    new java.util.concurrent.atomic.AtomicReference<>(),
                    new java.util.concurrent.atomic.AtomicReference<>());
        }

        void evictPageCanvas(int page) {
            if (canvasCache != null) {
                canvasCache.remove(page);
            }
        }

        double centerX() { return x + width / 2.0; }
        double centerY() { return y + height / 2.0; }
        double rightX() { return x + width; }
        double bottomY() { return y + height; }

        byte[] getImageBytes() {
            return getImageBytes(500);
        }

        byte[] getImageBytes(int maxDim) {
            if (preloadedBytes != null && preloadedBytes.length > 0) {
                return preloadedBytes;
            }
            if (imgCache.get() != null) {
                return imgCache.get();
            }
            if (pdImage != null) {
                try {
                    if (pdImage.getWidth() < 16 || pdImage.getHeight() < 16
                            || pdImage.getWidth() > 2500 || pdImage.getHeight() > 2500) {
                        return null;
                    }
                    BufferedImage bImg = pdImage.getImage();
                    byte[] bytes = compressImage(bImg, maxDim, 0.80f);
                    if (bytes != null) {
                        imgCache.set(bytes);
                    }
                    return bytes;
                } catch (Throwable ignored) {}
            }
            byte[] cropped = cropSubImageAndCompress(maxDim, 0.80f);
            if (cropped != null) {
                imgCache.set(cropped);
            }
            return cropped;
        }

        byte[] getThumbnailBytes() {
            if (preloadedBytes != null && preloadedBytes.length > 0) {
                return createThumbnail(preloadedBytes, 100);
            }
            if (thumbCache.get() != null) {
                return thumbCache.get();
            }
            if (pdImage != null) {
                try {
                    if (pdImage.getWidth() < 16 || pdImage.getHeight() < 16
                            || pdImage.getWidth() > 1500 || pdImage.getHeight() > 1500) {
                        return null;
                    }
                    BufferedImage bImg = pdImage.getImage();
                    byte[] bytes = compressImage(bImg, 100, 0.65f);
                    if (bytes != null) {
                        thumbCache.set(bytes);
                    }
                    return bytes;
                } catch (Throwable ignored) {}
            }
            byte[] cropped = cropSubImageAndCompress(100, 0.65f);
            if (cropped != null) {
                thumbCache.set(cropped);
            }
            return cropped;
        }

        private byte[] cropSubImageAndCompress(int maxDim, float quality) {
            if (canvasSupplier == null || cropBox == null) {
                return null;
            }
            try {
                BufferedImage canvas = canvasSupplier.get();
                if (canvas == null) return null;
                BufferedImage cropped = refineAndValidatePhotoCrop(canvas, cropBox, maskedTextBoxesPx);
                if (cropped == null && secondaryCropBox != null) {
                    cropped = refineAndValidatePhotoCrop(canvas, secondaryCropBox, maskedTextBoxesPx);
                }
                if (cropped != null) {
                    return compressImage(cropped, maxDim, quality);
                }
            } catch (Throwable ignored) {}
            return null;
        }
    }

    static BufferedImage refineAndValidatePhotoCrop(BufferedImage canvas, Rectangle rawBox) {
        return refineAndValidatePhotoCrop(canvas, rawBox, List.of());
    }

    static BufferedImage refineAndValidatePhotoCrop(BufferedImage canvas, Rectangle rawBox, List<Rectangle> maskedTextBoxesPx) {
        if (canvas == null || rawBox == null) return null;
        int cx = Math.max(0, rawBox.x);
        int cy = Math.max(0, rawBox.y);
        int cw = Math.min(rawBox.width, canvas.getWidth() - cx);
        int ch = Math.min(rawBox.height, canvas.getHeight() - cy);
        if (cw < 24 || ch < 24) return null;

        Rectangle cropBounds = new Rectangle(cx, cy, cw, ch);
        List<Rectangle> localMasks = new ArrayList<>();
        boolean[] maskedGrid = null;
        if (maskedTextBoxesPx != null && !maskedTextBoxesPx.isEmpty()) {
            for (Rectangle tb : maskedTextBoxesPx) {
                Rectangle hit = cropBounds.intersection(tb);
                if (!hit.isEmpty()) {
                    localMasks.add(new Rectangle(hit.x - cx, hit.y - cy, hit.width, hit.height));
                }
            }
            if (!localMasks.isEmpty()) {
                maskedGrid = new boolean[cw * ch];
                for (Rectangle m : localMasks) {
                    int myStart = Math.max(0, m.y);
                    int myEnd = Math.min(ch, m.y + m.height);
                    int mxStart = Math.max(0, m.x);
                    int mxEnd = Math.min(cw, m.x + m.width);
                    for (int py = myStart; py < myEnd; py++) {
                        int rowOffset = py * cw;
                        for (int px = mxStart; px < mxEnd; px++) {
                            maskedGrid[rowOffset + px] = true;
                        }
                    }
                }
            }
        }

        int minX = cw;
        int minY = ch;
        int maxX = -1;
        int maxY = -1;
        long totalCount = (long) cw * ch;
        long darkCount = 0;
        double sumLum = 0.0;
        double sumLumSq = 0.0;
        int[] rowCounts = new int[ch];

        for (int py = 0; py < ch; py++) {
            int countInRow = 0;
            int rowOffset = py * cw;
            for (int px = 0; px < cw; px++) {
                boolean masked = maskedGrid != null && maskedGrid[rowOffset + px];
                int r = 255, g = 255, b = 255;
                if (!masked) {
                    int rgb = canvas.getRGB(cx + px, cy + py);
                    r = (rgb >> 16) & 0xFF;
                    g = (rgb >> 8) & 0xFF;
                    b = rgb & 0xFF;
                }
                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                sumLum += lum;
                sumLumSq += lum * lum;
                if (!masked && (r < 238 || g < 238 || b < 238)) {
                    darkCount++;
                    countInRow++;
                }
            }
            rowCounts[py] = countInRow;
        }

        if (darkCount < Math.max(40, totalCount * 0.015)) {
            return null; // Reject solid/empty white background crops (or text-only boxes)
        }
        double mean = sumLum / totalCount;
        double stdDev = Math.sqrt(Math.max(0.0, (sumLumSq / totalCount) - (mean * mean)));
        if (stdDev < 9.0) {
            return null; // Reject uniform flat/solid shaded rectangles
        }

        // Trim blank margins while ignoring isolated <=2px wide horizontal divider lines near top/bottom
        for (int py = 0; py < ch; py++) {
            if (rowCounts[py] == 0) continue;
            boolean isThinRule = rowCounts[py] > cw * 0.65
                    && (py == 0 || rowCounts[py - 1] < 3)
                    && (py + 1 >= ch || rowCounts[py + 1] < 3);
            if (isThinRule) continue;
            int rowOffset = py * cw;
            for (int px = 0; px < cw; px++) {
                if (maskedGrid != null && maskedGrid[rowOffset + px]) continue;
                int rgb = canvas.getRGB(cx + px, cy + py);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (r < 238 || g < 238 || b < 238) {
                    if (px < minX) minX = px;
                    if (px > maxX) maxX = px;
                    if (py < minY) minY = py;
                    if (py > maxY) maxY = py;
                }
            }
        }

        if (maxX <= minX || maxY <= minY) return null;
        int trimW = maxX - minX + 1;
        int trimH = maxY - minY + 1;
        if (trimW < 20 || trimH < 20) return null;
        if ((double) trimW / trimH > 7.5 || (double) trimH / trimW > 7.5) {
            return null; // Reject hairline borders or thin header bars
        }

        int pad = 6;
        int finalX = Math.max(0, cx + minX - pad);
        int finalY = Math.max(0, cy + minY - pad);
        int finalW = Math.min(canvas.getWidth() - finalX, trimW + pad * 2);
        int finalH = Math.min(canvas.getHeight() - finalY, trimH + pad * 2);
        if (finalW < 24 || finalH < 24) return null;

        BufferedImage sub = canvas.getSubimage(finalX, finalY, finalW, finalH);
        if (localMasks.isEmpty()) {
            return sub;
        }
        Rectangle finalRect = new Rectangle(finalX, finalY, finalW, finalH);
        BufferedImage maskedOut = new BufferedImage(finalW, finalH, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g2d = maskedOut.createGraphics();
        try {
            g2d.drawImage(sub, 0, 0, null);
            g2d.setColor(java.awt.Color.WHITE);
            for (Rectangle m : localMasks) {
                Rectangle absMask = new Rectangle(cx + m.x, cy + m.y, m.width, m.height);
                Rectangle rel = finalRect.intersection(absMask);
                if (!rel.isEmpty()) {
                    g2d.fillRect(rel.x - finalX, rel.y - finalY, rel.width, rel.height);
                }
            }
        } finally {
            g2d.dispose();
        }
        return maskedOut;
    }

    List<ImageCandidate> extractImages(PDDocument document, Set<Integer> candidatePages) {
        List<ImageCandidate> images = new ArrayList<>();
        for (int pageIndex = 0; pageIndex < document.getNumberOfPages(); pageIndex++) {
            int pageNumber = pageIndex + 1;
            if (candidatePages != null && !candidatePages.contains(pageNumber)) {
                continue;
            }
            PDPage page = document.getPage(pageIndex);
            PDResources resources = page.getResources();
            if (resources == null) continue;
            Iterable<COSName> xNames = resources.getXObjectNames();
            if (xNames == null || !xNames.iterator().hasNext()) {
                continue;
            }
            org.apache.pdfbox.pdmodel.common.PDRectangle cropBox = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
            ImageStreamExtractor extractor = new ImageStreamExtractor(page, pageNumber, cropBox);
            try {
                extractor.processPage(page);
                images.addAll(extractor.getImages());
            } catch (Throwable ignored) {
            }
        }
        return images;
    }

    private static class ImageStreamExtractor extends org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine {
        private final int pageNumber;
        private final float cropLeft;
        private final float cropBottom;
        private final float pageWidth;
        private final float pageHeight;
        private final List<ImageCandidate> pageImages = new ArrayList<>();
        private int formDepth = 0;

        ImageStreamExtractor(PDPage page, int pageNumber, org.apache.pdfbox.pdmodel.common.PDRectangle cropBox) {
            super(page);
            this.pageNumber = pageNumber;
            this.cropLeft = cropBox.getLowerLeftX();
            this.cropBottom = cropBox.getLowerLeftY();
            this.pageWidth = cropBox.getWidth();
            this.pageHeight = cropBox.getHeight();
        }

        List<ImageCandidate> getImages() {
            return pageImages;
        }

        @Override
        protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
            String name = operator.getName();
            if ("Do".equals(name)) {
                if (formDepth > 3) return;
                formDepth++;
                try {
                    super.processOperator(operator, operands);
                } finally {
                    formDepth--;
                }
            } else if ("q".equals(name) || "Q".equals(name) || "cm".equals(name)) {
                super.processOperator(operator, operands);
            }
        }

        @Override
        public void drawImage(PDImage pdImage) {
            try {
                int rawW = pdImage.getWidth();
                int rawH = pdImage.getHeight();
                if (rawW < 16 || rawH < 16 || rawW > 2500 || rawH > 2500) {
                    return; // Skip 1x1 whiteout masks, tiny icon sprites, and giant full-page scans
                }

                Matrix ctm = getGraphicsState().getCurrentTransformationMatrix();
                java.awt.geom.Point2D c00 = ctm.transformPoint(0, 0);
                java.awt.geom.Point2D c10 = ctm.transformPoint(1, 0);
                java.awt.geom.Point2D c01 = ctm.transformPoint(0, 1);
                java.awt.geom.Point2D c11 = ctm.transformPoint(1, 1);

                double minX = Math.min(Math.min(c00.getX(), c10.getX()), Math.min(c01.getX(), c11.getX()));
                double maxX = Math.max(Math.max(c00.getX(), c10.getX()), Math.max(c01.getX(), c11.getX()));
                double minY = Math.min(Math.min(c00.getY(), c10.getY()), Math.min(c01.getY(), c11.getY()));
                double maxY = Math.max(Math.max(c00.getY(), c10.getY()), Math.max(c01.getY(), c11.getY()));

                float leftX = (float) (minX - cropLeft);
                float topY = (float) (pageHeight - (maxY - cropBottom));
                float width = (float) (maxX - minX);
                float height = (float) (maxY - minY);
                float bottomY = topY + height;

                if (Math.max(width, height) < 28f || Math.min(width, height) < 12f) {
                    return; // Skip small decorative bullet icons and hairlines
                }
                if (width > pageWidth * 0.72f || height > pageHeight * 0.70f || width > 500f || height > 650f) {
                    return; // Skip page-sized backgrounds, full-width charts, and banners
                }
                float topMargin = Math.min(72f, pageHeight * 0.09f);
                float bottomMargin = pageHeight - Math.min(60f, pageHeight * 0.08f);
                if (bottomY <= topMargin || topY >= bottomMargin) {
                    return; // Skip header brand logos and footer badges in top/bottom page margins
                }

                for (ImageCandidate existing : pageImages) {
                    if (Math.abs(existing.x() - leftX) <= 4f && Math.abs(existing.y() - topY) <= 4f
                            && Math.abs(existing.width() - width) <= 4f && Math.abs(existing.height() - height) <= 4f) {
                        return; // Skip duplicate image draws stacked at the exact same location
                    }
                }
                if (pageImages.size() >= 80) {
                    return;
                }

                pageImages.add(new ImageCandidate(pageNumber, leftX, topY, width, height, pdImage, null));
            } catch (Throwable ignored) {
            }
        }

        @Override public void appendRectangle(java.awt.geom.Point2D p0, java.awt.geom.Point2D p1, java.awt.geom.Point2D p2, java.awt.geom.Point2D p3) {}
        @Override public void clip(int windingRule) {}
        @Override public void moveTo(float x, float y) {}
        @Override public void lineTo(float x, float y) {}
        @Override public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {}
        @Override public java.awt.geom.Point2D getCurrentPoint() { return new java.awt.geom.Point2D.Float(0, 0); }
        @Override public void closePath() {}
        @Override public void endPath() {}
        @Override public void strokePath() {}
        @Override public void fillPath(int windingRule) {}
        @Override public void fillAndStrokePath(int windingRule) {}
        @Override public void shadingFill(COSName shadingName) {}
    }

    static byte[] compressImage(BufferedImage original, int maxDimension) {
        return compressImage(original, maxDimension, 0.80f);
    }

    static byte[] compressImage(BufferedImage original, int maxDimension, float quality) {
        if (original == null) return null;
        try {
            int width = original.getWidth();
            int height = original.getHeight();
            if (width <= 0 || height <= 0) return null;

            double scale = 1.0;
            if (width > maxDimension || height > maxDimension) {
                scale = Math.min((double) maxDimension / width, (double) maxDimension / height);
            }
            int targetWidth = Math.max(1, (int) Math.round(width * scale));
            int targetHeight = Math.max(1, (int) Math.round(height * scale));

            BufferedImage rgbImage = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g2d = rgbImage.createGraphics();
            try {
                g2d.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2d.setColor(java.awt.Color.WHITE);
                g2d.fillRect(0, 0, targetWidth, targetHeight);
                g2d.drawImage(original, 0, 0, targetWidth, targetHeight, null);
            } finally {
                g2d.dispose();
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            javax.imageio.ImageWriter writer = null;
            java.util.Iterator<javax.imageio.ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (writers.hasNext()) {
                writer = writers.next();
                try (javax.imageio.stream.ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                    writer.setOutput(ios);
                    javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
                    if (param.canWriteCompressed()) {
                        param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
                        param.setCompressionQuality(quality);
                    }
                    writer.write(null, new javax.imageio.IIOImage(rgbImage, null, null), param);
                } finally {
                    writer.dispose();
                }
            } else {
                ImageIO.write(rgbImage, "jpg", baos);
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    static byte[] createThumbnail(byte[] input, int maxDim) {
        if (input == null || input.length == 0) return null;
        try {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(input));
            if (img == null) return input;
            return compressImage(img, maxDim, 0.65f);
        } catch (Throwable ignored) {
            return input;
        }
    }

    static void addPositionedLine(List<PositionedTextLine> lines, int pageNumber,
                                  List<TextPosition> positions) {
        if (positions.isEmpty()) {
            return;
        }
        List<TextPosition> currentSegment = new ArrayList<>();
        double lastEndX = -1;

        for (TextPosition position : positions) {
            double curX = position.getXDirAdj();
            if (lastEndX >= 0 && (curX - lastEndX) > 28.0) {
                flushTextSegment(lines, pageNumber, currentSegment);
                currentSegment.clear();
            }
            currentSegment.add(position);
            lastEndX = Math.max(lastEndX, curX + position.getWidthDirAdj());
        }
        if (!currentSegment.isEmpty()) {
            flushTextSegment(lines, pageNumber, currentSegment);
        }
    }

    private static void flushTextSegment(List<PositionedTextLine> lines, int pageNumber,
                                         List<TextPosition> positions) {
        if (positions.isEmpty()) return;
        StringBuilder text = new StringBuilder();
        double x = positions.get(0).getXDirAdj();
        double y = 0;
        double endX = x;
        for (TextPosition position : positions) {
            text.append(position.getUnicode());
            y += position.getYDirAdj();
            endX = Math.max(endX, position.getXDirAdj() + position.getWidthDirAdj());
        }
        String normalized = text.toString().replaceAll("\\s+", " ").trim();
        if (!normalized.isBlank()) {
            lines.add(new PositionedTextLine(pageNumber, y / positions.size(), x, endX, normalized));
        }
    }

    private void detectUnsupportedLegacyRows(String text, int pageNumber, List<String> unsupportedRows) {
        for (String rawLine : text.split("\\R")) {
            String line = rawLine.replace('\uFFFD', ' ').replaceAll("\\s+", " ").trim();
            if (line.isBlank() || isNoise(line) || HSN_PATTERN.matcher(line).find()) {
                continue;
            }
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("tel") || lower.contains("fax") || lower.contains("toll")
                    || lower.contains("www.") || lower.contains(".com") || lower.contains("@")
                    || lower.contains("cin") || lower.contains("gstin")
                    || line.matches(".*\\b[6-9]\\d{9}\\b.*")) {
                continue;
            }
            if (LEGACY_SKU_CANDIDATE.matcher(line).find() && !ROW_PATTERN.matcher(line).matches()) {
                unsupportedRows.add(skippedRowWarning(pageNumber, line,
                        "its numeric SKU, name, or price was incomplete"));
            }
        }
    }

    private static String skippedRowWarning(int pageNumber, String line, String reason) {
        String excerpt = line.length() > 180 ? line.substring(0, 177) + "..." : line;
        return "Page " + pageNumber + ": rejected catalogue row \"" + excerpt + "\" because " + reason + ".";
    }

    private void importLegacyRows(Brand brand, List<CatalogRow> rows, ImportCounters counters) {
        importLegacyRows(brand, rows, counters, null, null);
    }

    private void importLegacyRows(Brand brand, List<CatalogRow> rows, ImportCounters counters,
                                  CatalogProgressListener listener, CatalogVersion catalogVersion) {
        Map<LegacyFamilyKey, ProductFamily> families = new LinkedHashMap<>();
        for (CatalogRow row : rows) {
            LegacyFamilyKey familyKey = new LegacyFamilyKey(
                    row.sourcePage(), row.systemName(), row.name(), row.hsnCode());
            ProductFamily family = families.computeIfAbsent(familyKey, ignored ->
                    new ProductFamily(row.name(), row.hsnCode(), new ArrayList<>()));
            family.variants().add(new CatalogVariant(row.sku(), row.size(), row.mrp(),
                    row.material(), row.materialCode(), row.itemCode(), row.color(), row.description(), row.effectiveImageBytes()));
        }
        for (Map.Entry<LegacyFamilyKey, ProductFamily> entry : families.entrySet()) {
            importFamilies(brand, entry.getKey().systemName(), entry.getKey().pageNumber(),
                    List.of(entry.getValue()), counters, listener, rows.size(), catalogVersion);
        }
    }

    private void importCatalogRows(Brand brand, PDDocument document, List<CatalogRow> rows,
                                   ImportCounters counters) throws IOException {
        importCatalogRows(brand, document, rows, counters, null, null);
    }

    private void importCatalogRows(Brand brand, PDDocument document, List<CatalogRow> rows,
                                   ImportCounters counters, CatalogProgressListener listener,
                                   CatalogVersion catalogVersion) throws IOException {
        Map<Integer, List<CatalogRow>> rowsByPage = new LinkedHashMap<>();
        for (CatalogRow row : rows) {
            rowsByPage.computeIfAbsent(row.sourcePage(), ignored -> new ArrayList<>()).add(row);
        }

        for (Map.Entry<Integer, List<CatalogRow>> entry : rowsByPage.entrySet()) {
            int pageNumber = entry.getKey();
            List<CatalogRow> pageRows = entry.getValue();
            Map<String, List<ProductFamily>> familiesByCategory = new LinkedHashMap<>();
            String pageFallbackSystem = null;
            for (CatalogRow row : pageRows) {
                String rowSystemName = row.systemName();
                if (rowSystemName == null || rowSystemName.isBlank()) {
                    if (pageFallbackSystem == null) {
                        pageFallbackSystem = (document != null && pageNumber <= document.getNumberOfPages())
                                ? detectSystemName(document.getPage(pageNumber - 1))
                                : "General Catalogue";
                    }
                    rowSystemName = pageFallbackSystem;
                }
                ProductFamily family = new ProductFamily(row.name(), row.hsnCode(),
                        new ArrayList<>(List.of(new CatalogVariant(row.sku(), row.size(), row.mrp(),
                                row.material(), row.materialCode(), row.itemCode(), row.color(), row.description(), row.effectiveImageBytes()))));
                familiesByCategory.computeIfAbsent(rowSystemName, ignored -> new ArrayList<>()).add(family);
            }
            for (Map.Entry<String, List<ProductFamily>> catEntry : familiesByCategory.entrySet()) {
                importFamilies(brand, catEntry.getKey(), pageNumber, catEntry.getValue(), counters, listener, rows.size(), catalogVersion);
            }
            // Evict per-page rendered canvas immediately after saving this page's products to bound heap usage
            for (CatalogRow row : pageRows) {
                if (row.imageCandidate() != null) {
                    row.imageCandidate().evictPageCanvas(pageNumber);
                }
            }
        }
    }

    private void importFamilies(Brand brand, String systemName, int pageNumber,
                                List<ProductFamily> families, ImportCounters counters) {
        importFamilies(brand, systemName, pageNumber, families, counters, null, 0, null);
    }

    private void importFamilies(Brand brand, String systemName, int pageNumber,
                                List<ProductFamily> families, ImportCounters counters,
                                CatalogProgressListener listener, int totalExpected) {
        importFamilies(brand, systemName, pageNumber, families, counters, listener, totalExpected, null);
    }

    private void importFamilies(Brand brand, String systemName, int pageNumber,
                                List<ProductFamily> families, ImportCounters counters,
                                CatalogProgressListener listener, int totalExpected,
                                CatalogVersion catalogVersion) {
        if (families.isEmpty()) {
            return;
        }
        Long storeId = resolveBrandStoreId(brand);
        Category category = findOrCreateCategory(storeId, systemName);

        for (ProductFamily family : families) {
            for (CatalogVariant variant : family.variants()) {
                Product product = productRepository.findBySkuAndStoreId(variant.sku(), storeId).orElse(null);
                boolean created = product == null;
                BigDecimal oldMrp = created ? null : product.getMrp();
                BigDecimal oldSellingPrice = created ? null : product.getSellingPrice();

                if (created) {
                    product = new Product();
                    product.setStoreId(storeId);
                    product.setSku(variant.sku());
                    product.setStockQuantity(0);
                    product.setReorderLevel(10);
                    product.setUnit("Piece");
                    // Imported brand catalogue items remain catalogue-only until stocked or dealt by the store
                    product.setIsDealt(false);
                } else if (product.getIsDealt() == null) {
                    product.setIsDealt(false);
                }

                String safeName = (family.name() != null && !family.name().isBlank()) ? limit(family.name(), 200) : "--";
                product.setName(safeName);
                String safeDesc = variant.description() != null && !variant.description().isBlank() ? variant.description() : "--";
                product.setDescription(safeDesc);
                product.setSize(variant.size() != null && !variant.size().isBlank() ? limit(variant.size(), 100) : "--");
                StringBuilder specsBuilder = new StringBuilder("Source PDF page: ").append(pageNumber);
                if (variant.size() != null && !variant.size().equals("--")) {
                    specsBuilder.append("; Size: ").append(variant.size());
                }
                if (variant.color() != null && !variant.color().isBlank() && !variant.color().equals("--")) {
                    specsBuilder.append("; Finish: ").append(variant.color());
                }
                if (safeDesc.startsWith("Std. Pkg:")) {
                    specsBuilder.append("; ").append(safeDesc);
                }
                product.setSpecifications(specsBuilder.toString());
                product.setBarcode(null);
                product.setPurchasePrice(null);
                product.setGstRate(deriveGstRate(family.hsnCode()));
                product.setColor(variant.color() != null && !variant.color().isBlank() ? limit(variant.color(), 100) : null);
                product.setMaterial(variant.material() != null && !variant.material().isBlank() ? variant.material() : "--");
                product.setMaterialCode(optionalCatalogIdentifier(variant.materialCode()));
                product.setItemCode(optionalCatalogIdentifier(variant.itemCode()));
                product.setBrand(brand);
                product.setCategory(category);
                product.setHsnCode(family.hsnCode() != null && !family.hsnCode().isBlank() ? family.hsnCode() : "--");
                BigDecimal safeMrp = variant.mrp() != null ? variant.mrp() : BigDecimal.ZERO;
                product.setMrp(safeMrp);
                product.setSellingPrice(safeMrp);
                product.setIsActive(true);
                if (product.getIsFeatured() == null) product.setIsFeatured(false);

                product = productRepository.save(product);

                // Option B: Record price history snapshot for catalog version & rollback
                if (catalogVersion != null && productPriceHistoryRepository != null) {
                    String changeType = created ? "CREATED" : (oldMrp != null && oldMrp.compareTo(safeMrp) == 0 ? "UNCHANGED" : "UPDATED");
                    ProductPriceHistory history = ProductPriceHistory.builder()
                            .catalogVersion(catalogVersion)
                            .product(product)
                            .sku(product.getSku())
                            .oldMrp(oldMrp)
                            .newMrp(safeMrp)
                            .oldSellingPrice(oldSellingPrice)
                            .newSellingPrice(safeMrp)
                            .changeType(changeType)
                            .build();
                    productPriceHistoryRepository.save(history);
                }

                if (variant.imageBytes() != null && variant.imageBytes().length > 0 && fileUploadService != null && productImageRepository != null) {
                    try {
                        String storedPath = fileUploadService.storeGeneratedFile(variant.imageBytes(), ".jpg", "products");
                        String downloadUri = "/api/files/download/" + storedPath;
                        ProductImage imgEntity = new ProductImage();
                        imgEntity.setProduct(product);
                        imgEntity.setImageUrl(downloadUri);
                        imgEntity.setIsPrimary(true);
                        imgEntity.setDisplayOrder(1);
                        productImageRepository.save(imgEntity);
                        counters.imagesLinked++;
                    } catch (Exception ignored) {
                    }
                }

                if (created) counters.created++;
                else counters.updated++;

                if (listener != null && totalExpected > 0 && (counters.created + counters.updated) % 10 == 0) {
                    listener.onProgress(counters.created + counters.updated, totalExpected,
                            "Saved product " + (counters.created + counters.updated) + " of " + totalExpected + " to database...",
                            counters.created + counters.updated, counters.imagesLinked);
                }
            }
        }
    }

    static String optionalCatalogIdentifier(String value) {
        if (value == null || value.isBlank() || "--".equals(value.trim())) {
            return null;
        }
        return value.trim();
    }

    private List<ProductFamily> parseFamilies(String text, int pageNumber) {
        List<ProductFamily> families = new ArrayList<>();
        String candidateHeading = null;
        ProductFamily current = null;

        for (String rawLine : text.split("\\R")) {
            String line = rawLine.replace('\uFFFD', ' ').replaceAll("\\s+", " ").trim();
            if (line.isBlank() || isNoise(line)) continue;

            Matcher hsn = HSN_PATTERN.matcher(line);
            if (hsn.find()) {
                if (current != null) current.hsnCode = hsn.group(1);
                continue;
            }

            Matcher row = ROW_PATTERN.matcher(line);
            if (row.matches()) {
                if (current == null || !current.name().equals(candidateHeading)) {
                    if (current != null && !current.variants().isEmpty()) families.add(current);
                    current = new ProductFamily(cleanHeading(candidateHeading), null, new ArrayList<>());
                }
                try {
                    String size = extractSizeIgnoreQuantity(row.group(1));
                    String pkgInfo = extractPkgInfo(row.group(1));
                    current.variants().add(new CatalogVariant(
                            row.group(2), size,
                            new BigDecimal(row.group(3).replace(",", "")),
                            null, null, null, null, pkgInfo, null));
                } catch (NumberFormatException ignored) {
                }
                continue;
            }

            if (looksLikeHeading(line)) {
                if (current != null && !current.variants().isEmpty()) {
                    families.add(current);
                    current = null;
                }
                candidateHeading = line;
            }
        }
        if (current != null && !current.variants().isEmpty()) families.add(current);
        return families;
    }

    private String extractColumn(PDPage page, String regionName, float x, float width) throws IOException {
        PDFTextStripperByArea stripper = new PDFTextStripperByArea();
        stripper.setSortByPosition(true);
        stripper.addRegion(regionName, new Rectangle(Math.round(x), 0, Math.round(width),
                Math.round(page.getMediaBox().getHeight())));
        stripper.extractRegions(page);
        return stripper.getTextForRegion(regionName);
    }

    private String detectSystemName(PDPage page) throws IOException {
        String pageText = extractColumn(page, "system", 0, page.getMediaBox().getWidth());
        for (String line : pageText.split("\\R")) {
            String value = line.replaceAll("\\s+", " ").trim();
            String upper = value.toUpperCase(Locale.ROOT);
            if (value.length() <= 100 && (upper.contains("PLUMBING SYSTEM")
                    || upper.contains("DRAINAGE SYSTEM") || upper.startsWith("SWR PIPES")
                    || upper.contains("SEWAGE SOLUTIONS"))) {
                return value;
            }
        }
        return "General Catalogue";
    }

    static String classifyLegacyCategory(String pageSystemName, String familyName) {
        String upperFamily = familyName == null ? "" : familyName.toUpperCase(Locale.ROOT);
        String upperSystem = pageSystemName == null ? "" : pageSystemName.toUpperCase(Locale.ROOT);
        boolean isCpvcSystem = upperSystem.contains("CPVC") || upperSystem.contains("PLUMBING");

        if (upperFamily.matches(".*\\bPIPE(?:S)?\\b.*") && !upperFamily.contains("FITMENT")) {
            return isCpvcSystem ? "CPVC Pipes" : "Pipes";
        }
        if (upperFamily.contains("SOLVENT CEMENT") || upperFamily.contains("PRIMER")) {
            return "Solvent Cement & Primer";
        }
        if (upperFamily.contains("BRASS") || upperFamily.contains("MABT") || upperFamily.contains("FABT")
                || upperFamily.contains("MIXER ADAPTOR") || upperFamily.contains("TEE HOLDER")
                || upperFamily.contains("ELBOW HOLDER")) {
            return isCpvcSystem ? "CPVC Brass Fittings" : "Brass Fittings";
        }
        if (upperFamily.contains("VALVE") || upperFamily.contains("STOP COCK")) {
            return isCpvcSystem ? "CPVC Valves" : "Valves";
        }
        if (upperFamily.contains("CLAMP") || upperFamily.contains("WASHER")
                || upperFamily.contains("GASKET") || upperFamily.contains("EXPANSION LOOP")) {
            return "Clamps & Washers";
        }
        if (isCpvcSystem && !upperFamily.isBlank()) {
            return "CPVC Fittings";
        }
        return (pageSystemName != null && !pageSystemName.isBlank()) ? pageSystemName : "General Catalogue";
    }

    static String classifyGenericCategory(String sectionHeader, String productName, String rawText) {
        String itemText = ((productName != null ? productName : "") + " " + (rawText != null ? rawText : ""))
                .toUpperCase(Locale.ROOT);
        String sectionText = (sectionHeader != null ? sectionHeader : "").toUpperCase(Locale.ROOT);
        String combined = (sectionText + " " + itemText).trim();

        // Explicit item-level disambiguation first (handles mixed cards like Cistern/Seat Cover inside Closet sections)
        if (itemText.contains("WATER HEATER") || itemText.contains("GEYSER") || sectionText.contains("WATER HEATER")) {
            return "Water Heaters";
        }
        if (sectionText.contains("KITCHEN SINK") || itemText.contains("KITCHEN SINK")) {
            return "Kitchen Sinks";
        }
        if (itemText.contains("SEAT COVER") || itemText.contains("CISTERN") || itemText.contains("PUSH PLATE")
                || sectionText.contains("SEAT COVER") || sectionText.contains("POLYMER CISTERN")
                || sectionText.contains("PUSH PLATE")) {
            return "Cisterns & Seat Covers";
        }
        if (itemText.contains("SMART TOILET") || itemText.contains("URINAL")
                || sectionText.contains("SMART TOILET") || sectionText.contains("URINAL")
                || sectionText.contains("SENSOR FLUSH")) {
            return "Smart Toilets & Urinals";
        }
        if (itemText.contains("VANITY") || sectionText.contains("VANITY")) {
            return "Vanity & Furniture";
        }
        if (itemText.contains("BOTTLE TRAP") || itemText.contains("EXTENSION NIPPLE")
                || itemText.contains("HEALTH FAUCET")
                || sectionText.contains("ACCESSORIES") || sectionText.contains("WELLNESS")
                || sectionText.contains("BOTTLE TRAP") || sectionText.contains("EXTENSION NIPPLE")) {
            return "Accessories & Fittings";
        }
        if (itemText.contains("SHOWER") || itemText.contains("DIVERTER")
                || sectionText.contains("SHOWER") || sectionText.contains("THERMOSTATIC DIVERTER")
                || sectionText.contains("DIVERTER")) {
            return "Showers & Diverters";
        }
        if (itemText.contains("MIXER") || itemText.contains("PILLAR COCK") || itemText.contains("BIB COCK")
                || itemText.contains("ANGLE VALVE") || itemText.contains("SPOUT") || itemText.contains("FAUCET")
                || itemText.contains("FLUSH COCK") || itemText.contains("STOP COCK")
                || sectionText.contains("FAUCET") || sectionText.contains("KITCHEN MIXER")
                || sectionText.contains("WALL SPOUT") || sectionText.contains("ANGLE VALVE")
                || sectionText.contains("CONCEALED BOD") || sectionText.contains("FLUSH COCK")
                || sectionText.contains("TWISTER")
                || (sectionText.contains("COLLECTION") && !sectionText.contains("SHOWER") && !sectionText.contains("WELLNESS"))) {
            return "Faucets & Mixers";
        }
        if (sectionText.contains("ONE PIECE") || itemText.contains("ONE PIECE")) {
            return "One Piece WC";
        }
        if (sectionText.contains("WALL HUNG WC") || sectionText.contains("WALL HUNG WITH DUAL FLUSH")
                || (sectionText.contains("WALL HUNG") && !sectionText.contains("BASIN") && !sectionText.contains("VANITY"))
                || itemText.contains("WALL HUNG CLOSET") || itemText.contains("WALL HUNG WC")) {
            return "Wall Hung WC";
        }
        if (sectionText.contains("FLOOR MOUNTED") || sectionText.contains("COUPLED CLOSET")
                || sectionText.contains("BACK TO WALL") || sectionText.contains("SQUATTING PAN")
                || itemText.contains("CLOSET") || itemText.contains("SQUATTING PAN")) {
            return "Floor Mounted Closets";
        }
        if (sectionText.contains("BASIN") || sectionText.contains("PEDESTAL")
                || itemText.contains("BASIN") || itemText.contains("PEDESTAL")) {
            return "Wash Basins";
        }
        if (sectionText.contains("FITTINGS") || combined.contains("FLUSHING")) {
            return "Accessories & Fittings";
        }
        return null;
    }

    private Category findOrCreateCategory(Long storeId, String systemName) {
        String categoryName = limit(systemName, 100);
        return categoryRepository.findByNameAndStoreId(categoryName, storeId).orElseGet(() -> {
            Category category = new Category();
            category.setStoreId(storeId);
            category.setName(categoryName);
            category.setDescription("Imported product system from a brand catalogue");
            category.setIsActive(true);
            return categoryRepository.save(category);
        });
    }

    private void validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a PDF file to upload.");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Only PDF catalogues are supported.");
        }
        try (java.io.InputStream is = file.getInputStream()) {
            byte[] header = new byte[5];
            int read = is.read(header);
            if (read < 5 || header[0] != '%' || header[1] != 'P' || header[2] != 'D' || header[3] != 'F' || header[4] != '-') {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file does not have valid PDF magic bytes (%PDF-).");
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to inspect file: " + e.getMessage());
        }
    }

    private boolean isNoise(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.contains("part no") || lower.contains("taxes/pc") || lower.startsWith("size ")
                || line.startsWith("(") || lower.contains("pkg. qty") || lower.contains("std. box")
                || lower.contains("warranty applicable")
                || lower.contains("manufactured from") || lower.contains("introducing shortly")
                || lower.matches("^(revised|speciality|new|first in india).*$") || line.matches("^\\d+$");
    }

    private boolean looksLikeHeading(String line) {
        if (line == null || line.length() < 3 || line.length() > 100) {
            return false;
        }
        if (line.matches(".*\\d{7,10}.*") || line.matches("^[\\d.,/\\- xX]+$")) {
            return false;
        }
        // Reject unpriced dash table rows like "6.5 2½ - - - -" or "8 3 - - - -"
        if (!line.matches(".*[A-Za-z]{2,}.*")
                || line.matches(".*-\\s+-(?:\\s+-)*.*")
                || line.matches("^\\d+(?:\\.\\d+)?\\s+[\\d½¾¼/]+\\s+.*")) {
            return false;
        }
        return true;
    }

    private static String extractPkgInfo(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.replaceAll("(?i)^(size\\s*)+", "").replaceAll("\\s+", " ").trim();
        String[] tokens = text.split("\\s+");
        if (tokens.length < 3) {
            return null;
        }
        int end = tokens.length;
        int strippedCount = 0;
        List<String> extracted = new ArrayList<>();
        while (end > 0 && strippedCount < 2) {
            String token = tokens[end - 1];
            if (token.matches("^[-–—]+$") || token.matches("^(?i)(na|n/a)$")) {
                extracted.add(0, "-");
                end--;
                strippedCount++;
            } else if (token.matches("^\\d+$")) {
                int val;
                try {
                    val = Integer.parseInt(token);
                } catch (NumberFormatException e) {
                    break;
                }
                if (val >= 5 || strippedCount == 1) {
                    extracted.add(0, token);
                    end--;
                    strippedCount++;
                } else {
                    break;
                }
            } else {
                break;
            }
        }
        if (extracted.isEmpty()) {
            return null;
        }
        String pkg = extracted.size() >= 1 ? extracted.get(0) : "-";
        String box = extracted.size() >= 2 ? extracted.get(1) : "-";
        if (pkg.equals("-") && box.equals("-")) {
            return null;
        }
        if (!pkg.equals("-") && !box.equals("-")) {
            return "Std. Pkg: " + pkg + "; Box Qty: " + box;
        }
        return !pkg.equals("-") ? "Std. Pkg: " + pkg : "Box Qty: " + box;
    }

    private static String inferLegacyMaterial(String pageSystemName, String familyName) {
        String upperFamily = familyName == null ? "" : familyName.toUpperCase(Locale.ROOT);
        String upperSystem = pageSystemName == null ? "" : pageSystemName.toUpperCase(Locale.ROOT);
        if (upperFamily.contains("SS BOLT") || upperFamily.contains("STAINLESS STEEL")) {
            return "Stainless Steel";
        }
        if (upperFamily.contains("BRASS") || upperFamily.contains("MABT") || upperFamily.contains("FABT")) {
            return upperSystem.contains("CPVC") ? "CPVC / Brass" : "Brass";
        }
        if (upperSystem.contains("CPVC") || upperSystem.contains("FLOWGUARD")) {
            return "CPVC";
        }
        return null;
    }

    private static BigDecimal deriveGstRate(String hsnCode) {
        if (hsnCode == null || hsnCode.isBlank() || hsnCode.equals("--")) {
            return null;
        }
        String clean = hsnCode.replaceAll("[^0-9]", "");
        if (clean.length() >= 4) {
            // Sanitaryware, CPVC pipes/fittings, brass/SS valves & adhesives carry standard 18% GST
            return new BigDecimal("18.00");
        }
        return null;
    }

    private String cleanHeading(String heading) {
        return heading == null || heading.isBlank() ? "Catalogue Product" : limit(heading.trim(), 140);
    }

    public static String extractSizeIgnoreQuantity(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String text = value.replaceAll("(?i)^(size\\s*)+", "").replaceAll("\\s+", " ").trim();

        String[] tokens = text.split("\\s+");
        int end = tokens.length;
        int strippedCount = 0;

        while (end > 0 && strippedCount < 2) {
            String token = tokens[end - 1];
            if (token.matches("^[-–—]+$") || token.matches("^(?i)(na|n/a)$")) {
                end--;
                strippedCount++;
            } else if (token.matches("^\\d+$")) {
                int val;
                try {
                    val = Integer.parseInt(token);
                } catch (NumberFormatException e) {
                    break;
                }
                if (val >= 5) {
                    end--;
                    strippedCount++;
                } else if (strippedCount == 1) {
                    end--;
                    strippedCount++;
                } else {
                    break;
                }
            } else {
                break;
            }
        }

        if (end == 0) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < end; i++) {
            if (i > 0) sb.append(" ");
            sb.append(tokens[i]);
        }
        String sizeText = sb.toString().trim();

        Matcher compoundMatcher = Pattern.compile("^(\\d+(?:\\.\\d+)?\\s*x\\s*\\d+(?:\\.\\d+)?)\\s+(.+)$").matcher(sizeText);
        if (compoundMatcher.matches()) {
            String cmPart = compoundMatcher.group(1).trim();
            String inchPart = compoundMatcher.group(2).trim();
            return inchPart + "\" (" + cmPart + " cm)";
        }

        Matcher singleMatcher = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s+([0-9½¾¼/]+)$").matcher(sizeText);
        if (singleMatcher.matches()) {
            String cmPart = singleMatcher.group(1).trim();
            String inchPart = singleMatcher.group(2).trim();
            return inchPart + "\" (" + cmPart + " cm)";
        }

        return sizeText;
    }

    private String cleanVariant(String value) {
        return extractSizeIgnoreQuantity(value);
    }

    private static String limit(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    static final class CatalogLineParser {
        private static final String PRICE_PREFIX = "(?:(?:Rs\\.?|INR|[t₹<$€£?]|['’]\\s*\\(?)\\s*)";
        private static final String PRICE_VALUE = "((?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?)";
        private static final String PRICE_MARKER = "(?i)(?:\\bRs\\.?|\\bINR\\b|[₹$€£]|"
                + "(?-i:(?<![A-Za-z0-9])t(?=\\s*\\d))|['’]\\s*\\(?\\s*(?=\\d))";
        private static final String PRICE_NUMBER = "(\\d{1,3}(?:,\\s*\\d{3})+|\\d+)(?:\\.\\d{2})?";
        private static final Pattern PRICE_TOKEN = Pattern.compile(
                PRICE_MARKER + "\\s*" + PRICE_NUMBER + "(?:\\s*[/|1-]+)?(?![\\dA-Za-z,.])");
        private static final Pattern PRICE_MARKER_ONLY = Pattern.compile(PRICE_MARKER);
        private static final Pattern MAPPED_RUPEE_PRICE = Pattern.compile(
                "(?i)^I\\s*((?:\\d{1,3}(?:,\\d{3})+|\\d{4,6})(?:\\.\\d{2})?)$");
        private static final Pattern SPLIT_ALPHA_NUMERIC_SKU = Pattern.compile(
                "^([A-Z][A-Z0-9-]{3,20})\\s+([A-Z])\\s+(\\d{1,2})\\s+(.+)$",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern SPLIT_NUMERIC_SKU = Pattern.compile(
                "^([A-Z][A-Z0-9-]{2,20})\\s+(\\d)\\s+([A-Z].+)$",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern SKU_FIRST_PRODUCT = Pattern.compile(
                "^([A-Z0-9./-]{3,30})\\s+(.+)$", Pattern.CASE_INSENSITIVE);
        private static final Pattern NAME_FIRST_PRODUCT = Pattern.compile(
                "^(.+?)\\s+([A-Z0-9./-]{3,30})$", Pattern.CASE_INSENSITIVE);
        private static final Pattern SKU_FIRST_ROW = Pattern.compile(
                "^([A-Z][A-Z0-9-]{3,20})\\s+(.+?)\\s+" + PRICE_PREFIX + PRICE_VALUE + "$",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern NAME_FIRST_ROW = Pattern.compile(
                "^(.+?)\\s+([A-Z][A-Z0-9-]{3,20})\\s+" + PRICE_PREFIX + PRICE_VALUE + "$",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern STRICT_SKU_TOKEN = Pattern.compile(
                "(?<![A-Z0-9-])[A-Z][A-Z0-9-]{3,20}(?![A-Z0-9-])",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern BROAD_SKU_TOKEN = Pattern.compile(
                "(?<![A-Z0-9./-])[A-Z0-9./-]{3,30}(?![A-Z0-9./-])",
                Pattern.CASE_INSENSITIVE);
        private static final Pattern CURRENCY_MARKER = Pattern.compile(
                "(?i)(?:^|\\s)(?:Rs\\.?|INR|[₹<$€£?]|t|['’]\\s*\\(?)(?=\\s*"
                        + "(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{2})?(?:\\s|$))");
        private static final Pattern LABELED_FIELD = Pattern.compile(
                "(?i)\\b(HSN(?:\\s*CODE)?|MATERIAL\\s*CODE|ITEM\\s*(?:/\\s*PRODUCT\\s*)?CODE|"
                        + "PRODUCT\\s*CODE|MATERIAL)\\s*[:#]\\s*([A-Z0-9][A-Z0-9./-]{0,39})\\b");
        private static final Set<String> COMMON_WORDS = Set.of(
                "AND", "FOR", "THE", "SIZE", "WITH", "PACK", "PIECE", "PIECES", "WHITE",
                "COLOR", "COLOUR", "INCH", "INCHES", "TYPE", "SET", "STANDARD", "SPECIAL");

        private CatalogLineParser() {
        }

        private static boolean isBrochureOrPrefacePage(List<PositionedTextLine> lines) {
            if (lines == null || lines.isEmpty()) return true;
            int pageNo = lines.get(0).pageNumber();
            String fullText = lines.stream().map(PositionedTextLine::text).collect(java.util.stream.Collectors.joining(" ")).toLowerCase(Locale.ROOT);
            if (pageNo > 5) {
                if (pageNo <= 10) return false;
                boolean hasIndexHeader = lines.stream().anyMatch(l -> {
                    String t = normalizeCatalogText(l.text()).toUpperCase(Locale.ROOT);
                    return t.equals("INDEX") || t.equals("PRODUCT INDEX") || t.equals("TABLE OF CONTENTS");
                });
                long currencyPriceCount = lines.stream().filter(l ->
                        l.text().matches("(?i).*(?:₹|Rs\\.?|INR)\\s*\\d+.*")
                                || l.text().matches(".*(?<![A-Za-z0-9])t\\s*[\\d,]{3,}.*")).count();
                long pageNumLines = lines.stream().filter(l -> l.text().trim().matches("^\\d{1,3}$")).count();
                if (hasIndexHeader && currencyPriceCount == 0) {
                    return true;
                }
                return currencyPriceCount == 0 && pageNumLines >= 10 && lines.size() >= 15;
            }
            boolean hasBrochureTerms = fullText.contains("since 1952")
                    || fullText.contains("milestones")
                    || fullText.contains("company profile")
                    || fullText.contains("display studios")
                    || fullText.contains("manufacturing plants")
                    || fullText.contains("dealers and retailers")
                    || fullText.contains("evolve-where")
                    || fullText.contains("brand campaign")
                    || fullText.contains("network of dealers");
            if (hasBrochureTerms) {
                long priceCount = lines.stream().filter(l -> l.text().matches("(?i).*₹\\s*\\d+.*|.*Rs\\.?\\s*\\d+.*")).count();
                return priceCount < 2;
            }
            return false;
        }

        record ExtractedDetails(String cleanName, String size, String description) {}

        private static ExtractedDetails extractDetails(String rawName, String rawText) {
            if (rawName == null || rawName.isBlank() || rawName.equals("--")) {
                return new ExtractedDetails("--", "--", "--");
            }
            String text = (rawText != null && !rawText.isBlank()) ? rawText : rawName;
            String name = stripOuterNoise(rawName.trim());
            String size = null;
            String description = null;

            Matcher dim3D = Pattern.compile("(?i)(?:\\(|\\b)(\\d+(?:\\.\\d+)?\\s*[xX*]\\s*\\d+(?:\\.\\d+)?(?:\\s*[xX*]\\s*\\d+(?:\\.\\d+)?)?\\s*(?:mm|cm|mtr|inch|in)?)(?:\\)|\\b)").matcher(text);
            if (dim3D.find()) {
                String candidateDim = dim3D.group(1).replaceAll("\\s+", " ").trim();
                boolean has3Axes = candidateDim.split("(?i)[xX*]").length >= 3;
                boolean hasUnit = candidateDim.matches("(?i).*\\b(?:mm|cm|mtr|inch|in)$");
                if (has3Axes || hasUnit) {
                    size = candidateDim;
                    String nameAfter3D = name.replace(dim3D.group(0), " ")
                            .replace(candidateDim, " ")
                            .replaceAll("\\s+", " ").trim();
                    nameAfter3D = stripOuterNoise(nameAfter3D);
                    if (!nameAfter3D.isBlank() && !nameAfter3D.equals("--") && !isPriceOnly(nameAfter3D)
                            && nameAfter3D.matches(".*[A-Za-z]{2,}.*")) {
                        name = nameAfter3D;
                    } else if (!text.equals(rawName)) {
                        // Dimension came from card metadata below SKU; keep cleaned product name intact
                        name = stripOuterNoise(rawName.trim());
                    } else {
                        size = null;
                    }
                }
            }

            if (size == null) {
                Matcher roughInDim = Pattern.compile("(?i)\\b(RBD[-\\s]*\\(?\\d{2,3}(?:\\s*-\\s*\\d{2,3})?\\s*mm\\)?|S-?(?:110|220|230|300)\\b|(?:S/P|S|P)-Trap)\\b").matcher(text);
                if (roughInDim.find()) {
                    size = roughInDim.group(1).replaceAll("[()]", "").replaceAll("\\s+", " ").trim();
                }
            }

            if (size == null) {
                Matcher dim1D = Pattern.compile("(?i)(?:\\(|\\b)(\\d+(?:\\.\\d+)?\\s*(?:mm|cm|mtr|meter|inch|in|ft|feet|ltr|l|bar|\"|''))(?:\\)|\\b)").matcher(text);
                if (dim1D.find()) {
                    size = dim1D.group(1).trim();
                }
            }

            List<String> descParts = new ArrayList<>();
            Matcher specMatcher = Pattern.compile("(?i)\\b(To be f[i]tted with concealed body|With UF Seat Cover|With In\\s*built Jet|With Hi-Jet|Soft close Seat(?:\\s+and)? Cover|Concealed Trap|Floor Mounted|Wall Hung|Table Top|Slim Seat Cover|Cistern Set(?:\\s+including)?\\s+Dual Flush Fittings|Single Lever (?:Concealed Diverter|Wall Mixer)|Bath Tub Spout (?:with [^,]+)?|Thermostat Diverter(?: - (?:Two|Three) Way)?)\\b").matcher(text);
            while (specMatcher.find()) {
                String match = specMatcher.group(1).replaceAll("\\s+", " ").trim();
                if (descParts.stream().noneMatch(p -> p.equalsIgnoreCase(match))) {
                    descParts.add(match);
                }
            }

            Matcher compatMatcher = Pattern.compile("(?i)(Compatible\\s+with\\s+[A-Za-z0-9& ,/-]{3,40})(?:\\)|\\b|$)").matcher(text);
            if (compatMatcher.find()) {
                String compat = compatMatcher.group(1)
                        .replaceFirst("(?i)^compatible\\s+with\\b", "Compatible with")
                        .replaceAll("\\s+", " ").trim();
                if (descParts.stream().noneMatch(p -> p.equalsIgnoreCase(compat))) {
                    descParts.add(compat);
                }
            }

            Matcher parenSpec = Pattern.compile("\\((Trim \\+ Body|Trim Only|Body|Upper Trim|Diverter Body)\\)", Pattern.CASE_INSENSITIVE).matcher(text);
            if (parenSpec.find()) {
                String pDesc = parenSpec.group(1).trim();
                if (descParts.stream().noneMatch(p -> p.equalsIgnoreCase(pDesc))) {
                    descParts.add(pDesc);
                }
            }
            if (!descParts.isEmpty()) {
                description = String.join("; ", descParts);
            }

            name = cleanProductDisplayName(name);

            return new ExtractedDetails(
                    name,
                    (size != null && !size.isBlank()) ? size : "--",
                    (description != null && !description.isBlank()) ? description : "--"
            );
        }

        static CatalogParseResult parsePositioned(List<PositionedTextLine> lines) {
            return parsePositioned(lines, List.of(), false);
        }

        static CatalogParseResult parsePositioned(List<PositionedTextLine> lines,
                                                  List<PositionedImage> images,
                                                  boolean exhaustive) {
            List<ImageCandidate> candidates = images == null ? List.of() :
                    images.stream().map(img -> new ImageCandidate(img.pageNumber(), (float) img.x(), (float) img.y(), (float) img.width(), (float) img.height(), null, img.imageBytes())).toList();
            return parsePositionedCandidates(lines, candidates, exhaustive);
        }

        static CatalogParseResult parsePositionedCandidates(List<PositionedTextLine> lines,
                                                            List<ImageCandidate> images,
                                                            boolean exhaustive) {
            return parsePositionedCandidates(lines, images, exhaustive, null);
        }

        static CatalogParseResult parsePositionedCandidates(List<PositionedTextLine> lines,
                                                            List<ImageCandidate> images,
                                                            boolean exhaustive,
                                                            PDDocument document) {
            return parsePositionedCandidates(lines, images, exhaustive, document, null);
        }

        static CatalogParseResult parsePositionedCandidates(List<PositionedTextLine> lines,
                                                            List<ImageCandidate> images,
                                                            boolean exhaustive,
                                                            PDDocument document,
                                                            CatalogProgressListener listener) {
            if (lines == null || lines.isEmpty()) {
                return new CatalogParseResult(List.of(), List.of(), 0);
            }

            Map<Integer, List<PositionedTextLine>> linesByPage = new LinkedHashMap<>();
            for (PositionedTextLine line : lines) {
                linesByPage.computeIfAbsent(line.pageNumber(), ignored -> new ArrayList<>()).add(line);
            }

            Map<Integer, List<ImageCandidate>> imagesByPage = new HashMap<>();
            if (images != null) {
                for (ImageCandidate img : images) {
                    imagesByPage.computeIfAbsent(img.pageNumber(), ignored -> new ArrayList<>()).add(img);
                }
            }

            List<CatalogRow> allRows = new ArrayList<>();
            List<String> allWarnings = new ArrayList<>();
            int totalSkipped = 0;
            Map<Integer, BufferedImage> pageCanvasCache = new java.util.concurrent.ConcurrentHashMap<>();
            PDFRenderer sharedRenderer = document != null ? new PDFRenderer(document) : null;

            int totalPages = linesByPage.size();
            int pageIdx = 0;
            for (Map.Entry<Integer, List<PositionedTextLine>> entry : linesByPage.entrySet()) {
                pageIdx++;
                int pageNo = entry.getKey();
                List<PositionedTextLine> pageLines = entry.getValue();
                List<ImageCandidate> pageImages = imagesByPage.getOrDefault(pageNo, List.of());
                PageParseResult pageResult = parsePage(pageLines, pageImages, exhaustive, document, sharedRenderer, pageCanvasCache);
                allRows.addAll(pageResult.rows());
                allWarnings.addAll(pageResult.warnings());
                totalSkipped += pageResult.skippedRows();

                if (listener != null) {
                    listener.onProgress(pageIdx, totalPages,
                            "Scanned page " + pageNo + " of " + totalPages + " (" + allRows.size() + " products found)",
                            allRows.size(), images != null ? images.size() : 0);
                }
            }

            return collapseDuplicates(allRows, allWarnings, totalSkipped, exhaustive);
        }

        private record PageParseResult(List<CatalogRow> rows, List<String> warnings, int skippedRows) {}

        private static PageParseResult parsePage(List<PositionedTextLine> lines,
                                                  List<ImageCandidate> images,
                                                  boolean exhaustive) {
            return parsePage(lines, images, exhaustive, null, null, null);
        }

        private static PageParseResult parsePage(List<PositionedTextLine> lines,
                                                  List<ImageCandidate> images,
                                                  boolean exhaustive,
                                                  PDDocument document,
                                                  PDFRenderer sharedRenderer,
                                                  Map<Integer, BufferedImage> pageCanvasCache) {
            if (isBrochureOrPrefacePage(lines)) {
                return new PageParseResult(List.of(), List.of(), 0);
            }
            List<PositionedProduct> products = new ArrayList<>();
            List<PositionedPrice> prices = new ArrayList<>();
            List<PositionedPrice> mappedRupeePrices = new ArrayList<>();
            List<PositionedMrpPrice> mrpPrices = findMrpPrices(lines);
            List<PositionedPrice> malformedPrices = new ArrayList<>();
            List<PositionedTextLine> possibleNameContinuations = new ArrayList<>();
            List<PositionedTextLine> compatibilityNotes = new ArrayList<>();
            Set<PositionedTextLine> compatibilityLineSet = exhaustive ? identifyCompatibilityLines(lines) : Set.of();
            List<String> warnings = new ArrayList<>();
            int skippedRows = 0;

            for (PositionedTextLine line : lines) {
                String text = normalizeCatalogText(line.text());
                if (text.isBlank()) {
                    continue;
                }
                if (exhaustive && compatibilityLineSet.contains(line)) {
                    compatibilityNotes.add(line);
                    continue;
                }
                if (isMrpLabel(text) || (exhaustive && isHeaderOrNoise(text))) {
                    continue;
                }
                Matcher mappedRupee = MAPPED_RUPEE_PRICE.matcher(text);
                if (mappedRupee.matches()) {
                    BigDecimal amount = new BigDecimal(mappedRupee.group(1).replace(",", ""));
                    mappedRupeePrices.add(new PositionedPrice(line.pageNumber(), line.y(),
                            line.startX(), line.endX(), amount, text));
                    continue;
                }

                if (text.matches("(?i)^\\s*(?:MRP|PRICE|RATE)?\\s*(?:Rs\\.?|INR|[₹$€£t]|['’]\\s*\\(?)?\\s*[\\d,]+(?:\\.\\d{1,2})?\\s*$")) {
                    List<MatchResult> priceTokens = findMatches(PRICE_TOKEN, text);
                    if (priceTokens.isEmpty()) {
                        String numOnly = text.replaceAll("[^0-9.]", "");
                        if (!numOnly.isBlank()) {
                            try {
                                prices.add(new PositionedPrice(line.pageNumber(), line.y(),
                                        line.startX(), line.endX(), new BigDecimal(numOnly), text));
                            } catch (Exception ignored) { }
                        }
                    } else {
                        for (MatchResult token : priceTokens) {
                            try {
                                BigDecimal value = new BigDecimal(token.group(1).replace(",", "").replaceAll("\\s+", ""));
                                if (value.signum() > 0) {
                                    prices.add(new PositionedPrice(line.pageNumber(), line.y(),
                                            line.startX(), line.endX(), value, text));
                                }
                            } catch (Exception ignored) { }
                        }
                    }
                    continue;
                }

                List<MatchResult> markers = findMatches(PRICE_MARKER_ONLY, text);
                List<MatchResult> priceTokens = findMatches(PRICE_TOKEN, text);
                if (markers.size() > 1 || priceTokens.size() > 1) {
                    if (!exhaustive) {
                        warnings.add(skippedRowWarning(line.pageNumber(), text,
                                "multiple price candidates were found in one visual cell"));
                        skippedRows++;
                        continue;
                    }
                    malformedPrices.add(new PositionedPrice(line.pageNumber(), line.y(),
                            line.startX(), line.endX(), null, text));
                }
                if (markers.size() > priceTokens.size()) {
                    if (!exhaustive) {
                        warnings.add(skippedRowWarning(line.pageNumber(), text,
                                "the price was malformed"));
                        skippedRows++;
                        continue;
                    }
                    malformedPrices.add(new PositionedPrice(line.pageNumber(), line.y(),
                            line.startX(), line.endX(), null, text));
                }
                if (priceTokens.isEmpty() && isExplanatoryText(text)) {
                    continue;
                }
                if (exhaustive && text.length() > 140 && priceTokens.isEmpty()) {
                    continue;
                }
                ParsedCatalogText parsedText = extractLabeledFields(text);
                if (parsedText.productText().isBlank()) {
                    if (exhaustive && !products.isEmpty()) {
                        int lastIdx = products.size() - 1;
                        PositionedProduct last = products.get(lastIdx);
                        if (last.pageNumber() == line.pageNumber() && Math.abs(line.y() - last.y()) <= 35) {
                            CatalogAttributes merged = mergeAttributes(last.fields(), parsedText.fields());
                            products.set(lastIdx, new PositionedProduct(last.pageNumber(), last.y(),
                                    last.startX(), last.endX(), last.sku(), last.name(), last.raw() + " " + text, merged));
                        }
                    }
                    continue;
                }
                List<String> skuCandidates = findSkuCandidates(parsedText.productText(), exhaustive);
                ProductText product = parseProductText(parsedText.productText(), markers, parsedText.fields(), exhaustive);
                if (product != null) {
                    if (!exhaustive && parsedText.ambiguous()) {
                        warnings.add(skippedRowWarning(line.pageNumber(), text,
                                "one or more labeled product fields had conflicting values"));
                        skippedRows++;
                        continue;
                    }
                    if (!exhaustive && !findSkuCandidates(product.name().replaceAll("\\([^)]*\\)", " "), false).isEmpty()) {
                        warnings.add(skippedRowWarning(line.pageNumber(), text,
                                "multiple SKU candidates were present in one visual cell"));
                        skippedRows++;
                        continue;
                    }
                    products.add(new PositionedProduct(line.pageNumber(), line.y(),
                            line.startX(), line.endX(), product.sku(), product.name(), text,
                            product.fields()));
                } else if (exhaustive && (!skuCandidates.isEmpty() || parsedText.fields().itemCode() != null || parsedText.fields().hsnCode() != null)) {
                    String fallbackSku = !skuCandidates.isEmpty() ? skuCandidates.get(0)
                            : (parsedText.fields().itemCode() != null ? parsedText.fields().itemCode() : parsedText.fields().hsnCode());
                    String fallbackName = cleanFallbackName(parsedText.productText(), fallbackSku);
                    products.add(new PositionedProduct(line.pageNumber(), line.y(),
                            line.startX(), line.endX(), fallbackSku, fallbackName, text,
                            parsedText.fields()));
                } else if (!exhaustive && hasSeparatedProductName(text, skuCandidates)) {
                    warnings.add(skippedRowWarning(line.pageNumber(), text,
                            "its SKU and product name could not be separated"));
                    skippedRows++;
                } else if (markers.isEmpty() && priceTokens.isEmpty()
                        && !isPriceOnly(text) && !isDimensionOrNoiseSku(text)
                        && !isPureDimensionLine(text) && !isCompatibilityText(text)
                        && !isHeaderOrNoise(text) && !text.matches("^[\\d.,/\\-\\s₹$€£RsINR]+$")) {
                    possibleNameContinuations.add(line);
                }

                for (MatchResult token : priceTokens) {
                    try {
                        BigDecimal value = new BigDecimal(token.group(1).replace(",", "").replaceAll("\\s+", ""));
                        if (value.signum() > 0) {
                            prices.add(new PositionedPrice(line.pageNumber(), line.y(),
                                    line.startX(), line.endX(), value, text));
                        } else {
                            malformedPrices.add(new PositionedPrice(line.pageNumber(), line.y(),
                                    line.startX(), line.endX(), null, text));
                        }
                    } catch (NumberFormatException exception) {
                        malformedPrices.add(new PositionedPrice(line.pageNumber(), line.y(),
                                line.startX(), line.endX(), null, text));
                    }
                }
            }

            if (exhaustive) {
                products = attachProductHeadings(products, lines);
            }
            products = attachWrappedNames(products, possibleNameContinuations);
            if (exhaustive) {
                products = propagateSiblingFamilyNames(products);
                products = attachCardMetadata(products, lines, compatibilityNotes);
            }
            addPositionallySupportedRupeePrices(products, mappedRupeePrices, prices);
            Map<Integer, PositionedPrice> assignedPrices = assignPrices(products, prices);
            assignMrpPrices(products, mrpPrices, assignedPrices, prices, malformedPrices, exhaustive);

            Map<Integer, ImageCandidate> assignedImages = assignImagesToProducts(products, images);

            if (exhaustive && document != null && sharedRenderer != null && pageCanvasCache != null) {
                final double renderDpi = 96.0;
                final double ptToPx = renderDpi / 72.0;
                List<Rectangle> pageTextMasksPx = new ArrayList<>(lines.size());
                for (PositionedTextLine tl : lines) {
                    int rx = Math.max(0, (int) Math.floor((tl.startX() - 2.0) * ptToPx));
                    int ry = Math.max(0, (int) Math.floor((tl.y() - 10.0) * ptToPx));
                    int rw = Math.max(4, (int) Math.ceil((tl.endX() - tl.startX() + 4.0) * ptToPx));
                    int rh = Math.max(10, (int) Math.ceil(13.0 * ptToPx));
                    pageTextMasksPx.add(new Rectangle(rx, ry, rw, rh));
                }
                for (int pIdx = 0; pIdx < products.size(); pIdx++) {
                    if (assignedImages.containsKey(pIdx)) continue;
                    PositionedProduct product = products.get(pIdx);
                    int pageNo = product.pageNumber();
                    PDPage pdPage = (pageNo >= 1 && pageNo <= document.getNumberOfPages())
                            ? document.getPage(pageNo - 1) : null;
                    org.apache.pdfbox.pdmodel.common.PDRectangle cropArea = pdPage != null
                            ? (pdPage.getCropBox() != null ? pdPage.getCropBox() : pdPage.getMediaBox())
                            : null;
                    double pageW = cropArea != null ? cropArea.getWidth() : 595.0;
                    double pageH = cropArea != null ? cropArea.getHeight() : 842.0;

                    FallbackCropRegion region = computeFallbackCropRegion(
                            pIdx, products, assignedPrices, pageW, pageH);
                    if (region == null || region.primaryRect() == null) {
                        continue;
                    }

                    Rectangle primaryPx = scaleRect(region.primaryRect(), ptToPx);
                    Rectangle secondaryPx = region.secondaryRect() != null
                            ? scaleRect(region.secondaryRect(), ptToPx) : null;

                    Supplier<BufferedImage> canvasSupplier = () -> pageCanvasCache.computeIfAbsent(pageNo, p -> {
                        try {
                            synchronized (sharedRenderer) {
                                return sharedRenderer.renderImageWithDPI(p - 1, (float) renderDpi);
                            }
                        } catch (Throwable t) {
                            return null;
                        }
                    });

                    Rectangle ptBounds = region.primaryRect();
                    ImageCandidate croppedCandidate = new ImageCandidate(
                            pageNo, ptBounds.x, ptBounds.y, ptBounds.width, ptBounds.height,
                            canvasSupplier, primaryPx, secondaryPx, pageCanvasCache, pageTextMasksPx);
                    assignedImages.put(pIdx, croppedCandidate);
                }
            }

            List<CatalogRow> rows = new ArrayList<>();
            for (int index = 0; index < products.size(); index++) {
                PositionedProduct product = products.get(index);
                PositionedPrice price = assignedPrices.get(index);
                if (price == null || price.value() == null || price.value().signum() <= 0) {
                    PositionedPrice malformed = nearestPrice(product, malformedPrices, 25, 55);
                    if (exhaustive) {
                        if (malformed != null) {
                            warnings.add(skippedRowWarning(product.pageNumber(), product.raw(), "the associated price was malformed"));
                        }
                        skippedRows++;
                        continue;
                    } else {
                        String reason = malformed == null
                                ? "no unambiguous price was found in the same row or aligned cell"
                                : "the associated price was malformed";
                        warnings.add(skippedRowWarning(product.pageNumber(), product.raw(), reason));
                        skippedRows++;
                        continue;
                    }
                }
                ImageCandidate candidate = assignedImages.get(index);
                byte[] imgBytes = (candidate != null && candidate.preloadedBytes() != null) ? candidate.preloadedBytes() : null;
                String safeName = cleanProductDisplayName(product.name());
                BigDecimal safeMrp = price.value();

                ExtractedDetails details = extractDetails(safeName, product.raw());
                String finalName = details.cleanName().equals("--") ? safeName : details.cleanName();
                if (isUnusableNameFragment(finalName)) {
                    finalName = "--";
                }
                String finalSize = details.size();
                String finalDesc = details.description();
                String resolvedCategory = resolveProductCategory(lines, product.y(), finalName, product.raw());
                String finalColor = exhaustive ? extractFinishColor(lines, product.y(), finalName, product.raw()) : null;

                rows.add(new CatalogRow(product.sku().toUpperCase(Locale.ROOT), finalName,
                        safeMrp, product.pageNumber(), resolvedCategory, finalSize, finalDesc,
                        product.fields().hsnCode(), product.fields().material(), product.fields().materialCode(), product.fields().itemCode(), finalColor, imgBytes, candidate));
            }

            return new PageParseResult(rows, warnings, skippedRows);
        }

        private static String cleanFallbackName(String text, String sku) {
            if (isCompatibilityText(text)) {
                return "--";
            }
            String cleaned = text.replace(sku, "")
                    .replaceAll("(?i)\\b(?:HSN|MATERIAL|CODE|MRP|PRICE)\\b.*", "")
                    .replaceAll("(?i)\\(?\\s*Compatible\\s+with\\b.*", "")
                    .replaceAll("\\s+", " ").trim();
            cleaned = stripOuterNoise(cleaned);
            String withoutTrailingPrice = cleaned.replaceAll("(?i)\\s*(?:Rs\\.?|INR|[₹<$€£?]|t)?\\s*[\\d,]+(?:\\.\\d{1,2})?\\s*$", "").trim();
            withoutTrailingPrice = cleanProductDisplayName(withoutTrailingPrice);
            if (isUnusableNameFragment(withoutTrailingPrice)
                    || withoutTrailingPrice.toLowerCase(Locale.ROOT).startsWith("dimensions")
                    || isPureDimensionLine(withoutTrailingPrice)) {
                return "--";
            }
            return limit(withoutTrailingPrice, 200);
        }

        private static boolean isPriceOnly(String value) {
            if (value == null || value.isBlank() || value.equals("--")) {
                return true;
            }
            String stripped = value.replaceAll("(?i)(?:Rs\\.?|INR|[₹<$€£?]|t|['’]\\s*\\(?)", "")
                    .replaceAll("[\\d.,/\\-\\s]", "").trim();
            return stripped.isEmpty();
        }

        private static boolean isHeaderOrNoise(String text) {
            if (text == null || text.isBlank()) return true;
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains("catalog") || lower.contains("catalogue")
                    || lower.contains("price list") || lower.contains("price table")
                    || lower.contains("collection")
                    || lower.matches("(?i)^\\s*(item(?:\\s*code)?|sku|product\\s*description|description|hsn(?:\\s*code)?|mrp|price|rate|rate\\s*chart|sr\\.?\\s*no\\.?|s\\.?no\\.?)(?:\\s*[/|-]\\s*(item(?:\\s*code)?|sku|description|hsn|mrp|price))?\\s*$")) {
                return true;
            }
            // Dimension strings like "(230, 220, 210, 200, 190, 180 mm)" or "500 x 345 x 350 mm"
            if (text.matches("(?i)^\\(?\\s*\\d+(?:\\s*[,/xX]\\s*\\d+)+\\s*(?:mm|cm|inch|mtr)?\\s*\\)?$")) {
                return true;
            }
            if (lower.matches("^\\s*dimensions?\\s*[:#]?\\s*.*$")) {
                return true;
            }
            // Contact, dealer, address, customer care noise
            if (lower.contains("tel:") || lower.contains("mob:") || lower.contains("mobile:")
                    || lower.contains("e-mail") || lower.contains("email") || lower.contains("toll free")
                    || lower.contains("customer care") || lower.contains("experience center")
                    || lower.contains("service center") || lower.contains("corporate office")
                    || lower.contains("registered office") || lower.contains("head office")
                    || lower.contains("branch office") || lower.contains("www.")
                    || lower.contains(".com") || text.contains("@")) {
                return true;
            }
            return false;
        }

        private static final Set<String> BLACKLISTED_SKUS = Set.of(
                "HIGH-QUALITY", "EVOLVE-WHERE", "INLET/OUTLET", "3-IN-1", "2-IN-1", "POP-UP",
                "POP-UP/CLICK-CLACK", "HALF/FULL", "HOT/COLD", "TAXES/", "BRASSTHREADED",
                "STD.PKG", "BOX.QTY", "PART.NO", "PARTNO", "PRICE/PC", "RATE/PC",
                "WALL-HUNG", "TABLE-TOP", "ONE-PIECE", "SINGLE-LEVER", "CONCEALED",
                "EXPOSED", "QUARTER-TURN", "HALF-TURN", "OVERHEAD", "HAND-SHOWER",
                "RAIN-SHOWER", "HEALTH-FAUCET", "BOTTLE-TRAP", "ANGLE-COCK",
                "PILLAR-COCK", "BIB-COCK", "SINK-COCK", "SWIVEL-SPOUT"
        );

        private static boolean isDimensionOrNoiseSku(String token) {
            if (token == null || token.isBlank()) return true;
            String rawTrimmed = token.trim().replaceAll("[#*]+$", "");
            if (rawTrimmed.isBlank()
                    || rawTrimmed.startsWith("-") || rawTrimmed.endsWith("-")
                    || rawTrimmed.startsWith(".") || rawTrimmed.endsWith(".")
                    || rawTrimmed.startsWith("/") || rawTrimmed.endsWith("/")) {
                return true;
            }
            String upper = rawTrimmed.toUpperCase(Locale.ROOT);
            if (BLACKLISTED_SKUS.contains(upper)) {
                return true;
            }
            if (upper.matches("^\\d+-IN-\\d+$")) {
                return true;
            }
            if (upper.matches("^\\d+\\.\\d+$")) {
                return true;
            }
            // Year ranges like 2006-2008, 2022-2023, 2024-25
            if (upper.matches("^(?:19|20)\\d{2}[-–/](?:19|20)?\\d{2}$")) {
                return true;
            }
            // Units and dimension ranges: 45MM, 180-230MM, RBD-180MM, etc.
            if (upper.matches("^\\d+(?:\\.\\d+)?\\s*(?:MM|CM|MTR|MT|INCH|INCHES|LTR|LTS|LITRE|LITRES|GM|KG|PCS|PC)$")
                    || upper.matches("^(?:[A-Z]{2,6}-)?\\d+(?:-\\d+)+(?:MM|CM|MTR|IN)?$")) {
                return true;
            }
            // Compound dimensions: 680X365X760MM, 545X350X390MM, X16, 3/6, etc.
            if (upper.matches("^(?:X\\d+|\\d+(?:\\.\\d+)?\\s*[Xx*].*)$")) {
                return true;
            }
            if (upper.matches("^\\d+/\\d+$")) {
                return true;
            }
            // Bare 1-5 digit numbers: 15, 20, 25, 360, 500, 3000
            if (upper.matches("^\\d{1,5}$")) {
                return true;
            }
            // 10-digit Indian phone numbers
            if (upper.matches("^[6-9]\\d{9}$")) {
                return true;
            }
            // Hyphenated or slash words with NO digits (e.g. EVOLVE-WHERE, HIGH-QUALITY, STATE-OF-THE-ART)
            if (!upper.matches(".*\\d.*") && upper.matches("^[A-Z]+(?:[-/][A-Z]+)+$")) {
                return true;
            }
            // Pipe standards/schedules/threads, brochure badges, trap/rough-in dimensions, marketing campaign labels, short section tokens
            if (upper.matches("^(?:SDR|SCH)\\d+(?:\\.\\d+)?$")
                    || upper.matches("^M\\d{1,2}$")
                    || upper.matches("^IS\\d{4,5}$")
                    || upper.matches("^ASTM[A-Z0-9-]*$")
                    || upper.matches("^BYWEP-\\d+$")
                    || upper.matches("^(?:RBD|S|P)-?\\d{2,4}(?:/[SP]-?\\d{2,4})?(?:MM)?$")
                    || upper.matches("^\\d+-(?:YEAR|YEARS|YR|INLET|LNLET|WAY|OFFICES)$")
                    || upper.matches("^\\d+OFFICES$")
                    || upper.matches("^(?:LCONS|LN|IN)20\\d{2}$")
                    || upper.matches("^\\d+\\.[A-Z]{1,4}$")
                    || upper.matches("^(?:LNSLIM|INSLIM)\\d*$")
                    || upper.matches("^T\\d{1,2}$")) {
                return true;
            }
            // Common noise labels / words
            if (upper.matches("^(?:E-?MAIL|1ST|2ND|3RD|TOP/?|TIP-TON|2-IN-1|IN1|SS304|SS204|REGAL\\d*|SERIES|COLLECTION|RANGE|CATALOG|CATALOGUE|PAGE|INDEX|SPECIFICATIONS?|WARRANTY)$")) {
                return true;
            }
            return false;
        }

        private static CatalogAttributes mergeAttributes(CatalogAttributes a, CatalogAttributes b) {
            String hsn = (b.hsnCode() != null && !b.hsnCode().isBlank()) ? b.hsnCode() : a.hsnCode();
            String mat = (b.material() != null && !b.material().isBlank()) ? b.material() : a.material();
            String matCode = (b.materialCode() != null && !b.materialCode().isBlank()) ? b.materialCode() : a.materialCode();
            String itemCode = (b.itemCode() != null && !b.itemCode().isBlank()) ? b.itemCode() : a.itemCode();
            return new CatalogAttributes(hsn, mat, matCode, itemCode);
        }

        private record FallbackCropRegion(Rectangle primaryRect, Rectangle secondaryRect) { }

        private static Rectangle scaleRect(Rectangle r, double scale) {
            return new Rectangle(
                    (int) Math.max(0, Math.floor(r.x * scale)),
                    (int) Math.max(0, Math.floor(r.y * scale)),
                    (int) Math.max(1, Math.ceil(r.width * scale)),
                    (int) Math.max(1, Math.ceil(r.height * scale)));
        }

        static FallbackCropRegion computeFallbackCropRegion(int pIdx,
                                                            List<PositionedProduct> products,
                                                            Map<Integer, PositionedPrice> assignedPrices,
                                                            double pageWidth,
                                                            double pageHeight) {
            PositionedProduct product = products.get(pIdx);
            double headerFloor = Math.min(72.0, pageHeight * 0.10);
            double footerCeiling = pageHeight - Math.min(48.0, pageHeight * 0.07);

            double colLeft = Math.max(8.0, Math.min(20.0, product.startX() - 120.0));
            double colRight = pageWidth - 14.0;
            for (PositionedProduct other : products) {
                if (other.pageNumber() != product.pageNumber()) continue;
                if (other.endX() < product.startX() - 45.0) {
                    colLeft = Math.max(colLeft, other.endX() + 6.0);
                }
                if (other.startX() > product.endX() + 45.0) {
                    colRight = Math.min(colRight, Math.max(product.endX() + 8.0, other.startX() - 110.0));
                }
            }
            if (colRight <= colLeft + 40.0) {
                colRight = Math.min(pageWidth - 12.0, Math.max(product.endX() + 12.0, colLeft + 140.0));
            }

            double prevBottom = headerFloor;
            double nextTop = footerCeiling;
            double groupMinY = product.y();
            double groupMaxPriceY = product.y() + 115.0;
            PositionedPrice ownPrice = assignedPrices != null ? assignedPrices.get(pIdx) : null;
            if (ownPrice != null && ownPrice.y() >= product.y() && ownPrice.y() - product.y() <= 145.0) {
                groupMaxPriceY = ownPrice.y() + 10.0;
            }

            List<Integer> sameColIndices = new ArrayList<>();
            for (int otherIdx = 0; otherIdx < products.size(); otherIdx++) {
                PositionedProduct other = products.get(otherIdx);
                if (other.pageNumber() != product.pageNumber()) continue;
                if (other.endX() >= colLeft - 10.0 && other.startX() <= colRight + 10.0) {
                    sameColIndices.add(otherIdx);
                }
            }
            sameColIndices.sort(java.util.Comparator.comparingDouble(idx -> products.get(idx).y()));

            int posInCol = sameColIndices.indexOf(pIdx);
            if (posInCol >= 0) {
                // Walk upward while consecutive rows belong to the same stacked multi-SKU card (< 85pt vertical gap)
                int topIdx = posInCol;
                while (topIdx > 0) {
                    PositionedProduct upper = products.get(sameColIndices.get(topIdx - 1));
                    PositionedProduct curr = products.get(sameColIndices.get(topIdx));
                    if (curr.y() - upper.y() < 85.0) {
                        topIdx--;
                    } else {
                        break;
                    }
                }
                groupMinY = products.get(sameColIndices.get(topIdx)).y();
                if (topIdx > 0) {
                    int aboveCardIdx = sameColIndices.get(topIdx - 1);
                    PositionedProduct aboveCard = products.get(aboveCardIdx);
                    double candBottom = aboveCard.y() + 8.0;
                    PositionedPrice abovePrice = assignedPrices != null ? assignedPrices.get(aboveCardIdx) : null;
                    if (abovePrice != null && abovePrice.y() > aboveCard.y() && abovePrice.y() < groupMinY - 16.0) {
                        candBottom = Math.max(candBottom, abovePrice.y() + 6.0);
                    }
                    prevBottom = Math.max(prevBottom, candBottom);
                }

                // Walk downward while consecutive rows belong to the same stacked multi-SKU card (< 85pt vertical gap)
                int bottomIdx = posInCol;
                while (bottomIdx + 1 < sameColIndices.size()) {
                    PositionedProduct curr = products.get(sameColIndices.get(bottomIdx));
                    PositionedProduct lower = products.get(sameColIndices.get(bottomIdx + 1));
                    if (lower.y() - curr.y() < 85.0) {
                        bottomIdx++;
                        PositionedPrice lowerPrice = assignedPrices != null ? assignedPrices.get(sameColIndices.get(bottomIdx)) : null;
                        if (lowerPrice != null && lowerPrice.y() >= lower.y() && lowerPrice.y() - lower.y() <= 145.0) {
                            groupMaxPriceY = Math.max(groupMaxPriceY, lowerPrice.y() + 10.0);
                        } else {
                            groupMaxPriceY = Math.max(groupMaxPriceY, lower.y() + 85.0);
                        }
                    } else {
                        break;
                    }
                }
                if (bottomIdx + 1 < sameColIndices.size()) {
                    PositionedProduct nextCard = products.get(sameColIndices.get(bottomIdx + 1));
                    nextTop = Math.min(nextTop, nextCard.y() - 24.0);
                }
            }

            Rectangle leftOfSku = null;
            if (product.startX() - colLeft >= 52.0) {
                double rx1 = colLeft;
                double rx2 = Math.max(rx1 + 44.0, product.startX() - 6.0);
                double ry1 = Math.max(prevBottom + 6.0, groupMinY - 26.0);
                double ry2 = Math.min(nextTop, groupMaxPriceY);
                if (rx2 - rx1 >= 36.0 && ry2 - ry1 >= 36.0) {
                    leftOfSku = new Rectangle(
                            (int) Math.floor(rx1),
                            (int) Math.floor(ry1),
                            (int) Math.ceil(rx2 - rx1),
                            (int) Math.ceil(ry2 - ry1));
                }
            }

            Rectangle aboveSku = null;
            double ax1 = colLeft;
            double ax2 = Math.max(ax1 + 80.0, Math.min(colRight, Math.max(product.endX() + 24.0, colLeft + 150.0)));
            double ay1 = Math.max(prevBottom + 6.0, product.y() - 190.0);
            double ay2 = Math.max(ay1 + 36.0, product.y() - 14.0);
            if (ax2 - ax1 >= 40.0 && ay2 - ay1 >= 36.0) {
                aboveSku = new Rectangle(
                        (int) Math.floor(ax1),
                        (int) Math.floor(ay1),
                        (int) Math.ceil(ax2 - ax1),
                        (int) Math.ceil(ay2 - ay1));
            }

            if (leftOfSku != null) {
                return new FallbackCropRegion(leftOfSku, aboveSku);
            }
            return aboveSku != null ? new FallbackCropRegion(aboveSku, null) : null;
        }

        static Map<Integer, ImageCandidate> assignImagesToProducts(
                List<PositionedProduct> products, List<ImageCandidate> images) {
            Map<Integer, ImageCandidate> assigned = new HashMap<>();
            if (images == null || images.isEmpty() || products.isEmpty()) {
                return assigned;
            }
            Map<Integer, List<ImageCandidate>> imagesByPage = new HashMap<>();
            for (ImageCandidate img : images) {
                imagesByPage.computeIfAbsent(img.pageNumber(), k -> new ArrayList<>()).add(img);
            }

            record SpatialPair(int productIndex, ImageCandidate image, double score) { }
            List<SpatialPair> candidates = new ArrayList<>();

            for (int pIdx = 0; pIdx < products.size(); pIdx++) {
                PositionedProduct product = products.get(pIdx);
                List<ImageCandidate> pageImages = imagesByPage.get(product.pageNumber());
                if (pageImages == null || pageImages.isEmpty()) continue;

                double prodCenterX = (product.startX() + product.endX()) / 2.0;
                for (ImageCandidate img : pageImages) {
                    double imgRight = img.x() + img.width();
                    double imgBottom = img.y() + img.height();
                    double centerDx = Math.abs(prodCenterX - img.centerX());

                    // Strongly enforce column boundaries on multi-column catalogue pages
                    if (centerDx > 210.0) {
                        continue;
                    }

                    double horizGap = horizontalDistance(img.x(), imgRight, product.startX(), product.endX());
                    boolean isLeftOfCard = img.centerX() <= product.startX() + 14.0
                            && (product.startX() - imgRight) <= 175.0
                            && img.y() <= product.y() + 40.0
                            && imgBottom >= product.y() - 95.0;
                    boolean isAboveCard = img.centerY() <= product.y() + 8.0
                            && (product.y() - imgBottom) <= 155.0
                            && (horizGap <= 95.0 || centerDx <= 115.0);
                    boolean isAlignedRight = !isLeftOfCard && !isAboveCard
                            && Math.abs(img.centerY() - product.y()) <= 45.0
                            && horizGap <= 100.0;

                    if (!isLeftOfCard && !isAboveCard && !isAlignedRight) {
                        continue; // Reject images strictly below row or across column dividers
                    }

                    double score;
                    if (isLeftOfCard) {
                        double gapLeft = Math.max(0.0, product.startX() - imgRight);
                        score = gapLeft * 0.6 + Math.abs(img.centerY() - (product.y() + 15.0)) * 1.1;
                    } else if (isAboveCard) {
                        double gapAbove = Math.max(0.0, product.y() - imgBottom);
                        score = gapAbove * 0.8 + horizGap * 1.4;
                    } else {
                        score = 75.0 + Math.abs(img.centerY() - product.y()) * 1.3 + horizGap * 1.5;
                    }

                    if (centerDx > 160.0) {
                        score += 180.0;
                    }
                    candidates.add(new SpatialPair(pIdx, img, score));
                }
            }

            candidates.sort(java.util.Comparator.comparingDouble(SpatialPair::score));
            Set<ImageCandidate> usedImages = new HashSet<>();
            for (SpatialPair pair : candidates) {
                if (assigned.containsKey(pair.productIndex()) || usedImages.contains(pair.image())) {
                    continue;
                }
                assigned.put(pair.productIndex(), pair.image());
                usedImages.add(pair.image());
            }

            // Pass 2: Share an assigned photo ONLY within the same product family / stacked card group
            for (int pIdx = 0; pIdx < products.size(); pIdx++) {
                if (assigned.containsKey(pIdx)) continue;
                PositionedProduct p = products.get(pIdx);
                ImageCandidate inherited = null;
                double minDist = Double.MAX_VALUE;
                for (int priorIdx = 0; priorIdx < products.size(); priorIdx++) {
                    if (priorIdx == pIdx || !assigned.containsKey(priorIdx)) continue;
                    PositionedProduct prior = products.get(priorIdx);
                    if (!isSameProductFamilyGroup(prior, p)) continue;
                    double dist = Math.abs(p.y() - prior.y()) + Math.abs(prior.startX() - p.startX()) * 0.5;
                    if (dist < minDist) {
                        minDist = dist;
                        inherited = assigned.get(priorIdx);
                    }
                }
                if (inherited != null) {
                    assigned.put(pIdx, inherited);
                }
            }

            return assigned;
        }

        private static boolean isSameProductFamilyGroup(PositionedProduct a, PositionedProduct b) {
            if (a.pageNumber() != b.pageNumber()) {
                return false;
            }
            double centerA = (a.startX() + a.endX()) / 2.0;
            double centerB = (b.startX() + b.endX()) / 2.0;
            if (Math.abs(a.startX() - b.startX()) > 55.0 || Math.abs(centerA - centerB) > 95.0) {
                return false;
            }
            double dy = Math.abs(a.y() - b.y());
            if (dy > 95.0) {
                return false;
            }
            if (hasText(a.name()) && hasText(b.name())) {
                if (a.name().equalsIgnoreCase(b.name())) {
                    return true;
                }
                String[] wordsA = a.name().toLowerCase(Locale.ROOT).trim().split("\\s+");
                String[] wordsB = b.name().toLowerCase(Locale.ROOT).trim().split("\\s+");
                return wordsA.length >= 2 && wordsB.length >= 2
                        && wordsA[0].equals(wordsB[0]) && wordsA[1].equals(wordsB[1]);
            }
            // Stacked sub-item directly under a parent card with no conflicting title
            return b.y() > a.y() && b.y() - a.y() <= 75.0 && !hasText(b.name());
        }

        static String resolveProductCategory(List<PositionedTextLine> pageLines,
                                             double productY,
                                             String productName,
                                             String rawText) {
            List<PositionedTextLine> aboveHeaders = new ArrayList<>();
            if (pageLines != null) {
                for (PositionedTextLine line : pageLines) {
                    if (line.y() > productY + 2.0) continue;
                    String t = normalizeCatalogText(line.text())
                            .replaceAll("(?i)\\b(?:Parryware|always[-\\s.]*in[-\\s.]*fashion)\\b.*", "")
                            .replaceAll("^[\\-*=~#\\s]+|[\\-*=~#\\s]+$", "")
                            .trim();
                    if (t.length() < 4 || t.length() > 80) continue;
                    if (isHeaderOrNoise(t) || isPriceOnly(t) || containsCurrencyAmount(t)) continue;
                    if (!findSkuCandidates(t, true).isEmpty()) continue;

                    String upper = t.toUpperCase(Locale.ROOT);
                    boolean isTopBanner = line.y() <= 92.0;
                    boolean isSectionBreak = line.y() < productY - 8.0
                            && (upper.equals(t) || upper.contains("COLLECTION")
                            || upper.contains("WALL HUNG") || upper.contains("ONE PIECE")
                            || upper.contains("FLOOR MOUNTED") || upper.contains("BASIN")
                            || upper.contains("SHOWER") || upper.contains("DIVERTER")
                            || upper.contains("MIXER") || upper.contains("FAUCET")
                            || upper.contains("CISTERN") || upper.contains("SEAT COVER")
                            || upper.contains("VANITY") || upper.contains("WATER HEATER")
                            || upper.contains("KITCHEN SINK") || upper.contains("ACCESSORIES")
                            || upper.contains("PLUMBING SYSTEM"));
                    if (isTopBanner || isSectionBreak) {
                        aboveHeaders.add(new PositionedTextLine(line.pageNumber(), line.y(), line.startX(), line.endX(), t));
                    }
                }
            }
            // Prefer nearest section header above productY, falling back up to top banner
            aboveHeaders.sort((a, b) -> Double.compare(b.y(), a.y()));
            for (PositionedTextLine hdr : aboveHeaders) {
                String classified = classifyGenericCategory(hdr.text(), productName, rawText);
                if (classified != null) {
                    return classified;
                }
            }
            String fromItem = classifyGenericCategory("", productName, rawText);
            return fromItem;
        }

        private static void addPositionallySupportedRupeePrices(
                List<PositionedProduct> products,
                List<PositionedPrice> mappedPrices,
                List<PositionedPrice> prices) {
            for (PositionedPrice mappedPrice : mappedPrices) {
                List<PositionedProduct> matchingProducts = products.stream()
                        .filter(product -> product.pageNumber() == mappedPrice.pageNumber()
                                && Math.abs(product.y() - mappedPrice.y()) <= 2.5
                                && horizontalDistance(product, mappedPrice) <= 40)
                        .toList();
                if (matchingProducts.size() == 1) {
                    prices.add(mappedPrice);
                }
            }
        }

        private static List<PositionedMrpPrice> findMrpPrices(List<PositionedTextLine> lines) {
            List<PositionedTextLine> headers = lines.stream()
                    .filter(line -> isMrpLabel(normalizeCatalogText(line.text())))
                    .sorted(java.util.Comparator.comparingInt(PositionedTextLine::pageNumber)
                            .thenComparingDouble(PositionedTextLine::y)
                            .thenComparingDouble(PositionedTextLine::startX))
                    .toList();
            List<PositionedMrpPrice> result = new ArrayList<>();
            for (PositionedTextLine header : headers) {
                List<PositionedTextLine> nextHeaders = headers.stream()
                        .filter(other -> other.pageNumber() == header.pageNumber()
                                && other.y() > header.y()
                                && Math.abs(other.startX() - header.startX()) <= 45)
                        .toList();
                double endY = nextHeaders.stream().mapToDouble(PositionedTextLine::y)
                        .min().orElse(header.y() + 55);
                List<PositionedTextLine> values = lines.stream()
                        .filter(line -> line.pageNumber() == header.pageNumber()
                                && line.y() > header.y() && line.y() < endY
                                && line.y() - header.y() <= 55
                                && Math.abs(line.startX() - header.startX()) <= 45
                                && line.text().matches("\\d{1,3}(?:,\\d{3})*\\.\\d{2}"))
                        .toList();
                if (values.size() != 1) {
                    continue;
                }
                PositionedTextLine value = values.get(0);
                try {
                    BigDecimal amount = new BigDecimal(value.text().replace(",", ""));
                    if (amount.signum() > 0) {
                        result.add(new PositionedMrpPrice(header.pageNumber(), header.y(),
                                header.startX(), amount, value.text()));
                    }
                } catch (Exception ignored) { }
            }
            return result;
        }

        private static void assignMrpPrices(List<PositionedProduct> products,
                                            List<PositionedMrpPrice> mrpPrices,
                                            Map<Integer, PositionedPrice> assignedPrices,
                                            List<PositionedPrice> prices,
                                            List<PositionedPrice> malformedPrices,
                                            boolean exhaustive) {
            Set<Integer> usedProducts = new HashSet<>(assignedPrices.keySet());
            for (PositionedMrpPrice mrpPrice : mrpPrices) {
                int bestProduct = -1;
                double bestScore = Double.MAX_VALUE;
                boolean tied = false;
                for (int index = 0; index < products.size(); index++) {
                    if (usedProducts.contains(index)) {
                        continue;
                    }
                    PositionedProduct product = products.get(index);
                    double verticalDistance = mrpPrice.headerY() - product.y();
                    double horizontalDistance = horizontalDistance(product.startX(), product.endX(),
                            mrpPrice.headerX(), mrpPrice.headerX());
                    if (product.pageNumber() != mrpPrice.pageNumber()
                            || verticalDistance < 0 || verticalDistance > 45
                            || horizontalDistance > 150) {
                        continue;
                    }
                    double score = verticalDistance * 2 + horizontalDistance;
                    if (score < bestScore - 0.1) {
                        bestProduct = index;
                        bestScore = score;
                        tied = false;
                    } else if (Math.abs(score - bestScore) <= 0.1) {
                        tied = true;
                    }
                }
                if (bestProduct < 0 || tied) {
                    continue;
                }
                PositionedProduct selected = products.get(bestProduct);
                boolean anotherCellIsCloser = mrpPrices.stream()
                        .filter(other -> other != mrpPrice
                                && other.pageNumber() == selected.pageNumber())
                        .anyMatch(other -> {
                            double selectedDistance = (mrpPrice.headerY() - selected.y()) * 2
                                    + horizontalDistance(selected.startX(), selected.endX(),
                                    mrpPrice.headerX(), mrpPrice.headerX());
                            double otherVertical = other.headerY() - selected.y();
                            double otherDistance = otherVertical * 2 + horizontalDistance(
                                    selected.startX(), selected.endX(), other.headerX(), other.headerX());
                            return otherVertical >= 0 && otherVertical <= 45
                                    && otherDistance < selectedDistance - 0.1;
                        });
                if (!anotherCellIsCloser) {
                    assignedPrices.put(bestProduct, new PositionedPrice(mrpPrice.pageNumber(),
                            mrpPrice.headerY(), mrpPrice.headerX(), mrpPrice.headerX(),
                            mrpPrice.value(), mrpPrice.raw()));
                    usedProducts.add(bestProduct);
                }
            }

            if (exhaustive) {
                Set<Integer> usedPrices = new HashSet<>();
                for (PositionedPrice assigned : assignedPrices.values()) {
                    for (int idx = 0; idx < prices.size(); idx++) {
                        if (prices.get(idx) == assigned) {
                            usedPrices.add(idx);
                        }
                    }
                }
                for (int pIdx = 0; pIdx < products.size(); pIdx++) {
                    if (assignedPrices.containsKey(pIdx)) continue;
                    PositionedProduct p = products.get(pIdx);
                    if (nearestPrice(p, malformedPrices, 25, 55) != null) {
                        continue;
                    }
                    double nextInColY = p.y() + 130.0;
                    for (int otherIdx = 0; otherIdx < products.size(); otherIdx++) {
                        if (otherIdx == pIdx) continue;
                        PositionedProduct other = products.get(otherIdx);
                        if (other.pageNumber() != p.pageNumber()) continue;
                        double hDist = horizontalDistance(p.startX(), p.endX(), other.startX(), other.endX());
                        if (hDist <= 45.0 && other.y() > p.y() + 8.0 && other.y() < nextInColY) {
                            nextInColY = other.y() - 4.0;
                        }
                    }

                    int bestIdx = -1;
                    double bestScore = Double.MAX_VALUE;
                    for (int prIdx = 0; prIdx < prices.size(); prIdx++) {
                        if (usedPrices.contains(prIdx)) continue;
                        PositionedPrice pr = prices.get(prIdx);
                        if (pr.pageNumber() != p.pageNumber()) continue;
                        double dx = horizontalDistance(p.startX(), p.endX(), pr.startX(), pr.endX());
                        double dyDown = pr.y() - p.y();
                        // Prefer prices aligned vertically in the same card column (below SKU, above next card)
                        if (dyDown >= -6.0 && pr.y() <= nextInColY && dyDown <= 125.0 && dx <= 75.0) {
                            double score = dyDown * 1.0 + dx * 2.5;
                            if (score < bestScore) {
                                bestScore = score;
                                bestIdx = prIdx;
                            }
                        }
                    }
                    // Fallback: allow shared-row/slight-above price only within tight card band if no downward price matched
                    if (bestIdx < 0) {
                        for (int prIdx = 0; prIdx < prices.size(); prIdx++) {
                            if (usedPrices.contains(prIdx)) continue;
                            PositionedPrice pr = prices.get(prIdx);
                            if (pr.pageNumber() != p.pageNumber()) continue;
                            double absDy = Math.abs(pr.y() - p.y());
                            double dx = horizontalDistance(p.startX(), p.endX(), pr.startX(), pr.endX());
                            if (absDy <= 45.0 && dx <= 65.0) {
                                double score = absDy * 1.5 + dx * 2.0;
                                if (score < bestScore) {
                                    bestScore = score;
                                    bestIdx = prIdx;
                                }
                            }
                        }
                    }
                    if (bestIdx >= 0) {
                        assignedPrices.put(pIdx, prices.get(bestIdx));
                        usedPrices.add(bestIdx);
                    }
                }
            }
        }

        private static boolean isMrpLabel(String text) {
            return text.matches("(?i)^MRP$");
        }

        static CatalogParseResult parse(List<CatalogPageLine> lines) {
            List<CatalogRow> rows = new ArrayList<>();
            List<String> unsupportedRows = new ArrayList<>();
            int skippedRows = 0;

            for (CatalogPageLine pageLine : lines) {
                for (String rawLine : pageLine.text().split("\\R")) {
                    String line = normalizeCatalogText(rawLine);
                    ParsedCatalogText parsedText = extractLabeledFields(line);
                    Matcher skuTokens = STRICT_SKU_TOKEN.matcher(parsedText.productText());
                    List<String> skuCandidates = new ArrayList<>();
                    while (skuTokens.find()) {
                        String candidate = skuTokens.group();
                        if (candidate.matches("(?i)(?=.*[A-Z])(?=.*\\d)[A-Z0-9-]{4,21}")) {
                            skuCandidates.add(candidate);
                        }
                    }
                    if (skuCandidates.isEmpty()) {
                        continue;
                    }

                    Matcher markers = CURRENCY_MARKER.matcher(parsedText.productText());
                    int markerCount = 0;
                    while (markers.find()) {
                        markerCount++;
                    }
                    Matcher row = SKU_FIRST_ROW.matcher(parsedText.productText());
                    boolean skuFirst = row.matches()
                            && skuCandidates.get(0).equalsIgnoreCase(row.group(1));
                    String sku;
                    String name;
                    String price;
                    if (skuFirst) {
                        sku = row.group(1);
                        name = row.group(2);
                        price = row.group(3);
                    } else {
                        row = NAME_FIRST_ROW.matcher(parsedText.productText());
                        if (!row.matches()) {
                            unsupportedRows.add(skippedRowWarning(pageLine.pageNumber(), line,
                                    "its SKU, name, or currency-marked price could not be associated"));
                            skippedRows++;
                            continue;
                        }
                        name = row.group(1);
                        sku = row.group(2);
                        price = row.group(3);
                    }
                    if (parsedText.ambiguous() || markerCount > 1 || skuCandidates.size() != 1
                            || !skuCandidates.get(0).equalsIgnoreCase(sku) || name.isBlank()
                            || (skuFirst && looksLikeSplitSku(name))
                            || containsCurrencyAmount(name)) {
                        unsupportedRows.add(skippedRowWarning(pageLine.pageNumber(), line,
                                "multiple or ambiguous SKU/price candidates were found"));
                        skippedRows++;
                        continue;
                    }

                    try {
                        BigDecimal mrp = new BigDecimal(price.replace(",", ""));
                        if (mrp.signum() <= 0) {
                            unsupportedRows.add(skippedRowWarning(pageLine.pageNumber(), line,
                                    "the price must be greater than zero"));
                            skippedRows++;
                            continue;
                        }
                        rows.add(new CatalogRow(sku.toUpperCase(Locale.ROOT),
                                normalizeCatalogText(name), mrp, pageLine.pageNumber(),
                                null, null, parsedText.fields().hsnCode(),
                                parsedText.fields().material(), parsedText.fields().materialCode(),
                                parsedText.fields().itemCode()));
                    } catch (NumberFormatException exception) {
                        unsupportedRows.add(skippedRowWarning(pageLine.pageNumber(), line,
                                "the price was malformed"));
                        skippedRows++;
                    }
                }
            }

            return collapseDuplicates(rows, unsupportedRows, skippedRows, false);
        }

        private static ProductText parseProductText(String text, List<MatchResult> markers,
                                                   CatalogAttributes fields, boolean exhaustive) {
            String productText = text;
            if (!markers.isEmpty()) {
                productText = text.substring(0, markers.get(0).start()).trim();
            }

            Matcher row = SPLIT_ALPHA_NUMERIC_SKU.matcher(productText);
            if (row.matches()) {
                return productText(row.group(1) + row.group(2) + row.group(3), row.group(4), fields, exhaustive);
            }
            row = SPLIT_NUMERIC_SKU.matcher(productText);
            if (row.matches()) {
                return productText(row.group(1) + row.group(2), row.group(3), fields, exhaustive);
            }
            row = SKU_FIRST_PRODUCT.matcher(productText);
            if (row.matches()) {
                ProductText pt = productText(row.group(1), row.group(2), fields, exhaustive);
                if (pt != null) return pt;
            }
            row = NAME_FIRST_PRODUCT.matcher(productText);
            if (row.matches()) {
                String candidateName = row.group(1).trim();
                if (!isPriceOnly(candidateName) && !containsCurrencyAmount(candidateName) && !candidateName.matches("^[\\d.,/\\-\\s₹$€£RsINR]+$")) {
                    ProductText pt = productText(row.group(2), row.group(1), fields, exhaustive);
                    if (pt != null) return pt;
                }
            }
            return null;
        }

        private static ProductText productText(String sku, String name, CatalogAttributes fields, boolean exhaustive) {
            if (!exhaustive) {
                if (!sku.matches("(?i)(?=.*[A-Z])(?=.*\\d)[A-Z0-9-]{4,21}")) {
                    return null;
                }
                String cleanName = normalizeCatalogText(name);
                if (cleanName.isBlank() || cleanName.length() > 200
                        || !cleanName.matches(".*[A-Za-z].*") || containsCurrencyAmount(cleanName)) {
                    return null;
                }
                return new ProductText(sku, cleanName, fields);
            }

            String cleanSku = sku.trim().replaceAll("[#*]+$", "");
            if (isDimensionOrNoiseSku(cleanSku)) {
                return null;
            }

            String upperSku = cleanSku.toUpperCase(Locale.ROOT);
            if (COMMON_WORDS.contains(upperSku)) {
                return null;
            }
            if (!cleanSku.matches("(?i)[A-Z0-9./-]{3,30}")) {
                return null;
            }
            boolean hasDigit = cleanSku.matches(".*\\d.*");
            boolean hasHyphenOrSlash = cleanSku.contains("-") || cleanSku.contains("/");
            if (!hasDigit && (!hasHyphenOrSlash || upperSku.matches("^[A-Z]+[-/][A-Z]+$"))) {
                return null;
            }

            String cleanName = exhaustive
                    ? cleanProductDisplayName(name)
                    : stripOuterNoise(normalizeCatalogText(name));
            if (cleanName.isBlank() || containsCurrencyAmount(cleanName) || isPriceOnly(cleanName)
                    || !cleanName.matches(".*[A-Za-z]{2,}.*")
                    || (exhaustive && isUnusableNameFragment(cleanName))) {
                cleanName = "--";
            }
            return new ProductText(cleanSku, limit(cleanName, 200), fields);
        }

        private static List<PositionedProduct> attachProductHeadings(
                List<PositionedProduct> products, List<PositionedTextLine> candidateLines) {
            List<PositionedProduct> result = new ArrayList<>(products);

            List<PositionedTextLine> headingCandidates = candidateLines.stream()
                    .filter(line -> {
                        String t = normalizeCatalogText(line.text());
                        return !t.isBlank() && !isHeaderOrNoise(t) && !isPriceOnly(t)
                                && !containsCurrencyAmount(t) && !t.matches("^[\\d.,/\\- xX₹$€£RsINR]+$")
                                && !isPureDimensionLine(t) && !isCompatibilityText(t)
                                && !isUnusableNameFragment(cleanProductDisplayName(t))
                                && !(findSkuCandidates(t, true).size() == 1 && t.matches("(?i)^[A-Z0-9#*./-]{4,18}$"))
                                && t.matches(".*[A-Za-z]{3,}.*")
                                && !t.toLowerCase(Locale.ROOT).startsWith("dimensions");
                    })
                    .toList();

            for (int i = 0; i < result.size(); i++) {
                PositionedProduct p = result.get(i);
                if (p.name() != null && !p.name().isBlank() && !p.name().equals("--")
                        && !isPriceOnly(p.name()) && !isUnusableNameFragment(p.name())) {
                    continue;
                }

                PositionedTextLine bestHeading = null;
                double bestScore = Double.MAX_VALUE;

                for (PositionedTextLine line : headingCandidates) {
                    if (line.pageNumber() != p.pageNumber()) {
                        continue;
                    }
                    double dy = p.y() - line.y();
                    double dx = horizontalDistance(p.startX(), p.endX(), line.startX(), line.endX());

                    boolean isAbove = dy > 0 && dy <= 85 && dx <= 160;
                    boolean isBeside = Math.abs(dy) <= 8 && line.startX() < p.startX() && dx <= 160;

                    if (isAbove || isBeside) {
                        double score = (isAbove ? dy : Math.abs(dy) * 5) + dx * 0.5;
                        if (score < bestScore) {
                            bestScore = score;
                            bestHeading = line;
                        }
                    }
                }

                if (bestHeading != null) {
                    String cleanHeading = normalizeCatalogText(bestHeading.text());
                    for (PositionedTextLine subLine : headingCandidates) {
                        if (subLine != bestHeading && subLine.pageNumber() == bestHeading.pageNumber()) {
                            double subDy = subLine.y() - bestHeading.y();
                            double subDx = horizontalDistance(bestHeading.startX(), bestHeading.endX(), subLine.startX(), subLine.endX());
                            if (subDy > 0 && subDy <= 18 && subDx <= 30 && subLine.y() < p.y()) {
                                cleanHeading = normalizeCatalogText(cleanHeading + " " + subLine.text());
                                break;
                            }
                        }
                    }
                    cleanHeading = cleanHeading.replaceAll("(?i)\\b(?:HSN|MATERIAL|CODE|MRP|PRICE)\\b.*", "").trim();
                    cleanHeading = cleanProductDisplayName(cleanHeading);
                    if (!cleanHeading.isBlank() && !cleanHeading.equals("--")
                            && !isUnusableNameFragment(cleanHeading)) {
                        result.set(i, new PositionedProduct(p.pageNumber(), p.y(),
                                p.startX(), p.endX(), p.sku(), limit(cleanHeading, 200),
                                p.raw() + " " + cleanHeading, p.fields()));
                    }
                }
            }

            return result;
        }

        private static ParsedCatalogText extractLabeledFields(String text) {
            Matcher matcher = LABELED_FIELD.matcher(text);
            StringBuilder productText = new StringBuilder(text);
            Map<String, String> fields = new HashMap<>();
            boolean ambiguous = false;
            while (matcher.find()) {
                String label = matcher.group(1).toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
                String key;
                if (label.startsWith("HSN")) {
                    key = "hsnCode";
                } else if (label.equals("MATERIAL")) {
                    key = "material";
                } else if (label.startsWith("MATERIAL")) {
                    key = "materialCode";
                } else {
                    key = "itemCode";
                }
                String value = matcher.group(2).trim();
                String previous = fields.putIfAbsent(key, value);
                if (previous != null && !previous.equalsIgnoreCase(value)) {
                    ambiguous = true;
                }
                for (int index = matcher.start(); index < matcher.end(); index++) {
                    productText.setCharAt(index, ' ');
                }
            }
            CatalogAttributes attributes = new CatalogAttributes(
                    fields.get("hsnCode"), fields.get("material"),
                    fields.get("materialCode"), fields.get("itemCode"));
            return new ParsedCatalogText(productText.toString(), attributes, ambiguous);
        }

        private static List<PositionedProduct> attachWrappedNames(
                List<PositionedProduct> products, List<PositionedTextLine> continuations) {
            List<PositionedProduct> result = new ArrayList<>(products);
            for (PositionedTextLine continuation : continuations) {
                String text = normalizeCatalogText(continuation.text());
                if (!text.matches("(?i)^[A-Za-z(][A-Za-z0-9 ,()./'&\"-]{1,100}$")
                        || isPriceOnly(text) || containsCurrencyAmount(text)
                        || text.matches("^[\\d.,/\\- xX₹$€£RsINR]+$")
                        || isPureDimensionLine(text) || isCompatibilityText(text)
                        || text.matches("(?i)^with\\b.*")
                        || text.matches("(?i)^(?:x\\s*\\d+.*|\\d+.*mm\\)?)$")) {
                    continue;
                }
                int match = -1;
                double nearestDistance = Double.MAX_VALUE;
                boolean tied = false;
                for (int index = 0; index < result.size(); index++) {
                    PositionedProduct product = result.get(index);
                    double verticalDistance = continuation.y() - product.y();
                    double horizontalDistance = horizontalDistance(
                            product.startX(), product.endX(), continuation.startX(), continuation.endX());
                    if (continuation.pageNumber() != product.pageNumber()
                            || verticalDistance <= 0 || verticalDistance > 35
                            || horizontalDistance > 30) {
                        continue;
                    }
                    double distance = verticalDistance + horizontalDistance;
                    if (distance < nearestDistance - 0.1) {
                        match = index;
                        nearestDistance = distance;
                        tied = false;
                    } else if (Math.abs(distance - nearestDistance) <= 0.1) {
                        tied = true;
                    }
                }
                if (match >= 0 && !tied) {
                    PositionedProduct product = result.get(match);
                    String baseName = isPriceOnly(product.name()) || product.name().equals("--") ? "" : product.name();
                    String name = baseName.isBlank() ? text : normalizeCatalogText(baseName + " " + text);
                    String cleaned = cleanProductDisplayName(name);
                    if (cleaned.equals("--") || isUnusableNameFragment(cleaned)) {
                        continue;
                    }
                    if (cleaned.length() <= 200) {
                        result.set(match, new PositionedProduct(product.pageNumber(), product.y(),
                                product.startX(), product.endX(), product.sku(), cleaned,
                                product.raw() + " " + text, product.fields()));
                    }
                }
            }
            return result;
        }

        private static Set<PositionedTextLine> identifyCompatibilityLines(List<PositionedTextLine> lines) {
            Set<PositionedTextLine> result = new HashSet<>();
            if (lines == null || lines.isEmpty()) {
                return result;
            }
            List<PositionedTextLine> unclosedCompatStarts = new ArrayList<>();
            for (PositionedTextLine line : lines) {
                String text = normalizeCatalogText(line.text());
                if (isCompatibilityText(text)) {
                    result.add(line);
                    // Only extend lines that opened a parenthetical compatibility note without closing it
                    if (countChar(text, '(') > countChar(text, ')')) {
                        unclosedCompatStarts.add(line);
                    }
                }
            }
            for (PositionedTextLine line : lines) {
                if (result.contains(line)) continue;
                String text = normalizeCatalogText(line.text());
                if (text.isBlank() || containsCurrencyAmount(text) || isPriceOnly(text)) continue;
                if (text.matches("^(?:\\(?[CETG]\\d{3,}[A-Z0-9*#&\\s/-]{0,24}\\)?|(?i)[CETG]\\d{3,}[A-Z0-9*#/-]*\\s+and\\s+[CETG]\\d{3,}.*|(?i)with)$")) {
                    for (PositionedTextLine start : unclosedCompatStarts) {
                        if (start.pageNumber() != line.pageNumber()) continue;
                        double dy = line.y() - start.y();
                        double dx = horizontalDistance(start.startX(), start.endX(), line.startX(), line.endX());
                        if (dy > 0 && dy <= 34.0 && dx <= 45.0) {
                            result.add(line);
                            break;
                        }
                    }
                }
            }
            return result;
        }

        private static boolean isCompatibilityText(String text) {
            if (text == null || text.isBlank()) return false;
            String trimmed = text.trim();
            return trimmed.matches("(?i)^\\(?\\s*compatible(?:\\s+with\\b.*)?$")
                    || trimmed.matches("(?i)^with\\s+[CETG]\\d{3,}.*\\)?$")
                    || trimmed.matches("(?i)^compatible\\s+with\\b.*");
        }

        private static boolean isPureDimensionLine(String text) {
            if (text == null || text.isBlank()) return false;
            String trimmed = text.trim();
            return trimmed.matches("(?i)^\\(?\\s*\\d+(?:\\.\\d+)?\\s*[xX*]\\s*\\d+(?:\\.\\d+)?(?:\\s*[xX*]\\s*\\d+(?:\\.\\d+)?)?\\s*(?:mm|cm|mtr|inch|in)?\\s*\\)?$")
                    || trimmed.matches("(?i)^(?:RBD[-\\s]*\\(?\\d{2,3}(?:\\s*-\\s*\\d{2,3})?\\s*mm\\)?|\\(?S-?(?:110|220|230|300)\\)?|\\(?(?:S/P|S|P)-Trap\\)?|x\\s*\\d+.*mm\\)?)$");
        }

        private static List<PositionedProduct> propagateSiblingFamilyNames(List<PositionedProduct> products) {
            if (products == null || products.size() < 2) {
                return products;
            }
            Map<String, List<String>> namesByPrefix = new HashMap<>();
            for (PositionedProduct p : products) {
                String name = cleanProductDisplayName(p.name());
                if (!name.equals("--") && !isUnusableNameFragment(name) && p.sku().length() >= 5) {
                    String prefix5 = p.sku().substring(0, 5).toUpperCase(Locale.ROOT);
                    namesByPrefix.computeIfAbsent(prefix5, k -> new ArrayList<>()).add(name);
                }
            }
            List<PositionedProduct> updated = new ArrayList<>(products);
            for (int i = 0; i < updated.size(); i++) {
                PositionedProduct p = updated.get(i);
                String currentClean = cleanProductDisplayName(p.name());
                if (!currentClean.equals("--") && !isUnusableNameFragment(currentClean)) {
                    continue;
                }
                String inheritedName = null;
                if (p.sku().length() >= 5) {
                    String prefix5 = p.sku().substring(0, 5).toUpperCase(Locale.ROOT);
                    List<String> siblingNames = namesByPrefix.get(prefix5);
                    if (siblingNames != null && !siblingNames.isEmpty()) {
                        inheritedName = siblingNames.get(0);
                    }
                }
                // Fallback: inherit card series heading from nearest named product directly above in the same column (< 115pt)
                if (inheritedName == null) {
                    double bestDy = Double.MAX_VALUE;
                    for (PositionedProduct other : updated) {
                        if (other.pageNumber() != p.pageNumber()) continue;
                        double dy = p.y() - other.y();
                        double dx = horizontalDistance(p.startX(), p.endX(), other.startX(), other.endX());
                        if (dy > 5.0 && dy <= 115.0 && dx <= 55.0) {
                            String cand = cleanProductDisplayName(other.name());
                            if (!cand.equals("--") && !isUnusableNameFragment(cand) && dy < bestDy) {
                                bestDy = dy;
                                inheritedName = cand;
                            }
                        }
                    }
                }
                if (inheritedName != null) {
                    updated.set(i, new PositionedProduct(p.pageNumber(), p.y(), p.startX(), p.endX(),
                            p.sku(), inheritedName, p.raw() + " " + inheritedName, p.fields()));
                }
            }
            return updated;
        }

        private static List<PositionedProduct> attachCardMetadata(
                List<PositionedProduct> products,
                List<PositionedTextLine> pageLines,
                List<PositionedTextLine> compatibilityNotes) {
            if (products == null || products.isEmpty() || pageLines == null || pageLines.isEmpty()) {
                return products;
            }
            List<PositionedProduct> result = new ArrayList<>(products);
            for (int i = 0; i < result.size(); i++) {
                PositionedProduct p = result.get(i);
                double colLeft = p.startX() - 60.0;
                double colRight = p.endX() + 75.0;
                double nextInColY = p.y() + 62.0;

                for (int j = 0; j < result.size(); j++) {
                    if (i == j) continue;
                    PositionedProduct other = result.get(j);
                    if (other.pageNumber() != p.pageNumber()) continue;
                    if (other.endX() < p.startX() - 45.0) {
                        colLeft = Math.max(colLeft, other.endX() + 4.0);
                    }
                    if (other.startX() > p.endX() + 45.0) {
                        colRight = Math.min(colRight, other.startX() - 4.0);
                    }
                    boolean sameCol = horizontalDistance(colLeft, colRight, other.startX(), other.endX()) <= 20.0;
                    if (sameCol && other.y() > p.y() + 3.0 && other.y() < nextInColY) {
                        nextInColY = other.y() - 2.0;
                    }
                }

                StringBuilder extra = new StringBuilder();
                for (PositionedTextLine line : pageLines) {
                    if (line.pageNumber() != p.pageNumber()) continue;
                    if (line.y() < p.y() - 4.0 || line.y() > nextInColY) continue;
                    if (line.endX() < colLeft || line.startX() > colRight) continue;
                    String text = normalizeCatalogText(line.text());
                    if (text.isBlank() || isPriceOnly(text)) continue;
                    if (text.matches(".*(?:Color\\s*:|MRP|Rs\\.?|INR|[₹$€£]).*\\d+.*") && !isPureDimensionLine(text)) {
                        continue;
                    }
                    if (isPureDimensionLine(text)
                            || text.matches("(?i).*\\b(?:With UF Seat|Soft close|Concealed|Inbuilt Jet|Hi-Jet|Seat Cover|Dual Flush|RBD|S-?(?:110|220|230|300)|S/P-Trap)\\b.*")) {
                        if (extra.length() > 0) extra.append(" ");
                        extra.append(text);
                    }
                }
                if (compatibilityNotes != null && !compatibilityNotes.isEmpty()) {
                    StringBuilder compatJoined = new StringBuilder();
                    for (PositionedTextLine note : compatibilityNotes) {
                        if (note.pageNumber() != p.pageNumber()) continue;
                        if (note.y() < p.y() - 18.0 || note.y() > nextInColY) continue;
                        if (note.endX() < colLeft || note.startX() > colRight) continue;
                        if (compatJoined.length() > 0) compatJoined.append(" ");
                        compatJoined.append(normalizeCatalogText(note.text()));
                    }
                    if (compatJoined.length() > 0) {
                        if (extra.length() > 0) extra.append(" ");
                        extra.append(compatJoined);
                    }
                }
                if (extra.length() > 0) {
                    result.set(i, new PositionedProduct(p.pageNumber(), p.y(), p.startX(), p.endX(),
                            p.sku(), p.name(), p.raw() + " " + extra, p.fields()));
                }
            }
            return result;
        }

        private static String extractFinishColor(List<PositionedTextLine> pageLines,
                                                 double productY,
                                                 String productName,
                                                 String rawText) {
            StringBuilder context = new StringBuilder();
            if (pageLines != null) {
                for (PositionedTextLine line : pageLines) {
                    if (line.y() <= Math.max(95.0, productY - 4.0)) {
                        String t = normalizeCatalogText(line.text());
                        if (line.y() <= 95.0 || t.toUpperCase(Locale.ROOT).contains("COLLECTION") || t.contains("(")) {
                            context.append(' ').append(t);
                        }
                    }
                }
            }
            if (productName != null) context.append(' ').append(productName);
            if (rawText != null) context.append(' ').append(rawText);
            String combined = context.toString();

            Matcher finishBanner = Pattern.compile(
                    "(?i)\\b(Matte Black|Shiny Black|Deep Rose Gold|Rose Gold|Brushed Gold|Brushed Nickel|Gun Metal|Champagne Gold|Antique Bronze|Star White|Silky Off[-\\s]*White|Moon Ivory)\\b")
                    .matcher(combined);
            if (finishBanner.find()) {
                String rawColor = finishBanner.group(1).replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
                String[] words = rawColor.split(" ");
                StringBuilder title = new StringBuilder();
                for (int w = 0; w < words.length; w++) {
                    if (words[w].isEmpty()) continue;
                    if (w > 0) title.append(' ');
                    title.append(Character.toUpperCase(words[w].charAt(0))).append(words[w].substring(1));
                }
                return title.toString();
            }
            return null;
        }

        private static List<String> findSkuCandidates(String text, boolean exhaustive) {
            List<String> candidates = new ArrayList<>();
            Pattern pattern = exhaustive ? BROAD_SKU_TOKEN : STRICT_SKU_TOKEN;
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                String candidate = matcher.group();
                if (!exhaustive) {
                    if (candidate.matches("(?i)(?=.*[A-Z])(?=.*\\d)[A-Z0-9-]{4,21}")) {
                        candidates.add(candidate);
                    }
                } else {
                    String sanitized = candidate.replaceAll("[#*]+$", "");
                    String upper = sanitized.toUpperCase(Locale.ROOT);
                    if (sanitized.isBlank() || sanitized.matches("^[\\d,]+\\.\\d{1,2}$")
                            || sanitized.matches("^(?:19|20)\\d{2}$") || isDimensionOrNoiseSku(sanitized)) {
                        continue;
                    }
                    if (!COMMON_WORDS.contains(upper)) {
                        boolean hasDigit = sanitized.matches(".*\\d.*");
                        boolean hasHyphenOrSlash = sanitized.contains("-") || sanitized.contains("/");
                        if (hasDigit || (hasHyphenOrSlash && !upper.matches("^[A-Z]+[-/][A-Z]+$"))) {
                            candidates.add(sanitized);
                        }
                    }
                }
            }
            if (candidates.size() > 1) {
                candidates.sort((c1, c2) -> {
                    boolean p1 = c1.matches("^700\\d{5}$") || c1.matches("^\\d{7,8}$");
                    boolean p2 = c2.matches("^700\\d{5}$") || c2.matches("^\\d{7,8}$");
                    if (p1 && !p2) return -1;
                    if (!p1 && p2) return 1;
                    return 0;
                });
            }
            return candidates;
        }

        private static boolean hasSeparatedProductName(String text, List<String> skuCandidates) {
            for (String sku : skuCandidates) {
                String quotedSku = Pattern.quote(sku);
                Matcher skuFirst = Pattern.compile(
                        "(?i)^\\s*" + quotedSku + "\\b\\s*(?:[-:–—]\\s*)?(.+)$").matcher(text);
                if (skuFirst.matches() && containsProductNameWords(skuFirst.group(1))) {
                    return true;
                }

                Matcher nameFirst = Pattern.compile(
                        "(?i)^(.+?)\\s+" + quotedSku + "\\b\\s*[.,;:)]?\\s*$").matcher(text);
                if (nameFirst.matches() && containsProductNameWords(nameFirst.group(1))) {
                    return true;
                }
            }
            return false;
        }

        private static boolean containsProductNameWords(String value) {
            return value.length() <= 200 && value.matches("(?s).*\\p{L}{2,}.*");
        }

        private static boolean isExplanatoryText(String text) {
            return text.matches("(?is).*\\b(?:https?://|www\\.)\\S+.*")
                    || text.matches("(?is).*\\b(?:is|are|was|were|will|would|should|can|could|must|may)"
                    + "\\s+\\p{L}+.*");
        }

        private static List<MatchResult> findMatches(Pattern pattern, String text) {
            List<MatchResult> matches = new ArrayList<>();
            Matcher matcher = pattern.matcher(text);
            while (matcher.find()) {
                matches.add(matcher.toMatchResult());
            }
            return matches;
        }

        private static Map<Integer, PositionedPrice> assignPrices(
                List<PositionedProduct> products, List<PositionedPrice> prices) {
            Map<Integer, PositionedPrice> assigned = new HashMap<>();
            Set<Integer> usedPrices = new HashSet<>();

            for (int productIndex = 0; productIndex < products.size(); productIndex++) {
                PositionedProduct product = products.get(productIndex);
                List<Integer> sameRow = new ArrayList<>();
                for (int priceIndex = 0; priceIndex < prices.size(); priceIndex++) {
                    PositionedPrice price = prices.get(priceIndex);
                    if (!usedPrices.contains(priceIndex)
                            && product.pageNumber() == price.pageNumber()
                            && Math.abs(product.y() - price.y()) <= 2.5) {
                        sameRow.add(priceIndex);
                    }
                }
                if (sameRow.size() == 1) {
                    int priceIndex = sameRow.get(0);
                    long candidateCount = products.stream().filter(candidate ->
                            candidate.pageNumber() == product.pageNumber()
                                    && Math.abs(candidate.y() - product.y()) <= 2.5).count();
                    if (candidateCount == 1) {
                        assigned.put(productIndex, prices.get(priceIndex));
                        usedPrices.add(priceIndex);
                    }
                }
            }

            for (int pass = 0; pass < products.size(); pass++) {
                boolean changed = false;
                for (int productIndex = 0; productIndex < products.size(); productIndex++) {
                    if (assigned.containsKey(productIndex)) {
                        continue;
                    }
                    PositionedProduct product = products.get(productIndex);
                    int bestPrice = -1;
                    double bestScore = Double.MAX_VALUE;
                    boolean tied = false;
                    for (int priceIndex = 0; priceIndex < prices.size(); priceIndex++) {
                        if (usedPrices.contains(priceIndex)) {
                            continue;
                        }
                        PositionedPrice price = prices.get(priceIndex);
                        double verticalDistance = Math.abs(product.y() - price.y());
                        double horizontalDistance = horizontalDistance(product, price);
                        if (product.pageNumber() != price.pageNumber()
                                || verticalDistance > 25 || horizontalDistance > 55) {
                            continue;
                        }
                        double score = verticalDistance * 2 + horizontalDistance;
                        if (score < bestScore - 0.1) {
                            bestPrice = priceIndex;
                            bestScore = score;
                            tied = false;
                        } else if (Math.abs(score - bestScore) <= 0.1) {
                            tied = true;
                        }
                    }
                    if (bestPrice < 0 || tied) {
                        continue;
                    }
                    PositionedPrice selected = prices.get(bestPrice);
                    int bestProduct = -1;
                    double bestProductScore = Double.MAX_VALUE;
                    boolean productTie = false;
                    for (int otherIndex = 0; otherIndex < products.size(); otherIndex++) {
                        if (assigned.containsKey(otherIndex)) {
                            continue;
                        }
                        PositionedProduct other = products.get(otherIndex);
                        double verticalDistance = Math.abs(other.y() - selected.y());
                        double horizontalDistance = horizontalDistance(other, selected);
                        if (other.pageNumber() != selected.pageNumber()
                                || verticalDistance > 25 || horizontalDistance > 55) {
                            continue;
                        }
                        double score = verticalDistance * 2 + horizontalDistance;
                        if (score < bestProductScore - 0.1) {
                            bestProduct = otherIndex;
                            bestProductScore = score;
                            productTie = false;
                        } else if (Math.abs(score - bestProductScore) <= 0.1) {
                            productTie = true;
                        }
                    }
                    if (bestProduct == productIndex && !productTie) {
                        assigned.put(productIndex, selected);
                        usedPrices.add(bestPrice);
                        changed = true;
                    }
                }
                if (!changed) {
                    break;
                }
            }
            return assigned;
        }

        private static PositionedPrice nearestPrice(PositionedProduct product,
                                                    List<PositionedPrice> prices,
                                                    double maxVertical, double maxHorizontal) {
            PositionedPrice nearest = null;
            double nearestScore = Double.MAX_VALUE;
            boolean tied = false;
            for (PositionedPrice price : prices) {
                double vertical = Math.abs(product.y() - price.y());
                double horizontal = horizontalDistance(product, price);
                if (product.pageNumber() != price.pageNumber()
                        || vertical > maxVertical || horizontal > maxHorizontal) {
                    continue;
                }
                double score = vertical * 2 + horizontal;
                if (score < nearestScore - 0.1) {
                    nearest = price;
                    nearestScore = score;
                    tied = false;
                } else if (Math.abs(score - nearestScore) <= 0.1) {
                    if (nearest != null && Math.abs(price.y() - nearest.y()) <= 1.0
                            && Math.abs(price.startX() - nearest.startX()) <= 1.0) {
                        continue;
                    }
                    tied = true;
                }
            }
            return tied ? null : nearest;
        }

        private static double horizontalDistance(PositionedProduct product, PositionedPrice price) {
            return horizontalDistance(product.startX(), product.endX(), price.startX(), price.endX());
        }

        private static double horizontalDistance(double firstStart, double firstEnd,
                                                 double secondStart, double secondEnd) {
            if (firstEnd < secondStart) {
                return secondStart - firstEnd;
            }
            if (secondEnd < firstStart) {
                return firstStart - secondEnd;
            }
            return 0;
        }

        private static CatalogParseResult collapseDuplicates(
                List<CatalogRow> rows, List<String> warnings, int skippedRows, boolean exhaustive) {
            Map<String, CatalogRow> rowsBySku = new LinkedHashMap<>();
            Set<String> conflictingSkus = new HashSet<>();
            List<String> conflictWarnings = new ArrayList<>();
            for (CatalogRow row : rows) {
                String skuKey = row.sku().toUpperCase(Locale.ROOT);
                if (!exhaustive && conflictingSkus.contains(skuKey)) {
                    continue;
                }
                CatalogRow existing = rowsBySku.get(skuKey);
                if (existing != null) {
                    if (exhaustive) {
                        CatalogRow merged = mergeCatalogRows(existing, row);
                        rowsBySku.put(skuKey, merged);
                    } else if (!existing.name().equalsIgnoreCase(row.name())
                            || existing.mrp().compareTo(row.mrp()) != 0
                            || !java.util.Objects.equals(existing.hsnCode(), row.hsnCode())
                            || !java.util.Objects.equals(existing.material(), row.material())
                            || !java.util.Objects.equals(existing.materialCode(), row.materialCode())
                            || !java.util.Objects.equals(existing.itemCode(), row.itemCode())) {
                        rowsBySku.remove(skuKey);
                        conflictingSkus.add(skuKey);
                        conflictWarnings.add("Conflicting catalogue SKU " + row.sku() + " on pages "
                                + existing.sourcePage() + " and " + row.sourcePage() + ": \""
                                + existing.name() + "\" at " + existing.mrp() + " vs \""
                                + row.name() + "\" at " + row.mrp() + ".");
                    }
                } else {
                    rowsBySku.put(skuKey, row);
                }
            }
            List<String> allWarnings = new ArrayList<>(warnings);
            allWarnings.addAll(conflictWarnings);
            if (!exhaustive) {
                Map<String, List<CatalogRow>> confusableIdentifiers = new LinkedHashMap<>();
                for (CatalogRow row : rowsBySku.values()) {
                    String identifier = row.sku().toUpperCase(Locale.ROOT);
                    String name = row.name().toLowerCase(Locale.ROOT);
                    String key = identifier.replace('O', '0') + "|" + name;
                    confusableIdentifiers.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
                }
                int confusableConflictCount = 0;
                for (List<CatalogRow> alternatives : confusableIdentifiers.values()) {
                    Set<String> identifiers = alternatives.stream()
                            .map(row -> row.sku().toUpperCase(Locale.ROOT))
                            .collect(java.util.stream.Collectors.toSet());
                    if (identifiers.size() < 2
                            || identifiers.stream().noneMatch(identifier -> identifier.contains("O"))
                            || identifiers.stream().noneMatch(identifier -> identifier.contains("0"))) {
                        continue;
                    }
                    alternatives.forEach(row -> rowsBySku.remove(row.sku().toUpperCase(Locale.ROOT)));
                    String locations = alternatives.stream()
                            .map(row -> row.sku() + " on page " + row.sourcePage()
                                    + " at MRP " + row.mrp().toPlainString())
                            .distinct()
                            .collect(java.util.stream.Collectors.joining("; "));
                    allWarnings.add("Conflicting catalogue identifiers may differ only by letter O vs digit 0 "
                            + "for \"" + alternatives.get(0).name() + "\": " + locations
                            + ". Review the printed identifiers; no correction was applied.");
                    confusableConflictCount++;
                }
                return new CatalogParseResult(new ArrayList<>(rowsBySku.values()), allWarnings,
                        skippedRows + conflictingSkus.size() + confusableConflictCount);
            }
            return new CatalogParseResult(new ArrayList<>(rowsBySku.values()), allWarnings, skippedRows);
        }

        private static CatalogRow mergeCatalogRows(CatalogRow a, CatalogRow b) {
            String sku = a.sku();

            String name = a.name();
            if (isPlaceholderOrEmpty(name) && !isPlaceholderOrEmpty(b.name())) {
                name = b.name();
            } else if (!isPlaceholderOrEmpty(name) && !isPlaceholderOrEmpty(b.name())) {
                if (isPriceOnly(name) && !isPriceOnly(b.name())) {
                    name = b.name();
                } else if (!isPriceOnly(name) && isPriceOnly(b.name())) {
                    // keep a's name
                } else if (b.name().length() > a.name().length() && !b.name().toLowerCase(Locale.ROOT).startsWith("dimensions")) {
                    name = b.name();
                } else if (a.name().toLowerCase(Locale.ROOT).startsWith("dimensions") && !b.name().toLowerCase(Locale.ROOT).startsWith("dimensions")) {
                    name = b.name();
                }
            }

            BigDecimal mrp = a.mrp() != null ? a.mrp() : BigDecimal.ZERO;
            BigDecimal bMrp = b.mrp() != null ? b.mrp() : BigDecimal.ZERO;
            if (mrp.signum() <= 0 && bMrp.signum() > 0) {
                mrp = bMrp;
            } else if (mrp.signum() > 0 && bMrp.signum() > 0) {
                mrp = mrp.max(bMrp);
            }

            int page = Math.min(a.sourcePage(), b.sourcePage());
            String systemName = (hasText(a.systemName()) && !"General Catalogue".equalsIgnoreCase(a.systemName()))
                    ? a.systemName()
                    : (hasText(b.systemName()) ? b.systemName() : a.systemName());
            String size = a.size() != null ? a.size() : b.size();
            String description = hasText(a.description()) ? a.description() : b.description();

            String hsn = hasText(b.hsnCode()) ? b.hsnCode() : a.hsnCode();
            String material = hasText(b.material()) ? b.material() : a.material();
            String matCode = hasText(b.materialCode()) ? b.materialCode() : a.materialCode();
            String itemCode = hasText(b.itemCode()) ? b.itemCode() : a.itemCode();

            ImageCandidate imgCand = a.imageCandidate() != null ? a.imageCandidate() : b.imageCandidate();
            byte[] img = (a.imageBytes() != null && a.imageBytes().length > 0) ? a.imageBytes() : b.imageBytes();

            return new CatalogRow(sku, name, mrp, page, systemName, size, description, hsn, material, matCode, itemCode, img, imgCand);
        }

        private static boolean isPlaceholderOrEmpty(String val) {
            return val == null || val.isBlank() || val.equals("--") || val.equalsIgnoreCase("null") || isPriceOnly(val);
        }

        private static boolean hasText(String val) {
            return val != null && !val.isBlank() && !val.equals("--") && !val.equalsIgnoreCase("null");
        }

        private static boolean looksLikeSplitSku(String name) {
            return name.matches("(?i)^[A-Z]\\s+[A-Z0-9]{1,3}(?:\\s|$).*");
        }

        private static boolean containsCurrencyAmount(String value) {
            return CURRENCY_MARKER.matcher(value).find();
        }

        private static String normalizeCatalogText(String value) {
            if (value == null) return "";
            String cleaned = value
                    .replace('\uFFFD', ' ')
                    // Remove decorative OCR bullet blocks like •=t4fflll• or •=•=•
                    .replaceAll("•[^\\s]*•", " ")
                    // Normalize OCR currency/code confusions (Code: £8120991 -> Code: E8120991, 5,2501- -> 5,250/-)
                    .replaceAll("(?i)(Code\\s*:\\s*)[£€]([0-9]{5,8})", "$1E$2")
                    .replaceAll("(\\d{1,3}(?:,\\d{3})+|\\d{3,})1-(?!\\d)", "$1/-")
                    // Normalize OCR typos on Parryware model names and specs
                    .replaceAll("(?i)\\blnslim(?=(\\d|\\b))", "Inslim")
                    .replaceAll("(?i)\\bInslim(\\d)", "Inslim $1")
                    .replaceAll("(?i)\\blntellectra\\b", "Intellectra")
                    .replaceAll("(?i)\\b3-lnlet\\b", "3-Inlet")
                    .replaceAll("(?i)\\bSIP-?Trap\\b", "S/P-Trap")
                    .replaceAll("\\b([CETG]\\d{3,4}[A-Z0-9]{0,2})I([CETG]\\d{3,4}[A-Z0-9]{0,2})\\b", "$1 / $2")
                    .replaceAll("\\b([CETG]\\d{3,4}[A-Z0-9]{0,2})([A-Z][a-z]{2,})\\b", "$1 $2")
                    .replaceAll("\\(([^()\\n]{1,60})\\}", "($1)")
                    .replaceAll("\\s+", " ")
                    .trim();
            return cleaned;
        }

        private static String stripOuterNoise(String value) {
            if (value == null) return "";
            String s = value.replaceAll("^[#*•=~\\[\\]]+|[#*•=~\\[\\]]+$", "").trim();
            while (s.startsWith("-") || s.startsWith("–") || s.startsWith(":")) {
                s = s.substring(1).trim();
            }
            s = s.replaceAll("\\s*[-–—]+$", "").trim();
            while (s.startsWith("(") && s.endsWith(")") && s.length() > 2) {
                String inner = s.substring(1, s.length() - 1).trim();
                if (countChar(inner, '(') == countChar(inner, ')')) {
                    s = inner;
                } else {
                    break;
                }
            }
            if (s.startsWith(")") && countChar(s, ')') > countChar(s, '(')) {
                s = s.substring(1).trim();
            }
            if (s.endsWith("(")) {
                s = s.substring(0, s.length() - 1).trim();
            }
            // Strip truncated trailing open paren like "(S-" or close unmatched valid spec "(S-230" -> "(S-230)"
            if (countChar(s, '(') > countChar(s, ')')) {
                int lastOpen = s.lastIndexOf('(');
                String tail = lastOpen >= 0 ? s.substring(lastOpen + 1).trim() : "";
                if (tail.matches("[A-Za-z0-9][A-Za-z0-9/\\s-]{1,25}") && !tail.endsWith("-")) {
                    s = s + ")";
                } else if (lastOpen >= 0) {
                    s = s.substring(0, lastOpen).trim();
                }
            }
            return s.trim();
        }

        private static int countChar(String s, char ch) {
            int c = 0;
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) == ch) c++;
            }
            return c;
        }

        private static String cleanProductDisplayName(String value) {
            if (value == null) return "--";
            String name = value.replaceAll("(?i)\\bDimensions\\s*[:#]?", " ")
                    .replaceAll("(?i)\\b(?:White|Moon\\s*Ivory|Color)\\b", " ")
                    .replaceAll("(?i)\\(?\\s*Compatible(?:\\s+with\\b.*|\\))?$", "")
                    .replaceAll("\\(\\s*(?:\\d+(?:[.,]\\d+)?\\s*(?:mm|cm|mtr|inch|in|ft|ltr|l|bar)(?:\\s*x\\s*\\d+(?:[.,]\\d+)?\\s*(?:mm|cm|mtr|inch|in|ft|ltr|l|bar)?)*)\\s*\\)", " ")
                    // Strip OCR badge artifacts like "Jll:Of'llr" or trailing braces "{"
                    .replaceAll("\\b[A-Za-z]{2,4}[:!'][A-Za-z']{2,}\\b", " ")
                    .replaceAll("^(?i)(?:CTH|SP)\\)\\s*/\\s*[CETG]\\d{3,}[A-Z0-9]*\\s*(?:\\([A-Z]{2,4}(?:\\))?)?\\s*", "")
                    .replaceAll("[{}]+", " ")
                    .replaceAll("\\s+", " ").trim();
            name = stripOuterNoise(name);
            if (isUnusableNameFragment(name)) {
                return "--";
            }
            return limit(name, 200);
        }

        private static boolean isUnusableNameFragment(String name) {
            if (name == null || name.isBlank() || name.equals("--")) {
                return true;
            }
            String trimmed = name.trim();
            if (isPriceOnly(trimmed) || containsCurrencyAmount(trimmed)
                    || trimmed.matches("^[\\d.,/\\- xX#*()•=~₹$€£RsINR]+$")
                    || trimmed.matches("(?i)^(?:compatible(?:\\s+with)?|with|also\\s+available|color|dimensions?)$")
                    || trimmed.matches("(?i)^(?:with|from|compatible)\\b.*")
                    || trimmed.matches("(?i)^[CETG]\\d{3,}[A-Z0-9]*\\s*(?:and|&)\\s*[CETG]\\d{3,}.*")
                    || trimmed.matches("(?i)^\\(?\\s*compatible\\b.*")
                    || trimmed.matches("(?i).*(?:^|\\s)x\\s*\\d+.*mm\\)?$")
                    || !trimmed.matches(".*[A-Za-z]{3,}.*")) {
                return true;
            }
            return false;
        }

    }

    record PositionedImage(int pageNumber, double x, double y, double width, double height, byte[] imageBytes) {
        double centerX() { return x + width / 2.0; }
        double centerY() { return y + height / 2.0; }
    }

    record CatalogPageLine(int pageNumber, String text) {
    }

    record PositionedTextLine(int pageNumber, double y, double startX, double endX, String text) {
    }

    private record PositionedProduct(int pageNumber, double y, double startX, double endX,
                                     String sku, String name, String raw, CatalogAttributes fields) {
    }

    private record PositionedPrice(int pageNumber, double y, double startX, double endX,
                                   BigDecimal value, String raw) {
    }

    private record PositionedMrpPrice(int pageNumber, double headerY, double headerX,
                                      BigDecimal value, String raw) {
    }

    private record ProductText(String sku, String name, CatalogAttributes fields) {
    }

    record CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                      String systemName, String size, String description, String hsnCode,
                      String material, String materialCode, String itemCode, String color,
                      byte[] imageBytes, ImageCandidate imageCandidate) {
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String description, String hsnCode,
                   String material, String materialCode, String itemCode,
                   byte[] imageBytes, ImageCandidate imageCandidate) {
            this(sku, name, mrp, sourcePage, systemName, size, description, hsnCode, material, materialCode, itemCode, null, imageBytes, imageCandidate);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String description, String hsnCode,
                   String material, String materialCode, String itemCode,
                   byte[] imageBytes) {
            this(sku, name, mrp, sourcePage, systemName, size, description, hsnCode, material, materialCode, itemCode, null, imageBytes, null);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String description, String hsnCode,
                   String material, String materialCode, String itemCode) {
            this(sku, name, mrp, sourcePage, systemName, size, description, hsnCode, material, materialCode, itemCode, null, null, null);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String hsnCode) {
            this(sku, name, mrp, sourcePage, systemName, size, null, hsnCode, null, null, null, null, null, null);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String hsnCode,
                   String material, String materialCode, String itemCode,
                   byte[] imageBytes, ImageCandidate imageCandidate) {
            this(sku, name, mrp, sourcePage, systemName, size, null, hsnCode, material, materialCode, itemCode, null, imageBytes, imageCandidate);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String hsnCode,
                   String material, String materialCode, String itemCode,
                   byte[] imageBytes) {
            this(sku, name, mrp, sourcePage, systemName, size, null, hsnCode, material, materialCode, itemCode, null, imageBytes, null);
        }
        CatalogRow(String sku, String name, BigDecimal mrp, int sourcePage,
                   String systemName, String size, String hsnCode,
                   String material, String materialCode, String itemCode) {
            this(sku, name, mrp, sourcePage, systemName, size, null, hsnCode, material, materialCode, itemCode, null, null, null);
        }

        public byte[] effectiveImageBytes() {
            if (imageBytes != null && imageBytes.length > 0) return imageBytes;
            if (imageCandidate != null) return imageCandidate.getImageBytes(500);
            return null;
        }

        public byte[] effectiveThumbnailBytes() {
            if (imageCandidate != null) return imageCandidate.getThumbnailBytes();
            if (imageBytes != null && imageBytes.length > 0) return createThumbnail(imageBytes, 100);
            return null;
        }

        public boolean hasImage() {
            return (imageBytes != null && imageBytes.length > 0) || imageCandidate != null;
        }
    }

    record CatalogParseResult(List<CatalogRow> rows, List<String> warnings, int skippedRows) {
        CatalogParseResult {
            rows = List.copyOf(rows);
            warnings = List.copyOf(warnings);
        }
    }

    private record CatalogVariant(String sku, String size, BigDecimal mrp,
                                  String material, String materialCode, String itemCode,
                                  String color, String description, byte[] imageBytes) {
        private CatalogVariant(String sku, String size, BigDecimal mrp,
                               String material, String materialCode, String itemCode,
                               String description, byte[] imageBytes) {
            this(sku, size, mrp, material, materialCode, itemCode, null, description, imageBytes);
        }
        private CatalogVariant(String sku, String size, BigDecimal mrp,
                               String material, String materialCode, String itemCode,
                               String description) {
            this(sku, size, mrp, material, materialCode, itemCode, null, description, null);
        }
        private CatalogVariant(String sku, String size, BigDecimal mrp,
                               String material, String materialCode, String itemCode,
                               byte[] imageBytes) {
            this(sku, size, mrp, material, materialCode, itemCode, null, null, imageBytes);
        }
        private CatalogVariant(String sku, String size, BigDecimal mrp,
                               String material, String materialCode, String itemCode) {
            this(sku, size, mrp, material, materialCode, itemCode, null, null, null);
        }
        private CatalogVariant(String sku, String size, BigDecimal mrp) {
            this(sku, size, mrp, null, null, null, null, null, null);
        }
    }

    private record CatalogAttributes(String hsnCode, String material,
                                     String materialCode, String itemCode) { }

    private record ParsedCatalogText(String productText, CatalogAttributes fields, boolean ambiguous) { }

    private record LegacyFamilyKey(int pageNumber, String systemName, String name, String hsnCode) { }

    private record TemporaryCatalogPdf(Path path) implements AutoCloseable {
        private static TemporaryCatalogPdf copyOf(MultipartFile file) throws IOException {
            Path path = Files.createTempFile("crm-catalog-import-", ".pdf");
            try {
                file.transferTo(path);
                return new TemporaryCatalogPdf(path);
            } catch (IOException | RuntimeException exception) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
                throw exception;
            }
        }

        @Override
        public void close() throws IOException {
            Files.deleteIfExists(path);
        }
    }

    private static final class ProductFamily {
        private final String name;
        private String hsnCode;
        private final List<CatalogVariant> variants;

        private ProductFamily(String name, String hsnCode, List<CatalogVariant> variants) {
            this.name = name;
            this.hsnCode = hsnCode;
            this.variants = variants;
        }

        private String name() { return name; }
        private String hsnCode() { return hsnCode; }
        private List<CatalogVariant> variants() { return variants; }
    }

    private static final class ImportCounters {
        private int created;
        private int updated;
        private int imagesLinked;
        private int skipped;
    }

}
