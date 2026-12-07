package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.NotificationDispatchLog;
import com.sanitaryware.crm.repository.NotificationDispatchLogRepository;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationDispatchLogRepository dispatchLogRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private List<ProductRepository.LowStockSummaryRow> buildLowStockRows(int count) {
        List<ProductRepository.LowStockSummaryRow> rows = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            final long id = i;
            final String sku = "SKU-" + i;
            final String name = "Product " + i;
            final int qty = i % 9;
            rows.add(new ProductRepository.LowStockSummaryRow() {
                @Override
                public Long getId() {
                    return id;
                }

                @Override
                public String getSku() {
                    return sku;
                }

                @Override
                public String getName() {
                    return name;
                }

                @Override
                public Integer getStockQuantity() {
                    return qty;
                }
            });
        }
        return rows;
    }

    @Test
    void triggerLowStockAlerts_500Products_PersistsSingleConsolidatedDigestWithoutEntityBatching() {
        TenantContext.setStoreId(7L);
        ReflectionTestUtils.setField(notificationService, "adminNotificationEmail", "ops@store7.test");

        List<ProductRepository.LowStockSummaryRow> lowStockRows = buildLowStockRows(500);
        when(productRepository.findLowStockSummaryByStoreId(7L)).thenReturn(lowStockRows);
        when(productRepository.countByStoreId(7L)).thenReturn(550L);
        when(dispatchLogRepository.save(any(NotificationDispatchLog.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = notificationService.triggerLowStockAlerts();

        assertEquals(500, result.get("alertsSent"));
        assertEquals(500, result.get("lowStockCount"));
        assertEquals(550L, result.get("productsChecked"));

        ArgumentCaptor<NotificationDispatchLog> logCaptor = ArgumentCaptor.forClass(NotificationDispatchLog.class);
        verify(dispatchLogRepository, times(1)).save(logCaptor.capture());
        verify(dispatchLogRepository, never()).saveAll(anyList());
        verify(productRepository, never()).findByStoreId(7L);
        verify(productRepository, never()).findByStoreIdAndStockQuantityLessThan(7L, 10);

        NotificationDispatchLog digest = logCaptor.getValue();
        assertEquals(7L, digest.getStoreId());
        assertEquals("LOW_STOCK", digest.getNotificationType());
        assertEquals("SIMULATED", digest.getDeliveryStatus());
        assertEquals("LOW-STOCK-DIGEST-500", digest.getReferenceNumber());
        assertTrue(digest.getSubject().contains("500 products below threshold"));
        assertTrue(digest.getMessageContent().contains("...and 450 more products."));
    }

    @Test
    void triggerLowStockAlerts_WithConfiguredMailer_DispatchesConsolidatedDigestAsynchronously() {
        TenantContext.setStoreId(9L);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        ReflectionTestUtils.setField(notificationService, "mailSender", mailSender);
        ReflectionTestUtils.setField(notificationService, "mailUsername", "alerts@hydrosleek.in");
        ReflectionTestUtils.setField(notificationService, "adminNotificationEmail", "owner@store9.test");

        List<ProductRepository.LowStockSummaryRow> lowStockRows = buildLowStockRows(500);
        when(productRepository.findLowStockSummaryByStoreId(9L)).thenReturn(lowStockRows);
        when(productRepository.countByStoreId(9L)).thenReturn(600L);
        when(dispatchLogRepository.save(any(NotificationDispatchLog.class))).thenAnswer(inv -> {
            NotificationDispatchLog entry = inv.getArgument(0);
            if (entry.getId() == null) {
                entry.setId(991L);
            }
            return entry;
        });
        when(dispatchLogRepository.findByIdAndStoreId(991L, 9L)).thenReturn(Optional.of(
                NotificationDispatchLog.builder()
                        .id(991L)
                        .storeId(9L)
                        .channel("EMAIL")
                        .recipient("owner@store9.test")
                        .notificationType("LOW_STOCK")
                        .deliveryStatus("QUEUED")
                        .build()
        ));

        Map<String, Object> result = notificationService.triggerLowStockAlerts();

        assertEquals(500, result.get("alertsSent"));
        verify(mailSender, timeout(3000).times(1)).send(any(SimpleMailMessage.class));
        verify(dispatchLogRepository, timeout(3000).atLeast(2)).save(any(NotificationDispatchLog.class));
    }
}
