package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.QuotationDTO;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.QuotationItem;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.QuotationMapper;
import com.sanitaryware.crm.repository.QuotationRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
public class QuotationServiceImpl implements QuotationService {

    @Autowired
    private QuotationRepository quotationRepository;

    @Autowired
    private PdfGeneratorService pdfGeneratorService;

    @Autowired
    private QuotationMapper quotationMapper;

    @Autowired
    private AccessControlService accessControlService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private DiscountResolutionService discountResolutionService;

    @Autowired(required = false)
    private com.sanitaryware.crm.repository.SystemSettingsRepository systemSettingsRepository;

    @Autowired(required = false)
    private com.sanitaryware.crm.repository.StoreRepository storeRepository;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Override
    public QuotationDTO createQuotation(QuotationDTO quotationDTO) {
        Long storeId = TenantContext.requireStoreId();
        validateQuotationDTO(quotationDTO);
        User currentUser = accessControlService.currentUser();
        LocalDate quotationDate = quotationDTO.getQuotationDate() == null ? LocalDate.now() : quotationDTO.getQuotationDate();
        List<DiscountResolutionService.DiscountCapOverride> discountOverrides = discountResolutionService.validateDiscounts(
                storeId, quotationDTO.getCustomerId(), quotationDate,
                discountLines(quotationDTO.getItems()), currentUser);
        
        Quotation quotation = quotationMapper.toEntity(quotationDTO);
        quotation.setStoreId(storeId);
        
        // Set quotation number if not provided
        if (quotation.getQuotationNumber() == null || quotation.getQuotationNumber().isEmpty()) {
            quotation.setQuotationNumber(generateQuotationNumber());
        }
        if (quotation.getQuotationDate() == null) {
            quotation.setQuotationDate(LocalDate.now());
        }

        if (quotation.getShareToken() == null || quotation.getShareToken().isBlank()) {
            quotation.setShareToken(UUID.randomUUID().toString());
        }

        // Set creator
        quotation.setCreatedBy(currentUser);

        // Map items
        if (quotationDTO.getItems() != null) {
            List<QuotationItem> items = quotationDTO.getItems().stream()
                    .map(itemDTO -> quotationMapper.toItemEntity(itemDTO, quotation))
                    .collect(Collectors.toList());
            quotation.setItems(items);
        }

        quotation.calculateTotal();
        Quotation savedQuotation = quotationRepository.save(quotation);

        auditService.logEvent("CREATE", "QUOTATION", savedQuotation.getId(),
                "Created quotation " + savedQuotation.getQuotationNumber() + " with total Rs. " + savedQuotation.getTotal());
        discountResolutionService.auditOverrides(auditService, "QUOTATION", savedQuotation.getId(), discountOverrides);

        return quotationMapper.toDTO(savedQuotation);
    }

    @Override
    public QuotationDTO updateQuotation(Long id, QuotationDTO quotationDTO) {
        validateQuotationDTO(quotationDTO);

        Quotation existingQuotation = lockedQuotation(id);
        accessControlService.requireQuotationAccess(existingQuotation);

        if (existingQuotation.getStatus() == Quotation.QuotationStatus.CONVERTED) {
            throw new IllegalArgumentException("Cannot update a quotation that has already been converted to an order");
        }
        if (existingQuotation.getStatus() == Quotation.QuotationStatus.REJECTED) {
            throw new IllegalArgumentException("Cannot update a rejected quotation");
        }

        Long storeId = TenantContext.requireStoreId();
        User currentUser = accessControlService.currentUser();
        LocalDate quotationDate = quotationDTO.getQuotationDate() != null
                ? quotationDTO.getQuotationDate()
                : existingQuotation.getQuotationDate();
        Long customerId = quotationDTO.getCustomerId() != null
                ? quotationDTO.getCustomerId()
                : existingQuotation.getCustomer().getId();
        List<DiscountResolutionService.DiscountCapOverride> discountOverrides = discountResolutionService.validateDiscounts(
                storeId, customerId, quotationDate, discountLines(quotationDTO.getItems()), currentUser);

        quotationMapper.updateEntity(existingQuotation, quotationDTO);

        // Update items
        if (quotationDTO.getItems() != null) {
            existingQuotation.getItems().clear();
            List<QuotationItem> updatedItems = quotationDTO.getItems().stream()
                    .map(itemDTO -> quotationMapper.toItemEntity(itemDTO, existingQuotation))
                    .collect(Collectors.toList());
            existingQuotation.getItems().addAll(updatedItems);
        }

        existingQuotation.calculateTotal();
        Quotation updatedQuotation = quotationRepository.save(existingQuotation);

        auditService.logEvent("UPDATE", "QUOTATION", updatedQuotation.getId(),
                "Updated quotation " + updatedQuotation.getQuotationNumber() + " (total Rs. " + updatedQuotation.getTotal() + ")");
        discountResolutionService.auditOverrides(auditService, "QUOTATION", updatedQuotation.getId(), discountOverrides);

        return quotationMapper.toDTO(updatedQuotation);
    }

