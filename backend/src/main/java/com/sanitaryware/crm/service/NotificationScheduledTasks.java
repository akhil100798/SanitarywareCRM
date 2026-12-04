package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "notifications.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class NotificationScheduledTasks {

    private final NotificationService notificationService;

    @Autowired(required = false)
    private StoreRepository storeRepository;

    /**
     * Daily morning payment-due reminder scheduler (default 9:30 AM every day)
     */
    @Scheduled(cron = "${notifications.reminders.cron:0 30 9 * * *}")
    public void runDailyPaymentReminders() {
        log.info("Running automated scheduled payment-due reminder task...");
        runAcrossActiveStores("payment reminder", notificationService::triggerPaymentDueReminders);
    }

    /**
     * Daily inventory threshold scanner for low stock warnings (default 10:00 AM every day)
     */
    @Scheduled(cron = "${notifications.low-stock.cron:0 0 10 * * *}")
    public void runDailyLowStockScan() {
        log.info("Running automated scheduled low-stock inventory scan...");
        runAcrossActiveStores("low-stock inventory scan", notificationService::triggerLowStockAlerts);
    }

    private void runAcrossActiveStores(String taskLabel, Runnable action) {
        List<Long> storeIds = storeRepository != null
                ? storeRepository.findByIsActiveTrue().stream().map(Store::getId).toList()
                : List.of(1L);
        for (Long storeId : storeIds) {
            try {
                TenantContext.runWithStore(storeId, action);
            } catch (Exception e) {
                log.error("Automated {} cron failed safely for store {}: {}", taskLabel, storeId, e.getMessage());
            }
        }
    }
}
