package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.NotificationDispatchLog;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.repository.NotificationDispatchLogRepository;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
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

    @Test
    void triggerLowStockAlerts_BatchesDispatchLogsInSingleSaveAllCall() {
        TenantContext.setStoreId(7L);

        Brand brand = new Brand();
        brand.setName("Jaquar");
        Category category = new Category();
        category.setName("Faucets");

        List<Product> lowStock = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            Product p = new Product();
            p.setId((long) i);
            p.setStoreId(7L);
            p.setSku("SKU-" + i);
            p.setName("Product " + i);
            p.setStockQuantity(3);
            p.setBrand(brand);
            p.setCategory(category);
            lowStock.add(p);
        }

        when(productRepository.findByStoreIdAndStockQuantityLessThan(7L, 10)).thenReturn(lowStock);
        when(productRepository.countByStoreId(7L)).thenReturn(500L);
        when(dispatchLogRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> result = notificationService.triggerLowStockAlerts();

        assertEquals(50, result.get("alertsSent"));
        assertEquals(50, result.get("lowStockCount"));
        assertEquals(500L, result.get("productsChecked"));

        verify(dispatchLogRepository, times(1)).saveAll(anyList());
        verify(dispatchLogRepository, never()).save(org.mockito.ArgumentMatchers.any(NotificationDispatchLog.class));
        verify(productRepository, never()).findByStoreId(7L);
    }
}