    @Override
    public QuotationDTO getQuotationById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Quotation quotation = quotationRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + id));
        accessControlService.requireQuotationAccess(quotation);
        if (quotation.getShareToken() == null || quotation.getShareToken().isBlank()) {
            quotation.setShareToken(UUID.randomUUID().toString());
            quotation = quotationRepository.save(quotation);
        }
        return quotationMapper.toDTO(quotation);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<QuotationDTO> getAllQuotations(Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        User currentUser = accessControlService.currentUser();
        Page<Quotation> page = accessControlService.isSales(currentUser)
                ? quotationRepository.findByStoreIdAndCreatedByUsername(storeId, currentUser.getUsername(), pageable)
                : quotationRepository.findByStoreId(storeId, pageable);
        java.util.Map<Long, List<QuotationItem>> itemsByQuotationId = batchLoadQuotationItems(page.getContent());
        return page.map(q -> quotationMapper.toDTO(q, itemsByQuotationId.getOrDefault(q.getId(), List.of())));
    }

    private java.util.Map<Long, List<QuotationItem>> batchLoadQuotationItems(List<Quotation> quotations) {
        if (quotations == null || quotations.isEmpty()) {
            return java.util.Map.of();
        }
        List<Long> ids = quotations.stream().map(Quotation::getId).toList();
        return quotationRepository.findItemsWithProductByQuotationIds(ids).stream()
                .collect(Collectors.groupingBy(item -> item.getQuotation().getId()));
    }

    @Override
    public void deleteQuotation(Long id) {
        Quotation quotation = lockedQuotation(id);
        accessControlService.requireQuotationAccess(quotation);

        if (quotation.getStatus() == Quotation.QuotationStatus.CONVERTED) {
            throw new com.sanitaryware.crm.exception.ConflictException("Cannot delete a quotation that has already been converted to an order");
        }

        quotationRepository.delete(quotation);

        auditService.logEvent("DELETE", "QUOTATION", id,
                "Deleted quotation " + quotation.getQuotationNumber());
    }

    @Override
    public QuotationDTO updateStatus(Long id, String status) {
        return updateStatus(id, status, null);
    }

    @Override
    public QuotationDTO updateStatus(Long id, String status, String reason) {
        Quotation quotation = lockedQuotation(id);
        accessControlService.requireQuotationAccess(quotation);
        
        Quotation.QuotationStatus newStatus = Quotation.QuotationStatus.valueOf(status.toUpperCase());
        if (quotation.getStatus() == Quotation.QuotationStatus.CONVERTED && newStatus != Quotation.QuotationStatus.CONVERTED) {
            throw new IllegalArgumentException("Cannot change status of a converted quotation");
        }

        quotation.setStatus(newStatus);
        if (reason != null && !reason.trim().isEmpty()) {
            String trimmedReason = reason.trim();
            quotation.setNotes((quotation.getNotes() != null && !quotation.getNotes().isEmpty() ? quotation.getNotes() + " | " : "") + "Reason: " + trimmedReason);
        }
        Quotation saved = quotationRepository.save(quotation);

        auditService.logEvent("STATUS_CHANGE", "QUOTATION", id,
                "Changed status of quotation " + quotation.getQuotationNumber() + " to " + newStatus + (reason != null && !reason.trim().isEmpty() ? " (Reason: " + reason.trim() + ")" : ""));

        return quotationMapper.toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuotationDTO> getQuotationsByCustomer(Long customerId) {
        Long storeId = TenantContext.requireStoreId();
        User currentUser = accessControlService.currentUser();
        List<Quotation> quotations = accessControlService.isSales(currentUser)
                ? quotationRepository.findByStoreIdAndCustomerIdAndCreatedByUsername(storeId, customerId, currentUser.getUsername())
                : quotationRepository.findByStoreIdAndCustomerId(storeId, customerId);
        java.util.Map<Long, List<QuotationItem>> itemsByQuotationId = batchLoadQuotationItems(quotations);
        return quotations.stream()
                .map(q -> quotationMapper.toDTO(q, itemsByQuotationId.getOrDefault(q.getId(), List.of())))
                .collect(Collectors.toList());
    }

    @Override
    public String generateQuotationNumber() {
        Long storeId = TenantContext.requireStoreId();
        LocalDateTime now = LocalDateTime.now();
        String prefix = "QTN-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        for (int attempts = 0; attempts < 10; attempts++) {
            String random = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            String candidate = prefix + "-" + random;
            if (quotationRepository.findByQuotationNumberAndStoreId(candidate, storeId).isEmpty()) {
                return candidate;
            }
        }
        return prefix + "-" + now.format(DateTimeFormatter.ofPattern("HHmmssSSS"));
    }

    @Override
    @Transactional
    public byte[] getQuotationPdf(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Quotation quotation = quotationRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + id));
        accessControlService.requireQuotationAccess(quotation);
        if (quotation.getShareToken() == null || quotation.getShareToken().isBlank()) {
            quotation.setShareToken(UUID.randomUUID().toString());
            quotation = quotationRepository.save(quotation);
        }
        return pdfGeneratorService.generateQuotationPdf(quotation);
    }

    @Override
    @Transactional
    public QuotationDTO getQuotationByShareToken(String shareToken) {
        if (shareToken == null || shareToken.trim().isEmpty()) {
            throw new ResourceNotFoundException("Invalid or missing quotation share token");
        }
        Quotation quotation = quotationRepository.findByShareToken(shareToken)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found for share token: " + shareToken));
        return toPortalDTO(quotation);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] getQuotationPdfByShareToken(String shareToken) {
        if (shareToken == null || shareToken.trim().isEmpty()) {
            throw new ResourceNotFoundException("Invalid or missing quotation share token");
        }
        Quotation quotation = quotationRepository.findByShareToken(shareToken)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found for share token: " + shareToken));
        return pdfGeneratorService.generateQuotationPdf(quotation);
    }

    @Override
    @Transactional
    public QuotationDTO acceptQuotationByShareToken(String shareToken) {
        if (shareToken == null || shareToken.trim().isEmpty()) {
            throw new ResourceNotFoundException("Invalid or missing quotation share token");
        }
        Quotation quotation = quotationRepository.findByShareTokenForUpdate(shareToken)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found for share token: " + shareToken));
        entityManager.refresh(quotation, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

        if (quotation.getStatus() == Quotation.QuotationStatus.REJECTED) {
            throw new com.sanitaryware.crm.exception.ConflictException("Cannot accept a rejected quotation");
        }
        if (quotation.getStatus() == Quotation.QuotationStatus.EXPIRED
                || (quotation.getValidUntil() != null && quotation.getValidUntil().isBefore(java.time.LocalDate.now()))) {
            throw new com.sanitaryware.crm.exception.ConflictException("Cannot accept an expired quotation");
        }
        if (quotation.getStatus() == Quotation.QuotationStatus.CONVERTED) {
            throw new com.sanitaryware.crm.exception.ConflictException("Quotation has already been converted to an order");
        }

        quotation.setStatus(Quotation.QuotationStatus.ACCEPTED);
        Quotation saved = quotationRepository.save(quotation);

        TenantContext.runWithStore(saved.getStoreId(), () ->
                auditService.logEvent("PORTAL_ACCEPT", "QUOTATION", saved.getId(),
                        "Customer accepted quotation " + saved.getQuotationNumber() + " via self-service portal"));

        return toPortalDTO(saved);
    }

    private QuotationDTO toPortalDTO(Quotation quotation) {
        QuotationDTO dto = quotationMapper.toDTO(quotation);
        if (dto != null) {
            dto.setCustomerId(null);
            dto.setCreatedById(null);
            dto.setCreatedByName(null);
            if (dto.getItems() != null) {
                dto.getItems().forEach(item -> item.setStockQuantity(null));
            }
            dto.setStoreName(resolveStoreName(quotation.getStoreId()));
        }
        return dto;
    }

    private String resolveStoreName(Long storeId) {
        if (storeId == null) {
            return null;
        }
        if (systemSettingsRepository != null) {
            String companyName = systemSettingsRepository.findByStoreId(storeId)
                    .map(com.sanitaryware.crm.entity.SystemSettings::getCompanyName)
                    .filter(name -> name != null && !name.isBlank())
                    .map(String::trim)
                    .orElse(null);
            if (companyName != null) {
                return companyName;
            }
        }
        if (storeRepository != null) {
            return storeRepository.findById(storeId)
                    .map(com.sanitaryware.crm.entity.Store::getName)
                    .filter(name -> name != null && !name.isBlank())
                    .map(String::trim)
                    .orElse(null);
        }
        return null;
    }

    private Quotation lockedQuotation(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Quotation quotation = quotationRepository.findByIdAndStoreIdForUpdate(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + id));
        entityManager.refresh(quotation, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return quotation;
    }

    private List<DiscountResolutionService.DiscountLine> discountLines(List<QuotationDTO.QuotationItemDTO> items) {
        if (items == null) return List.of();
        return items.stream()
                .map(item -> new DiscountResolutionService.DiscountLine(item.getProductId(), item.getDiscountPercentage()))
                .collect(Collectors.toList());
    }

    private void validateQuotationDTO(QuotationDTO quotationDTO) {
        if (quotationDTO.getItems() == null || quotationDTO.getItems().isEmpty()) {
            throw new IllegalArgumentException("Quotation must contain at least one item");
        }
        if (quotationDTO.getValidUntil() != null && quotationDTO.getValidUntil().isBefore(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("Quotation validUntil date cannot be in the past");
        }
        if (quotationDTO.getDiscount() != null && quotationDTO.getDiscount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Quotation discount cannot be negative");
        }
        for (QuotationDTO.QuotationItemDTO item : quotationDTO.getItems()) {
            if (item.getQuantity() != null && item.getQuantity() < 1) {
                throw new IllegalArgumentException("Quantity must be at least 1");
            }
            if (item.getDiscountPercentage() != null) {
                if (item.getDiscountPercentage().compareTo(BigDecimal.ZERO) < 0
                        || item.getDiscountPercentage().compareTo(BigDecimal.valueOf(100)) > 0) {
                    throw new IllegalArgumentException("Discount percentage must be between 0 and 100");
                }
            }
        }
    }
}
