package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.BackToBackPoPreviewDTO;
import com.sanitaryware.crm.dto.BoqImportResponseDTO;
import com.sanitaryware.crm.dto.GenerateBackToBackPoRequestDTO;
import com.sanitaryware.crm.dto.PurchaseOrderDTO;
import com.sanitaryware.crm.dto.QuotationDTO;
import com.sanitaryware.crm.service.BackToBackPoService;
import com.sanitaryware.crm.service.BoqImportService;
import com.sanitaryware.crm.service.QuotationService;
import com.sanitaryware.crm.web.PaginationFactory;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/quotations")
public class QuotationController {

    @Autowired
    private QuotationService quotationService;

    @Autowired
    private PaginationFactory paginationFactory;

    @Autowired
    private com.sanitaryware.crm.service.WhatsAppService whatsAppService;

    @Autowired
    private BoqImportService boqImportService;

    @Autowired
    private BackToBackPoService backToBackPoService;

    @GetMapping("/{id}/back-to-back-preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<BackToBackPoPreviewDTO> getBackToBackPreview(@PathVariable Long id) {
        return ResponseEntity.ok(backToBackPoService.getBackToBackPreview(id));
    }

    @PostMapping("/{id}/generate-purchase-orders")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<List<PurchaseOrderDTO>> generatePurchaseOrders(
            @PathVariable Long id,
            @RequestBody(required = false) @Valid GenerateBackToBackPoRequestDTO request) {
        return ResponseEntity.ok(backToBackPoService.generatePurchaseOrders(id, request));
    }

    @PostMapping("/import-boq")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<BoqImportResponseDTO> importBoq(
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(boqImportService.parseAndMatchBoq(file));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<QuotationDTO> createQuotation(@RequestBody @Valid QuotationDTO quotationDTO) {
        return ResponseEntity.ok(quotationService.createQuotation(quotationDTO));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<QuotationDTO> updateQuotation(@PathVariable Long id, @RequestBody @Valid QuotationDTO quotationDTO) {
        return ResponseEntity.ok(quotationService.updateQuotation(id, quotationDTO));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<QuotationDTO> getQuotationById(@PathVariable Long id) {
        return ResponseEntity.ok(quotationService.getQuotationById(id));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<Page<QuotationDTO>> getAllQuotations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String[] sort) {
        Pageable pageable = paginationFactory.create(page, size, sort);
        return ResponseEntity.ok(quotationService.getAllQuotations(pageable));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Void> deleteQuotation(@PathVariable Long id) {
        quotationService.deleteQuotation(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<QuotationDTO> updateStatus(
            @PathVariable Long id,
            @RequestParam String status,
            @RequestParam(required = false) String reason) {
        if (reason != null && !reason.isBlank()) {
            return ResponseEntity.ok(quotationService.updateStatus(id, status, reason));
        }
        return ResponseEntity.ok(quotationService.updateStatus(id, status));
    }

    @GetMapping("/customer/{customerId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<List<QuotationDTO>> getQuotationsByCustomer(@PathVariable Long customerId) {
        return ResponseEntity.ok(quotationService.getQuotationsByCustomer(customerId));
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<byte[]> getQuotationPdf(@PathVariable Long id) {
        byte[] pdf = quotationService.getQuotationPdf(id);
        return ResponseEntity.ok()
                .header("Content-Type", "application/pdf")
                .header("Content-Disposition", "attachment; filename=\"quotation-" + id + ".pdf\"")
                .body(pdf);
    }

    @PostMapping("/{id}/send-whatsapp")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SALES')")
    public ResponseEntity<com.sanitaryware.crm.dto.WhatsAppMessageResponse> sendQuotationWhatsApp(
            @PathVariable Long id,
            @RequestBody(required = false) com.sanitaryware.crm.dto.WhatsAppMessageRequest request) {
        String phone = request != null ? request.getPhoneNumber() : null;
        return ResponseEntity.ok(whatsAppService.sendQuotation(id, phone));
    }
}
