package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.AuditLog;
import com.sanitaryware.crm.repository.AuditLogRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {

    private static final int MAX_DETAILS_LENGTH = 1000;

    private final AuditLogRepository auditLogRepository;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logEvent(String action, String entityType, Long entityId, String details) {
        persistAuditLog(getCurrentUsername(), action, entityType, entityId, details);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logEvent(String actorUsername, String action, String entityType, Long entityId, String details) {
        persistAuditLog(actorUsername, action, entityType, entityId, details);
    }

    private void persistAuditLog(String actorUsername, String action, String entityType, Long entityId, String details) {
        String truncatedDetails = (details != null && details.length() > MAX_DETAILS_LENGTH)
                ? details.substring(0, MAX_DETAILS_LENGTH)
                : details;
        try {
            Long contextStoreId = TenantContext.getStoreId();
            AuditLog auditLog = AuditLog.builder()
                    .storeId(contextStoreId != null ? contextStoreId : 1L)
                    .actorUsername(actorUsername != null ? actorUsername : "system")
                    .action(action)
                    .entityType(entityType)
                    .entityId(entityId)
                    .details(truncatedDetails)
                    .build();
            auditLogRepository.save(auditLog);
            log.info("Audit logged: [{}] {} on {} #{} by {}", action, entityType, entityId, truncatedDetails, actorUsername);
        } catch (Exception e) {
            log.error("Failed to persist audit log for {} #{}: {}", entityType, entityId, e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLog> getAuditLogs(String entityType, Long entityId, Pageable pageable) {
        com.sanitaryware.crm.dto.AuditLogFilterDTO filter = com.sanitaryware.crm.dto.AuditLogFilterDTO.builder()
                .entityType(entityType)
                .entityId(entityId)
                .build();
        return getAuditLogs(filter, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLog> getAuditLogs(com.sanitaryware.crm.dto.AuditLogFilterDTO filter, Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        return auditLogRepository.findAll(
                com.sanitaryware.crm.repository.specification.AuditLogSpecification.withFilters(filter, storeId),
                pageable);
    }

    private String getCurrentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        return "system";
    }
}
