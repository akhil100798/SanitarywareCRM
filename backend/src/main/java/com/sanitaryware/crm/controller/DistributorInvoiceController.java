package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.DistributorInvoiceConfirmRequest;
import com.sanitaryware.crm.dto.DistributorInvoiceDTO;
import com.sanitaryware.crm.dto.DistributorInvoicePreviewResponse;
import com.sanitaryware.crm.service.DistributorInvoicePdfService;
import com.sanitaryware.crm.web.PaginationFactory;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/distributor-invoices")
@RequiredArgsConstructor
public class DistributorInvoiceController {

    private final DistributorInvoicePdfService distributorInvoicePdfService;
    private final PaginationFactory paginationFactory;

    @PostMapping("/preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'WAREHOUSE')")
    public ResponseEntity<DistributorInvoicePreviewResponse> previewInvoice(
            @RequestParam("brandId") Long brandId,
            @RequestParam(value = "distributorId", required = false) Long distributorId,
            @RequestParam(value = "supplierName", required = false) String supplierName,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(
                distributorInvoicePdfService.previewInvoice(brandId, distributorId, supplierName, file));
    }

    @PostMapping("/confirm")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'WAREHOUSE')")
    public ResponseEntity<DistributorInvoiceDTO> confirmInvoice(
            @Valid @RequestBody DistributorInvoiceConfirmRequest request) {
        return new ResponseEntity<>(distributorInvoicePdfService.confirmInvoice(request), HttpStatus.CREATED);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'WAREHOUSE')")
    public ResponseEntity<Page<DistributorInvoiceDTO>> getInvoices(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String[] sort) {
        Pageable pageable = paginationFactory.create(page, size, sort);
        return ResponseEntity.ok(distributorInvoicePdfService.getInvoices(pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'WAREHOUSE')")
    public ResponseEntity<DistributorInvoiceDTO> getInvoiceById(@PathVariable Long id) {
        return ResponseEntity.ok(distributorInvoicePdfService.getInvoiceById(id));
    }
}
