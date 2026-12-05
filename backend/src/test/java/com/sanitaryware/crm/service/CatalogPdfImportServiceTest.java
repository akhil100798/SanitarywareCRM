package com.sanitaryware.crm.service;

import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CatalogPdfImportServiceTest {

    @Test
    void missingCatalogIdentifiersAreStoredAsNullInsteadOfPlaceholder() {
        assertNull(CatalogPdfImportService.optionalCatalogIdentifier(null));
        assertNull(CatalogPdfImportService.optionalCatalogIdentifier("  "));
        assertNull(CatalogPdfImportService.optionalCatalogIdentifier("--"));
        assertEquals("MAT-42", CatalogPdfImportService.optionalCatalogIdentifier(" MAT-42 "));
    }

    @BeforeEach
    void setUpTenant() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDownTenant() {
        TenantContext.clear();
    }

    @Test
    void dumpPage9() throws Exception {
        java.io.File file = new java.io.File("/app/uploads/brand-catalogs/59/5fd0b788-cd1d-41d2-a49e-9b759ac2c5ed.pdf");
        if (!file.exists()) {
            System.out.println("FILE DOES NOT EXIST");
            return;
        }
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(file)) {
            org.apache.pdfbox.text.PDFTextStripper stripper = new org.apache.pdfbox.text.PDFTextStripper();
            stripper.setStartPage(9);
            stripper.setEndPage(9);
            stripper.setSortByPosition(true);
            System.out.println("=== RAW TEXT OF PAGE 9 ===");
            System.out.println(stripper.getText(doc));
            System.out.println("=== END RAW TEXT ===");
        }
    }

    @Test
    void genericCatalogParser_ParsesLeadingSkuAndCurrencyPrice() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                204,
                                "T9830A1 1\" Extension Nipple (Available in Pack of 18 Pieces) t2,500")));

        assertEquals(1, result.rows().size());
        CatalogPdfImportService.CatalogRow row = result.rows().get(0);
        assertEquals("T9830A1", row.sku());
        assertEquals("1\" Extension Nipple (Available in Pack of 18 Pieces)", row.name());
        assertEquals(new BigDecimal("2500"), row.mrp());
        assertEquals(204, row.sourcePage());
    }

    @Test
    void genericCatalogParser_ParsesLeadingSkuAndRupeePrice() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                100, "E8306 Solid Plus Regular Seat Cover ₹6,650")));

        assertEquals(1, result.rows().size());
        assertEquals("E8306", result.rows().get(0).sku());
        assertEquals(new BigDecimal("6650"), result.rows().get(0).mrp());
    }

    @Test
    void genericCatalogParser_ExtractsOnlyExplicitlyLabeledProductDetails() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(12,
                                "E8306 Seat Cover HSN Code:691010 Material:Ceramic "
                                        + "Material Code:MC12 Item Code:IT12 t6,650")));

        assertEquals(1, result.rows().size());
        CatalogPdfImportService.CatalogRow row = result.rows().get(0);
        assertEquals("Seat Cover", row.name());
        assertEquals("691010", row.hsnCode());
        assertEquals("Ceramic", row.material());
        assertEquals("MC12", row.materialCode());
        assertEquals("IT12", row.itemCode());
    }

    @Test
    void genericCatalogParser_RejectsConflictingDuplicateMetadata() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(12,
                                "E8306 Seat Cover Material:Ceramic t6,650"),
                        new CatalogPdfImportService.CatalogPageLine(13,
                                "E8306 Seat Cover Material:Plastic t6,650")));

        assertTrue(result.rows().isEmpty());
        assertTrue(result.warnings().get(0).contains("pages 12 and 13"));
    }

    @Test
    void genericCatalogParser_ParsesNameFirstSkuAndInternationalCurrencyMarker() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                42, "Ceramic Basin Model E8306 INR 6,650")));

        assertEquals(1, result.rows().size());
        assertEquals("Ceramic Basin Model", result.rows().get(0).name());
        assertEquals("E8306", result.rows().get(0).sku());
        assertEquals(new BigDecimal("6650"), result.rows().get(0).mrp());
    }

    @Test
    void genericCatalogParser_RejectsUnmarkedTrailingNumberAsPrice() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                70, "Pluto Kitchen Sink Mixer T9895A 1")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.skippedRows());
        assertTrue(result.warnings().get(0).contains("Page 70"));
    }

    @Test
    void genericCatalogParser_RejectsCurrencyAmountMisreadAsProductName() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                100, "T1,850 G5734A1 Wall Mixer t2,350")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.skippedRows());
        assertTrue(result.warnings().get(0).contains("Page 100"));
    }

    @Test
    void genericCatalogParser_RejectsMalformedPricesWithPageDiagnostic() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                162, "G571XA1 Wall Mixer t5,1x0")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("Page 162"));
        assertTrue(result.warnings().get(0).contains("G571XA1 Wall Mixer t5,1x0"));
    }

    @Test
    void genericCatalogParser_DoesNotPairFieldsSplitAcrossLines() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(100, "C0293 Closet (S-230)"),
                        new CatalogPdfImportService.CatalogPageLine(100, "t6,700")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("Page 100"));
    }

    @Test
    void genericCatalogParser_RejectsSplitSkuAndMultiplePriceCandidates() {
        CatalogPdfImportService.CatalogParseResult splitSku =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                204, "T9831 A 1 1.5\" Extension Nipple '(2,000")));
        CatalogPdfImportService.CatalogParseResult multiplePrices =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                162, "G571XA1 Wall Mixer t5,100 t3,100")));

        assertTrue(splitSku.rows().isEmpty());
        assertTrue(multiplePrices.rows().isEmpty());
        assertEquals(1, splitSku.warnings().size());
        assertEquals(1, multiplePrices.warnings().size());
    }

    @Test
    void positionedParser_SeparatesTwoProductsAndPricesInDistinctColumns() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                100, 109, 168, 232, "C0293 Closet (S-230)"),
                        new CatalogPdfImportService.PositionedTextLine(
                                100, 109, 432, 474, "C022X Closet"),
                        new CatalogPdfImportService.PositionedTextLine(
                                100, 127, 204, 233, "t6,700"),
                        new CatalogPdfImportService.PositionedTextLine(
                                100, 127, 441, 470, "t2,500")));

        assertEquals(2, result.rows().size(), result.warnings().toString());
        assertEquals("C0293", result.rows().get(0).sku());
        assertEquals("Closet (S-230)", result.rows().get(0).name());
        assertEquals(new BigDecimal("6700"), result.rows().get(0).mrp());
        assertEquals("C022X", result.rows().get(1).sku());
        assertEquals(new BigDecimal("2500"), result.rows().get(1).mrp());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void positionedParser_AssociatesPlainDecimalPricesOnlyUnderRepeatedMrpHeadings() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 100, 100, 200, "APCS2 - Straight"),
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 115, 245, 270, "MRP"),
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 132, 250, 280, "392.00"),
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 180, 100, 220, "APC02 - 1.8 cm Offset"),
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 195, 245, 270, "MRP"),
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 212, 250, 280, "448.00")));

        assertEquals(2, result.rows().size(), result.warnings().toString());
        assertEquals("APCS2", result.rows().get(0).sku());
        assertEquals(new BigDecimal("392.00"), result.rows().get(0).mrp());
        assertEquals("APC02", result.rows().get(1).sku());
        assertEquals(new BigDecimal("448.00"), result.rows().get(1).mrp());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void positionedParser_UsesRupeedGlyphArtifactOnlyBesideOneProductRow() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                48, 100, 60, 130, "T3345C Altis Kitchen Mixer"),
                        new CatalogPdfImportService.PositionedTextLine(
                                48, 100, 134, 160, "I 9,570"),
                        new CatalogPdfImportService.PositionedTextLine(
                                48, 160, 400, 440, "I 8,250")));

        assertEquals(1, result.rows().size(), result.warnings().toString());
        assertEquals("T3345C", result.rows().get(0).sku());
        assertEquals(new BigDecimal("9570"), result.rows().get(0).mrp());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void positionedParser_UsesCoordinatesToKeepAdjacentColumnsSeparate() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(50, 700);
                content.showText("APCS2 - Straight");
                content.newLineAtOffset(90, -15);
                content.showText("MRP");
                content.newLineAtOffset(0, -17);
                content.showText("392.00");
                content.endText();
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(350, 700);
                content.showText("C022X Closet");
                content.newLineAtOffset(80, -15);
                content.showText("MRP");
                content.newLineAtOffset(0, -17);
                content.showText("2,500.00");
                content.endText();
            }

            CatalogPdfImportService service = new CatalogPdfImportService(
                    mock(ProductRepository.class), mock(CategoryRepository.class));
            CatalogPdfImportService.CatalogParseResult result =
                    service.parseGenericCatalogRows(document);

            assertEquals(2, result.rows().size(), result.warnings().toString());
            assertEquals("APCS2", result.rows().get(0).sku());
            assertEquals(new BigDecimal("392.00"), result.rows().get(0).mrp());
            assertEquals("C022X", result.rows().get(1).sku());
            assertEquals(new BigDecimal("2500.00"), result.rows().get(1).mrp());
            assertTrue(result.warnings().isEmpty());
        }
    }

    @Test
    void positionedParser_ReconstructsSplitSkuAndCurrencyArtifact() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 128, 220, 395,
                                "T9831 A 1 1.5 inch Extension Nipple"),
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 128, 444, 472, "'(2,000")));

        assertEquals(1, result.rows().size(), result.warnings().toString());
        assertEquals("T9831A1", result.rows().get(0).sku());
        assertEquals("1.5 inch Extension Nipple", result.rows().get(0).name());
        assertEquals(new BigDecimal("2000"), result.rows().get(0).mrp());
        assertEquals(204, result.rows().get(0).sourcePage());
    }

    @Test
    void positionedParser_AppendsAlignedWrappedNameAndRejectsBadOrMissingPrices() {
        CatalogPdfImportService.CatalogParseResult wrapped =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 128, 220, 395, "T9830A1 Extension"),
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 136, 205, 360, "Nipple 1.5 inch"),
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 136, 444, 472, "t2,500")));
        CatalogPdfImportService.CatalogParseResult malformed =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                162, 100, 100, 310, "G571XA1 Wall Mixer t5,1x0")));
        CatalogPdfImportService.CatalogParseResult missing =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                16, 100, 100, 310, "T9830A1 Extension Nipple")));
        CatalogPdfImportService.CatalogParseResult multiplePrices =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                162, 100, 100, 380, "G571XA1 Wall Mixer t5,100 t5,1x0")));

        assertEquals(1, wrapped.rows().size(), wrapped.warnings().toString());
        assertEquals("Extension Nipple 1.5 inch", wrapped.rows().get(0).name());
        assertEquals(new BigDecimal("2500"), wrapped.rows().get(0).mrp());
        assertTrue(malformed.rows().isEmpty());
        assertTrue(malformed.warnings().get(0).contains("malformed"));
        assertTrue(missing.rows().isEmpty());
        assertTrue(missing.warnings().get(0).contains("no unambiguous price"));
        assertTrue(multiplePrices.rows().isEmpty());
        assertTrue(multiplePrices.warnings().get(0).contains("multiple price candidates"));
    }

    @Test
    void positionedParser_DoesNotPromoteMarketingSkuLikeTextAndHandlesDuplicateConflicts() {
        CatalogPdfImportService.CatalogParseResult falseCandidate =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                9, 100, 100, 310, "lcons2026 Sales Campaign")));
        CatalogPdfImportService.CatalogParseResult duplicates =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 100, 100, 260, "T9830A1 Extension Nipple t2,500"),
                        new CatalogPdfImportService.PositionedTextLine(
                                205, 100, 100, 260, "T9830A1 Extension Nipple t2,500")));
        CatalogPdfImportService.CatalogParseResult conflicts =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                204, 100, 100, 260, "T9830A1 Extension Nipple t2,500"),
                        new CatalogPdfImportService.PositionedTextLine(
                                205, 100, 100, 260, "T9830A1 Extension Nipple t2,700")));

        assertTrue(falseCandidate.rows().isEmpty());
        assertEquals(1, duplicates.rows().size(), duplicates.warnings().toString());
        assertEquals(204, duplicates.rows().get(0).sourcePage());
        assertTrue(conflicts.rows().isEmpty());
        assertTrue(conflicts.warnings().get(0).contains("pages 204 and 205"));
        assertTrue(conflicts.warnings().get(0).contains("2500 vs"));
        assertTrue(conflicts.warnings().get(0).contains("2700"));
        assertEquals(conflicts.warnings().size(), conflicts.skippedRows());
    }

    @Test
    void positionedParser_RejectsOAndZeroIdentifierAlternativesWithoutCorrection() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(
                                37, 100, 100, 260, "APC02 Offset Connector t448.00"),
                        new CatalogPdfImportService.PositionedTextLine(
                                38, 100, 100, 260, "APCO2 Offset Connector t448.00")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.skippedRows());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("O vs digit 0"));
        assertTrue(result.warnings().get(0).contains("APC02 on page 37"));
        assertTrue(result.warnings().get(0).contains("APCO2 on page 38"));
    }

    @Test
    void positionedParser_IgnoresStandardsAndExplanatoryTextButKeepsUnpricedProductsBlocked() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositioned(List.of(
                        new CatalogPdfImportService.PositionedTextLine(2, 100, 30, 430,
                                "CPVC Pipes are in SDR11 & SDR13.5, Fittings are in SDR11"),
                        new CatalogPdfImportService.PositionedTextLine(19, 100, 30, 430,
                                "*T&C Apply, For more details please visit www.ashirvad.com. "
                                        + "Claim applicable to select viruses excluding COVID-19. "
                                        + "Feature will vary by model."),
                        new CatalogPdfImportService.PositionedTextLine(24, 100, 30, 110, "IS13592"),
                        new CatalogPdfImportService.PositionedTextLine(24, 110, 30, 110, "IS14735"),
                        new CatalogPdfImportService.PositionedTextLine(37, 100, 30, 100, "APCS2"),
                        new CatalogPdfImportService.PositionedTextLine(37, 110, 30, 220,
                                "The straight connector (APCS2) is used when the spigot"),
                        new CatalogPdfImportService.PositionedTextLine(37, 130, 30, 210,
                                "315, 3-110, L-90°"),
                        new CatalogPdfImportService.PositionedTextLine(37, 150, 30, 160,
                                "APCS2 - Straight")));

        assertTrue(result.rows().isEmpty());
        assertEquals(1, result.warnings().size(), result.warnings().toString());
        assertTrue(result.warnings().get(0).contains("APCS2 - Straight"));
        assertTrue(result.warnings().get(0).contains("no unambiguous price"));
    }

    @Test
    void genericCatalogParser_CollapsesExactDuplicatesAndRejectsConflicts() {
        CatalogPdfImportService.CatalogParseResult duplicates =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                204, "T9830A1 Extension Nipple t2,500"),
                        new CatalogPdfImportService.CatalogPageLine(
                                205, "T9830A1 Extension Nipple t2,500")));

        assertEquals(1, duplicates.rows().size());
        assertEquals(204, duplicates.rows().get(0).sourcePage());

        CatalogPdfImportService.CatalogParseResult conflicts =
                CatalogPdfImportService.CatalogLineParser.parse(List.of(
                        new CatalogPdfImportService.CatalogPageLine(
                                204, "T9830A1 Extension Nipple t2,500"),
                        new CatalogPdfImportService.CatalogPageLine(
                                205, "T9830A1 Extension Nipple t2,700")));

        assertTrue(conflicts.rows().isEmpty());
        assertEquals(1, conflicts.skippedRows());
        assertTrue(conflicts.warnings().get(0).contains("pages 204 and 205"));
        assertTrue(conflicts.warnings().get(0).contains("2500 vs \"Extension Nipple\" at 2700"));
    }

    @Test
    void importCatalog_RejectsPdfWithoutSupportedProductRows() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            pdf = output.toByteArray();
        }

        CatalogPdfImportService service = new CatalogPdfImportService(
                mock(ProductRepository.class),
                mock(CategoryRepository.class));
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.importCatalog(brand, file, reviewToken(pdf, brand.getId())));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        assertTrue(exception.getReason().contains("No supported product rows"));
    }

    @Test
    void importCatalog_DoesNotWriteAnyProductsWhenCandidateRowsAreAmbiguous() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("E8306 Solid Plus Seat Cover t6,650");
                content.newLineAtOffset(0, -20);
                content.showText("T9830A1 Broken Product t5,1x0");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }

        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "ambiguous.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.importCatalog(brand, file, reviewToken(pdf, brand.getId())));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, exception.getStatusCode());
        assertTrue(exception.getReason().contains("stopped before saving products"));
        assertTrue(exception.getReason().contains("Page 1"));
        verifyNoInteractions(products, categories);
    }

    @Test
    void previewCatalog_IsReadOnlyAndListsProposedCreate() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("E8306 Solid Plus Seat Cover t6,650");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }

        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "catalog.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        var preview = service.previewCatalog(brand, file);

        assertEquals(1, preview.createCount());
        assertEquals(0, preview.updateCount());
        assertTrue(preview.importAllowed());
        assertEquals("E8306", preview.items().get(0).sku());
        assertEquals(new BigDecimal("6650"), preview.items().get(0).proposedMrp());
        assertEquals(1, preview.items().get(0).sourcePage());
        assertNull(preview.items().get(0).material());
        assertNull(preview.items().get(0).materialCode());
        assertNull(preview.items().get(0).itemCode());
        assertTrue(preview.items().get(0).isAvailable());
        verify(products).findByStoreIdAndSkuIn(1L, List.of("E8306"));
        verify(products, never()).save(org.mockito.ArgumentMatchers.any());
        verify(categories, never()).save(org.mockito.ArgumentMatchers.any());
        verifyNoInteractions(categories);
    }

    @Test
    void importCatalog_RequiresReviewedFileHashBeforeAnyWrites() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            pdf = output.toByteArray();
        }
        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", pdf);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class, () -> service.importCatalog(brand(), file, null));

        assertEquals(HttpStatus.PRECONDITION_REQUIRED, exception.getStatusCode());
        verifyNoInteractions(products, categories);
    }

    @Test
    void importCatalog_RejectsUnreviewedSkuSelectionBeforeWrites() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("E8306 Solid Plus Seat Cover t6,650");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }
        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "catalog.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.importCatalog(brand, file, reviewToken(pdf, brand.getId()),
                        List.of("UNREVIEWED-SKU"), java.util.Set.of()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verifyNoInteractions(products, categories);
    }

    @Test
    void importCatalog_RejectsUnavailableSkuNotSelectedForImportBeforeWrites() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("E8306 Solid Plus Seat Cover t6,650");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }
        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "catalog.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.importCatalog(brand, file, reviewToken(pdf, brand.getId()),
                        List.of("E8306"), java.util.Set.of("UNREVIEWED-SKU")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(products, categories);
    }

    @Test
    void importCatalog_RejectsFileThatDiffersFromReviewedPreviewWithoutWrites() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            pdf = output.toByteArray();
        }
        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand brand = brand();

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.importCatalog(brand, file, "0".repeat(64)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertTrue(exception.getReason().contains("changed after preview"));
        verifyNoInteractions(products, categories);
    }

    @Test
    void importCatalog_RejectsReviewTokenForDifferentBrandWithoutWrites() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("E8306 Solid Plus Seat Cover t6,650");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }

        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "catalog.pdf", "application/pdf", pdf);
        com.sanitaryware.crm.entity.Brand reviewedBrand = brand();
        com.sanitaryware.crm.entity.Brand differentBrand = brand();
        differentBrand.setId(3L);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.importCatalog(differentBrand, file,
                        reviewToken(pdf, reviewedBrand.getId())));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertTrue(exception.getReason().contains("changed after preview"));
        verifyNoInteractions(products, categories);
    }

    private com.sanitaryware.crm.entity.Brand brand() {
        com.sanitaryware.crm.entity.Brand brand = new com.sanitaryware.crm.entity.Brand();
        brand.setId(2L);
        brand.setStoreId(1L);
        brand.setName("parryware");
        return brand;
    }

    private String reviewToken(byte[] value, Long brandId) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            digest.update(("brand:" + brandId + "\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            return java.util.HexFormat.of().formatHex(digest.digest(value));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithStdPkgAndDashBoxQty() {
        // "1.5 ½ 50 -" -> Size (cm) 1.5, Size (inch) ½, Std Pkg 50, Box Qty -
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("1.5 ½ 50 -");
        assertEquals("½\" (1.5 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithFraction() {
        // "2 ¾ 50 -" -> Size (cm) 2, Size (inch) ¾, Std Pkg 50, Box Qty -
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("2 ¾ 50 -");
        assertEquals("¾\" (2 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithWholeInch() {
        // "2.5 1 25 -" -> Size (cm) 2.5, Size (inch) 1, Std Pkg 25, Box Qty -
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("2.5 1 25 -");
        assertEquals("1\" (2.5 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithMixedFraction() {
        // "3.2 1¼ 15 -" -> Size (cm) 3.2, Size (inch) 1¼, Std Pkg 15, Box Qty -
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("3.2 1¼ 15 -");
        assertEquals("1¼\" (3.2 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithIntegerInchAndPkg() {
        // "5 2 10 -" -> Size (cm) 5, Size (inch) 2, Std Pkg 10, Box Qty -
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("5 2 10 -");
        assertEquals("2\" (5 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_SingleDimensionWithNumericBoxQty() {
        // "1.5 ½ 100 1400" -> Size (cm) 1.5, Size (inch) ½, Std Pkg 100, Box Qty 1400
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("1.5 ½ 100 1400");
        assertEquals("½\" (1.5 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_ReducerCompoundDimension() {
        // "2.0 x 1.5 ¾ x ½ 100 700"
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("2.0 x 1.5 ¾ x ½ 100 700");
        assertEquals("¾ x ½\" (2.0 x 1.5 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_ReducerWithMixedFractionInch() {
        // "4.0 x 3.2 1½ x 1¼ 10 100"
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("4.0 x 3.2 1½ x 1¼ 10 100");
        assertEquals("1½ x 1¼\" (4.0 x 3.2 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_ReducerWithIntegerInch() {
        // "5.0 x 4.0 2 x 1½ 5 80"
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("5.0 x 4.0 2 x 1½ 5 80");
        assertEquals("2 x 1½\" (5.0 x 4.0 cm)", result);
    }

    @Test
    void extractSizeIgnoreQuantity_NullAndEmptyHandledGracefully() {
        assertNull(CatalogPdfImportService.extractSizeIgnoreQuantity(null));
        assertNull(CatalogPdfImportService.extractSizeIgnoreQuantity("   "));
    }

    @Test
    void extractSizeIgnoreQuantity_SizeWithoutQuantities() {
        String result = CatalogPdfImportService.extractSizeIgnoreQuantity("1.5 ½");
        assertEquals("½\" (1.5 cm)", result);
    }

    @Test
    void testParrywareCatalog() {
        java.io.File file = new java.io.File("target/parryware.pdf");
        if (!file.exists()) return;
        try (org.apache.pdfbox.pdmodel.PDDocument document = org.apache.pdfbox.Loader.loadPDF(file)) {
            System.out.println("PARRYWARE PAGES: " + document.getNumberOfPages());
            ProductRepository products = mock(ProductRepository.class);
            CategoryRepository categories = mock(CategoryRepository.class);
            CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
            var result = service.parseGenericCatalogRows(document);
            System.out.println("PARRYWARE ROWS: " + result.rows().size());
            System.out.println("PARRYWARE SKIPPED: " + result.skippedRows());
        } catch (Throwable t) {
            System.err.println("PARRYWARE FAILED WITH: " + t.getClass().getName() + " -> " + t.getMessage());
            t.printStackTrace();
            org.junit.jupiter.api.Assertions.fail(t.getMessage());
        }
    }

    @Test
    void parseCatalogRows_PrefersLegacyNumericEightDigitSkusOverGenericNoise() throws IOException {
        byte[] pdf;
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                content.newLineAtOffset(40, 740);
                content.showText("CPVC Pipes are in SDR11 & SCH40 with M12 Bolts");
                content.newLineAtOffset(0, -24);
                content.showText("Step Over Bend");
                content.newLineAtOffset(0, -16);
                content.showText("1.5 1/2 25 250 70000604 112.00");
                content.newLineAtOffset(0, -16);
                content.showText("2 3/4 10 120 70000605 155.00");
                content.newLineAtOffset(0, -16);
                content.showText("HSN CODE : 39172390");
                content.endText();
            }
            document.save(output);
            pdf = output.toByteArray();
        }

        ProductRepository products = mock(ProductRepository.class);
        CategoryRepository categories = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(products, categories);
        MockMultipartFile file = new MockMultipartFile("file", "flowguard.pdf", "application/pdf", pdf);

        var preview = service.previewCatalog(brand(), file);

        assertEquals(2, preview.createCount(), preview.warnings().toString());
        assertEquals("70000604", preview.items().get(0).sku());
        assertEquals(new BigDecimal("112.00"), preview.items().get(0).proposedMrp());
        assertEquals("39172390", preview.items().get(0).hsnCode());
        assertEquals("70000605", preview.items().get(1).sku());
        assertEquals(new BigDecimal("155.00"), preview.items().get(1).proposedMrp());
    }

    @Test
    void exhaustiveParser_FiltersZeroMrpAndNoiseTokensAndCleansGlyphArtifacts() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositionedCandidates(List.of(
                        new CatalogPdfImportService.PositionedTextLine(6, 100, 40, 220, "2006-2008 Brand Campaign t2,017"),
                        new CatalogPdfImportService.PositionedTextLine(6, 120, 40, 220, "--E bathrooms to Glamourooms t2,000"),
                        new CatalogPdfImportService.PositionedTextLine(19, 140, 40, 220, "180-230MM Vanity"),
                        new CatalogPdfImportService.PositionedTextLine(25, 160, 40, 180, "Inslim 390"),
                        new CatalogPdfImportService.PositionedTextLine(25, 180, 40, 180, "C041J4Y# t10,000"),
                        new CatalogPdfImportService.PositionedTextLine(25, 200, 40, 180, "C041J4Z# # x ) t9,250"),
                        new CatalogPdfImportService.PositionedTextLine(131, 220, 40, 360,
                                "Linea Plus Concealed Cistern Code: \u00A38120991 MRP:t 5,2501-"),
                        new CatalogPdfImportService.PositionedTextLine(27, 240, 40, 200, "T9999A1 Unpriced Product")
                ), List.of(), true);

        assertEquals(3, result.rows().size(), "Expected only 3 valid priced products: " + result.rows());
        assertTrue(result.rows().stream().allMatch(r -> r.mrp() != null && r.mrp().signum() > 0));

        CatalogPdfImportService.CatalogRow r1 = result.rows().stream()
                .filter(r -> r.sku().equals("C041J4Y")).findFirst().orElseThrow();
        assertEquals("Inslim 390", r1.name());
        assertEquals(new BigDecimal("10000"), r1.mrp());

        CatalogPdfImportService.CatalogRow r2 = result.rows().stream()
                .filter(r -> r.sku().equals("C041J4Z")).findFirst().orElseThrow();
        assertEquals("Inslim 390", r2.name());
        assertEquals(new BigDecimal("9250"), r2.mrp());

        CatalogPdfImportService.CatalogRow r3 = result.rows().stream()
                .filter(r -> r.sku().equals("E8120991")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("5250"), r3.mrp());
    }

    @Test
    void assignImagesToProducts_RespectsColumnBoundariesAndLeftAbovePreference() {
        byte[] rightImgBytes = new byte[]{1, 2, 3};
        byte[] belowImgBytes = new byte[]{4, 5, 6};

        CatalogPdfImportService.CatalogParseResult result = CatalogPdfImportService.CatalogLineParser.parsePositioned(
                List.of(
                        new CatalogPdfImportService.PositionedTextLine(1, 150, 120, 200, "SW101 Basin t1,200"),
                        new CatalogPdfImportService.PositionedTextLine(1, 150, 400, 470, "SW202 Closet t3,500")
                ),
                List.of(
                        // Right-column card photo immediately to the left of SW202
                        new CatalogPdfImportService.PositionedImage(1, 310, 115, 75, 85, rightImgBytes),
                        // Next-row image strictly below SW101
                        new CatalogPdfImportService.PositionedImage(1, 120, 235, 70, 70, belowImgBytes)
                ),
                true);

        CatalogPdfImportService.CatalogRow leftRow = result.rows().stream().filter(r -> r.sku().equals("SW101")).findFirst().orElseThrow();
        CatalogPdfImportService.CatalogRow rightRow = result.rows().stream().filter(r -> r.sku().equals("SW202")).findFirst().orElseThrow();

        assertArrayEquals(rightImgBytes, rightRow.imageBytes(), "Right-column product should receive its left-of-card photo");
        assertNull(leftRow.imageBytes(), "Left-column product must not steal right-column or next-row-below photo");
    }

    @Test
    void assignImagesToProducts_SharesWithinSameFamilyGroupOnlyWithoutBleed() {
        byte[] inslimImg = new byte[]{10, 20, 30};

        CatalogPdfImportService.CatalogParseResult result = CatalogPdfImportService.CatalogLineParser.parsePositioned(
                List.of(
                        new CatalogPdfImportService.PositionedTextLine(1, 100, 170, 230, "Inslim 390"),
                        new CatalogPdfImportService.PositionedTextLine(1, 120, 170, 230, "C041J4H t10,000"),
                        new CatalogPdfImportService.PositionedTextLine(1, 170, 170, 230, "C041J4Y Inslim 390 t10,000"),
                        new CatalogPdfImportService.PositionedTextLine(1, 340, 170, 230, "Elegance"),
                        new CatalogPdfImportService.PositionedTextLine(1, 360, 170, 230, "C899K7C t9,250")
                ),
                List.of(
                        new CatalogPdfImportService.PositionedImage(1, 40, 95, 110, 85, inslimImg)
                ),
                true);

        CatalogPdfImportService.CatalogRow firstInslim = result.rows().stream().filter(r -> r.sku().equals("C041J4H")).findFirst().orElseThrow();
        CatalogPdfImportService.CatalogRow variantInslim = result.rows().stream().filter(r -> r.sku().equals("C041J4Y")).findFirst().orElseThrow();
        CatalogPdfImportService.CatalogRow elegance = result.rows().stream().filter(r -> r.sku().equals("C899K7C")).findFirst().orElseThrow();

        assertArrayEquals(inslimImg, firstInslim.imageBytes());
        assertArrayEquals(inslimImg, variantInslim.imageBytes(), "Variant of same product family should share photo");
        assertNull(elegance.imageBytes(), "Unrelated product further down must not inherit Inslim 390 photo");
    }

    @Test
    void legacyCatalogRows_MatchesLeftRightFamiliesOneToOneWithVariantSharing() throws IOException {
        java.awt.image.BufferedImage redImg = new java.awt.image.BufferedImage(48, 48, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.image.BufferedImage blueImg = new java.awt.image.BufferedImage(48, 48, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 48; x++) {
                redImg.setRGB(x, y, 0xCC1111);
                blueImg.setRGB(x, y, 0x1122CC);
            }
        }

        byte[] pdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4);
            doc.addPage(page);
            var redXObj = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, redImg);
            var blueXObj = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, blueImg);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                // Draw left-column product image near y=700 (topY ~ 102) & right-column image near y=700
                cs.drawImage(redXObj, 32, 695, 38, 45);
                cs.drawImage(blueXObj, 312, 695, 38, 45);

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.newLineAtOffset(115, 735);
                cs.showText("Step Over Bend");
                cs.newLineAtOffset(-25, -18);
                cs.showText("1.5 1/2 25 250 70000604 112.00");
                cs.newLineAtOffset(0, -16);
                cs.showText("2 3/4 10 120 70000605 155.00");
                cs.newLineAtOffset(0, -16);
                cs.showText("HSN CODE : 39172390");
                cs.endText();

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.newLineAtOffset(390, 735);
                cs.showText("Cross Tee");
                cs.newLineAtOffset(-25, -18);
                cs.showText("1.5 1/2 50 650 70000583 56.00");
                cs.newLineAtOffset(0, -16);
                cs.showText("HSN CODE : 39172390");
                cs.endText();
            }
            doc.save(out);
            pdf = out.toByteArray();
        }

        CatalogPdfImportService service = new CatalogPdfImportService(mock(ProductRepository.class), mock(CategoryRepository.class));
        try (PDDocument loaded = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            CatalogPdfImportService.CatalogParseResult result = service.parseCatalogRows(loaded);
            assertEquals(3, result.rows().size(), "Expected all 3 legacy variants");

            CatalogPdfImportService.CatalogRow bend1 = result.rows().stream().filter(r -> r.sku().equals("70000604")).findFirst().orElseThrow();
            CatalogPdfImportService.CatalogRow bend2 = result.rows().stream().filter(r -> r.sku().equals("70000605")).findFirst().orElseThrow();
            CatalogPdfImportService.CatalogRow tee = result.rows().stream().filter(r -> r.sku().equals("70000583")).findFirst().orElseThrow();

            assertNotNull(bend1.imageCandidate());
            assertEquals(bend1.imageCandidate(), bend2.imageCandidate(), "Variants in Step Over Bend must share one family photo");
            assertNotNull(tee.imageCandidate());
            assertNotEquals(bend1.imageCandidate(), tee.imageCandidate(), "Right-column Cross Tee must match right-column blue image");
            assertTrue(bend1.imageCandidate().centerX() < 297.5, "Step Over Bend must receive left-column image");
            assertTrue(tee.imageCandidate().centerX() >= 297.5, "Cross Tee must receive right-column image");
        }
    }

    @Test
    void extractImages_ExcludesMarginLogosAndOneByOneMasks_AndValidatesFallbackCrop() throws IOException {
        java.awt.image.BufferedImage oneByOneMask = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
        oneByOneMask.setRGB(0, 0, 0xFFFFFF);
        java.awt.image.BufferedImage realPhoto = new java.awt.image.BufferedImage(48, 48, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.image.BufferedImage logoImg = new java.awt.image.BufferedImage(80, 30, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 48; x++) {
                realPhoto.setRGB(x, y, 0x226688);
            }
        }

        byte[] pdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4); // 595 x 842
            doc.addPage(page);
            var maskX = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, oneByOneMask);
            var realX = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, realPhoto);
            var logoX = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, logoImg);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.drawImage(logoX, 40, 795, 110, 35);       // top margin logo (topY = 12)
                cs.drawImage(logoX, 40, 10, 110, 35);        // bottom footer badge (topY = 797)
                cs.drawImage(maskX, 50, 450, 120, 80);       // 1x1 whiteout mask stretched
                cs.drawImage(realX, 45, 560, 75, 75);        // real mid-page product photo
            }
            doc.save(out);
            pdf = out.toByteArray();
        }

        CatalogPdfImportService service = new CatalogPdfImportService(mock(ProductRepository.class), mock(CategoryRepository.class));
        try (PDDocument loaded = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            List<CatalogPdfImportService.ImageCandidate> extracted = service.extractImages(loaded, Set.of(1));
            assertEquals(1, extracted.size(), "Only real product photo should survive margin logo & 1x1 mask filtering");
            assertEquals(45.0f, extracted.get(0).x(), 1.0f);
        }

        // Verify blank white canvas crop is rejected while drawn fixture box is accepted
        java.awt.image.BufferedImage blankCanvas = new java.awt.image.BufferedImage(400, 400, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = blankCanvas.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 400, 400);
        assertNull(CatalogPdfImportService.refineAndValidatePhotoCrop(blankCanvas, new java.awt.Rectangle(20, 20, 120, 120)));

        g.setColor(java.awt.Color.DARK_GRAY);
        g.fillOval(40, 40, 65, 65);
        g.dispose();
        java.awt.image.BufferedImage validCrop = CatalogPdfImportService.refineAndValidatePhotoCrop(blankCanvas, new java.awt.Rectangle(20, 20, 120, 120));
        assertNotNull(validCrop);
        assertTrue(validCrop.getWidth() >= 60 && validCrop.getHeight() >= 60);
    }

    @Test
    void classifyLegacyCategory_SplitsPipesBrassValvesCementAndFittings() {
        assertEquals("CPVC Pipes", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "Pipe SDR 11 (Class 1) 3 mtr length"));
        assertEquals("CPVC Brass Fittings", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "Male Adaptor Brass Threaded - MABT"));
        assertEquals("CPVC Valves", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "Ball Valve With Union Ends"));
        assertEquals("Solvent Cement & Primer", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "1 Step CPVC Yellow Medium Solvent Cement"));
        assertEquals("Clamps & Washers", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "Powder Coated Metal Clamp"));
        assertEquals("CPVC Fittings", CatalogPdfImportService.classifyLegacyCategory("CPVC PLUMBING SYSTEM", "Step Over Bend"));
    }

    @Test
    void parsePositioned_ExtractsSanitarywareSectionCategoriesAcrossSections() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositionedCandidates(List.of(
                        new CatalogPdfImportService.PositionedTextLine(100, 50, 32, 270, "FLOOR MOUNTED COUPLED CLOSET"),
                        new CatalogPdfImportService.PositionedTextLine(100, 92, 200, 240, "Niagara"),
                        new CatalogPdfImportService.PositionedTextLine(100, 109, 168, 233, "C0293 Closet t6,700"),
                        new CatalogPdfImportService.PositionedTextLine(100, 143, 122, 260, "E8306 Solid Plus Regular Seat Cover t1,500"),
                        new CatalogPdfImportService.PositionedTextLine(100, 283, 32, 325, "WALL HUNG WITH DUAL FLUSH CISTERN"),
                        new CatalogPdfImportService.PositionedTextLine(100, 306, 195, 240, "Verve AM"),
                        new CatalogPdfImportService.PositionedTextLine(100, 322, 189, 240, "C022N Closet t16,400"),
                        new CatalogPdfImportService.PositionedTextLine(25, 51, 32, 180, "COLOR BOWL BASIN"),
                        new CatalogPdfImportService.PositionedTextLine(25, 104, 163, 218, "Inslim 390"),
                        new CatalogPdfImportService.PositionedTextLine(25, 120, 174, 218, "C041J4H t10,000"),
                        new CatalogPdfImportService.PositionedTextLine(35, 51, 32, 220, "PRASEO COLLECTION (MATTE BLACK)"),
                        new CatalogPdfImportService.PositionedTextLine(35, 104, 70, 169, "Single Lever Basin Mixer"),
                        new CatalogPdfImportService.PositionedTextLine(35, 120, 139, 169, "G58147C t6,200")
                ), List.of(), true);

        assertEquals("Floor Mounted Closets", result.rows().stream().filter(r -> r.sku().equals("C0293")).findFirst().orElseThrow().systemName());
        assertEquals("Cisterns & Seat Covers", result.rows().stream().filter(r -> r.sku().equals("E8306")).findFirst().orElseThrow().systemName());
        assertEquals("Wall Hung WC", result.rows().stream().filter(r -> r.sku().equals("C022N")).findFirst().orElseThrow().systemName());
        assertEquals("Wash Basins", result.rows().stream().filter(r -> r.sku().equals("C041J4H")).findFirst().orElseThrow().systemName());
        assertEquals("Faucets & Mixers", result.rows().stream().filter(r -> r.sku().equals("G58147C")).findFirst().orElseThrow().systemName());
    }

    @Test
    void legacyCatalogRows_IgnoresDashTableHeadingsAndExtractsPkgQtyAndGst() throws IOException {
        byte[] pdf;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 11);
                cs.newLineAtOffset(36, 790);
                cs.showText("CPVC PLUMBING SYSTEM");
                cs.newLineAtOffset(0, -25);
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                cs.showText("End Cap (SCH 40)");
                cs.newLineAtOffset(0, -18);
                cs.showText("6.5 2 - - - -");
                cs.newLineAtOffset(0, -18);
                cs.showText("8 3 - - - -");
                cs.newLineAtOffset(0, -18);
                cs.showText("15 6 1 12 70000661 3,042.00");
                cs.newLineAtOffset(0, -18);
                cs.showText("HSN CODE : 39172390");
                cs.endText();
            }
            doc.addPage(page);
            doc.save(out);
            pdf = out.toByteArray();
        }

        ProductRepository productRepository = mock(ProductRepository.class);
        CategoryRepository categoryRepository = mock(CategoryRepository.class);
        CatalogPdfImportService service = new CatalogPdfImportService(productRepository, categoryRepository);
        try (PDDocument loaded = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            CatalogPdfImportService.CatalogParseResult result = service.parseCatalogRows(loaded);
            assertEquals(1, result.rows().size());
            CatalogPdfImportService.CatalogRow row = result.rows().get(0);
            assertEquals("70000661", row.sku());
            assertEquals("End Cap (SCH 40)", row.name());
            assertEquals("6\" (15 cm)", row.size());
            assertEquals("Std. Pkg: 1; Box Qty: 12", row.description());
            assertEquals("CPVC", row.material());
            assertEquals("39172390", row.hsnCode());
        }
    }

    @Test
    void parsePositioned_ExcludesCompatibilityNotesExtractsCardDimensionsColorAndOcrNames() {
        CatalogPdfImportService.CatalogParseResult result =
                CatalogPdfImportService.CatalogLineParser.parsePositionedCandidates(List.of(
                        new CatalogPdfImportService.PositionedTextLine(27, 45, 32, 260, "QUATTRO COLLECTION (SHINY BLACK)"),
                        new CatalogPdfImportService.PositionedTextLine(27, 110, 40, 180, "Ultra High Flow Diverter Upper Trim"),
                        new CatalogPdfImportService.PositionedTextLine(27, 128, 40, 120, "T2385A5* t5,050"),
                        new CatalogPdfImportService.PositionedTextLine(27, 142, 40, 150, "(Compatible With"),
                        new CatalogPdfImportService.PositionedTextLine(27, 154, 40, 110, "G4888A5)"),
                        new CatalogPdfImportService.PositionedTextLine(25, 45, 32, 180, "COLOR BOWL BASIN"),
                        new CatalogPdfImportService.PositionedTextLine(25, 95, 160, 220, "lnslim390"),
                        new CatalogPdfImportService.PositionedTextLine(25, 112, 160, 220, "C041J4H"),
                        new CatalogPdfImportService.PositionedTextLine(25, 126, 150, 250, "(390 x 390 x 140mm)"),
                        new CatalogPdfImportService.PositionedTextLine(25, 140, 160, 215, "t10,000"),
                        new CatalogPdfImportService.PositionedTextLine(25, 195, 160, 215, "C041J4Z#"),
                        new CatalogPdfImportService.PositionedTextLine(25, 209, 155, 240, "x 390 x 140mm)"),
                        new CatalogPdfImportService.PositionedTextLine(25, 222, 160, 215, "t9,250"),
                        new CatalogPdfImportService.PositionedTextLine(92, 50, 32, 180, "ONE PIECE WC S-TRAP"),
                        new CatalogPdfImportService.PositionedTextLine(92, 85, 168, 220, "Apex"),
                        new CatalogPdfImportService.PositionedTextLine(92, 102, 168, 240, "C86A1 (S-220)"),
                        new CatalogPdfImportService.PositionedTextLine(92, 114, 168, 245, "With UF Seat Cover"),
                        new CatalogPdfImportService.PositionedTextLine(92, 128, 168, 220, "t16,490"),
                        new CatalogPdfImportService.PositionedTextLine(92, 150, 168, 235, "C8643 (S-220)"),
                        new CatalogPdfImportService.PositionedTextLine(92, 162, 168, 245, "With UF Seat Cover"),
                        new CatalogPdfImportService.PositionedTextLine(92, 174, 168, 220, "t15,490"),
                        new CatalogPdfImportService.PositionedTextLine(92, 190, 168, 250, "RBD-260MM S-305MM"),
                        new CatalogPdfImportService.PositionedTextLine(100, 109, 168, 260, "C0293 Closet (S-230) t6,700")
                ), List.of(), true);

        org.junit.jupiter.api.Assertions.assertFalse(result.rows().stream().anyMatch(r -> r.sku().equals("G4888A5")),
                "Compatibility-note SKU G4888A5 must not be emitted as a standalone product");
        org.junit.jupiter.api.Assertions.assertFalse(result.rows().stream().anyMatch(r -> r.sku().equals("RBD-260MM") || r.sku().equals("S-305MM")),
                "Rough-in dimension tokens must not be parsed as product SKUs");
        CatalogPdfImportService.CatalogRow upperTrim = result.rows().stream()
                .filter(r -> r.sku().equals("T2385A5")).findFirst().orElseThrow();
        assertEquals("Ultra High Flow Diverter Upper Trim", upperTrim.name());
        assertEquals("Shiny Black", upperTrim.color());
        assertTrue(upperTrim.description() != null && upperTrim.description().contains("Compatible with G4888A5"),
                "Unexpected description: " + upperTrim.description());

        CatalogPdfImportService.CatalogRow inslim1 = result.rows().stream()
                .filter(r -> r.sku().equals("C041J4H")).findFirst().orElseThrow();
        assertEquals("Inslim 390", inslim1.name());
        assertEquals("390 x 390 x 140mm", inslim1.size());

        CatalogPdfImportService.CatalogRow inslimZ = result.rows().stream()
                .filter(r -> r.sku().equals("C041J4Z")).findFirst().orElseThrow();
        assertEquals("Inslim 390", inslimZ.name());

        CatalogPdfImportService.CatalogRow apexVariant = result.rows().stream()
                .filter(r -> r.sku().equals("C8643")).findFirst().orElseThrow();
        assertEquals("Apex", apexVariant.name());
        assertTrue(apexVariant.description() != null && apexVariant.description().contains("With UF Seat Cover"),
                "Unexpected variant description: " + apexVariant.description());

        CatalogPdfImportService.CatalogRow closet = result.rows().stream()
                .filter(r -> r.sku().equals("C0293")).findFirst().orElseThrow();
        assertEquals("Closet (S-230)", closet.name());
    }

    @Test
    void refineAndValidatePhotoCrop_MasksOverlappingTextRegions() {
        java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(300, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = canvas.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 300, 300);
        g.setColor(java.awt.Color.BLACK);
        // Paint dense text-like bars inside text mask box only
        g.fillRect(30, 30, 80, 14);
        g.fillRect(30, 50, 80, 14);
        g.dispose();

        java.awt.Rectangle cropBox = new java.awt.Rectangle(20, 20, 140, 140);
        java.util.List<java.awt.Rectangle> textMasks = java.util.List.of(
                new java.awt.Rectangle(25, 25, 95, 45)
        );
        // When only text ink exists inside masked regions, crop is rejected as non-photo
        assertNull(CatalogPdfImportService.refineAndValidatePhotoCrop(canvas, cropBox, textMasks));

        // Now paint an actual product shape outside the masked text region
        var g2 = canvas.createGraphics();
        g2.setColor(java.awt.Color.DARK_GRAY);
        g2.fillOval(70, 80, 65, 65);
        g2.dispose();
        java.awt.image.BufferedImage cropped = CatalogPdfImportService.refineAndValidatePhotoCrop(canvas, cropBox, textMasks);
        assertNotNull(cropped);
        assertEquals(java.awt.Color.WHITE.getRGB(), cropped.getRGB(5, 5));
    }
}
