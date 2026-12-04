package com.sanitaryware.crm.service;

import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductImageRepository;
import com.sanitaryware.crm.repository.PurchaseOrderRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class FileDownloadAuthorizationService {

    private final AccessControlService accessControlService;
    private final OrderRepository orderRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ProductImageRepository productImageRepository;

    public void authorizeDownload(String type, String fileName) {
        String relativeType = type;
        Long pathStoreId = null;

        if (type != null && type.startsWith("stores/")) {
            String[] parts = type.split("/", 3);
            if (parts.length < 3) {
                throw new ResourceNotFoundException("File not found");
            }
            try {
                pathStoreId = Long.parseLong(parts[1]);
            } catch (NumberFormatException ex) {
                throw new ResourceNotFoundException("File not found");
            }
            relativeType = parts[2];
        }

        Long currentStoreId = TenantContext.getStoreId();
        if (pathStoreId != null) {
            if (currentStoreId != null && !pathStoreId.equals(currentStoreId)) {
                throw new ResourceNotFoundException("File not found");
            }
        } else if (currentStoreId != null && !Long.valueOf(1L).equals(currentStoreId)) {
            // Unprefixed legacy storage keys belong strictly to Store #1
            throw new ResourceNotFoundException("File not found");
        }

        // Product images are public within their store (no per-user authorization required)
        if ("products".equals(relativeType)) {
            return;
        }

        // Admin and Manager have upload rights and may download managed files within their store
        if (accessControlService.hasManagementAccess()) {
            return; // ADMIN or MANAGER — authorized
        }

        String storedPath = type + "/" + fileName;

        // SALES: may only download files linked to their own orders within their store
        Optional<com.sanitaryware.crm.entity.Order> order = orderRepository.findByBillPadImageUrl(storedPath);
        if (order.isPresent()) {
            if (currentStoreId != null && !currentStoreId.equals(order.get().getStoreId())) {
                throw new ResourceNotFoundException("File not found");
            }
            accessControlService.requireOrderAccess(order.get());
            return;
        }

        Optional<com.sanitaryware.crm.entity.PurchaseOrder> po = purchaseOrderRepository.findByInvoicePdfPath(storedPath);
        if (po.isPresent()) {
            if (currentStoreId != null && !currentStoreId.equals(po.get().getStoreId())) {
                throw new ResourceNotFoundException("File not found");
            }
            accessControlService.requireManagementAccess();
            return;
        }

        String productImageUrl = "/api/files/download/" + storedPath;
        if (productImageRepository.findByImageUrl(productImageUrl).isPresent()) {
            return;
        }

        throw new ResourceNotFoundException("File not found");
    }
}
