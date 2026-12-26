package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.PlatformStoreDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.QuotationItem;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.CustomUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushTo95UnitTest {

    @Test
    void orderCalculateTotalSupportsLineItemGstDocumentTaxAndMixedRatesWithoutDoubleTaxing() {
        // 1. Line-item-only GST (document taxPercentage null/0)
        Order lineTaxOrder = new Order();
        lineTaxOrder.setTaxPercentage(null);
        OrderItem item1 = new OrderItem();
        item1.setQuantity(2);
        item1.setUnitPrice(new BigDecimal("500.00"));
        item1.setDiscountPercentage(BigDecimal.ZERO);
        item1.setGstRate(new BigDecimal("18.00"));
        lineTaxOrder.setItems(List.of(item1));
        lineTaxOrder.calculateTotal();
        assertEquals(0, new BigDecimal("1000.00").compareTo(lineTaxOrder.getSubtotal()));
        assertEquals(0, new BigDecimal("180.00").compareTo(lineTaxOrder.getTaxAmount()));
        assertEquals(0, new BigDecimal("1180.00").compareTo(lineTaxOrder.getTotal()));
        assertEquals(0, new BigDecimal("18.00").compareTo(lineTaxOrder.getTaxPercentage()));

        // 2. Explicit document-level taxPercentage (never double-taxed even if item also has gstRate)
        Order docTaxOrder = new Order();
        docTaxOrder.setTaxPercentage(new BigDecimal("18.00"));
        OrderItem item2 = new OrderItem();
        item2.setQuantity(1);
        item2.setUnitPrice(new BigDecimal("1000.00"));
        item2.setDiscountPercentage(BigDecimal.ZERO);
        item2.setGstRate(new BigDecimal("18.00"));
        docTaxOrder.setItems(List.of(item2));
        docTaxOrder.calculateTotal();
        assertEquals(0, new BigDecimal("180.00").compareTo(docTaxOrder.getTaxAmount()));
        assertEquals(0, new BigDecimal("1180.00").compareTo(docTaxOrder.getTotal()));

        // 3. Mixed GST rates (12% + 18%)
        Order mixedOrder = new Order();
        mixedOrder.setTaxPercentage(BigDecimal.ZERO);
        OrderItem m1 = new OrderItem();
        m1.setQuantity(1);
        m1.setUnitPrice(new BigDecimal("1000.00"));
        m1.setDiscountPercentage(BigDecimal.ZERO);
        m1.setGstRate(new BigDecimal("12.00"));
        OrderItem m2 = new OrderItem();
        m2.setQuantity(1);
        m2.setUnitPrice(new BigDecimal("1000.00"));
        m2.setDiscountPercentage(BigDecimal.ZERO);
        m2.setGstRate(new BigDecimal("18.00"));
        mixedOrder.setItems(List.of(m1, m2));
        mixedOrder.calculateTotal();
        assertEquals(0, new BigDecimal("2000.00").compareTo(mixedOrder.getSubtotal()));
        assertEquals(0, new BigDecimal("300.00").compareTo(mixedOrder.getTaxAmount()));
        assertEquals(0, new BigDecimal("2300.00").compareTo(mixedOrder.getTotal()));
        assertEquals(0, new BigDecimal("15.00").compareTo(mixedOrder.getTaxPercentage()));
    }

    @Test
    void quotationCalculateTotalSupportsLineItemGstAndMixedRates() {
        Quotation quote = new Quotation();
        quote.setTaxPercentage(BigDecimal.ZERO);
        QuotationItem q1 = new QuotationItem();
        q1.setQuantity(1);
        q1.setUnitPrice(new BigDecimal("1000.00"));
        q1.setDiscountPercentage(BigDecimal.ZERO);
        q1.setGstRate(new BigDecimal("12.00"));
        QuotationItem q2 = new QuotationItem();
        q2.setQuantity(1);
        q2.setUnitPrice(new BigDecimal("1000.00"));
        q2.setDiscountPercentage(BigDecimal.ZERO);
        q2.setGstRate(new BigDecimal("18.00"));
        quote.setItems(List.of(q1, q2));
        quote.calculateTotal();
        assertEquals(0, new BigDecimal("300.00").compareTo(quote.getTaxAmount()));
        assertEquals(0, new BigDecimal("2300.00").compareTo(quote.getTotal()));
    }

    @Test
    void customUserDetailsServiceCachesAndEvictsProperly() {
        UserRepository userRepo = mock(UserRepository.class);
        User user = new User();
        user.setUsername("cached_admin");
        user.setPassword("hashed");
        user.setRole(User.UserRole.ADMIN);
        user.setIsActive(true);
        user.setStoreId(1L);
        when(userRepo.findByUsername("cached_admin")).thenReturn(Optional.of(user));

        CaffeineCacheManager cacheManager = new CaffeineCacheManager(CacheConfig.USER_DETAILS_CACHE);
        CustomUserDetailsService service = new CustomUserDetailsService(userRepo);
        ReflectionTestUtils.setField(service, "cacheManager", cacheManager);

        UserDetails first = service.loadUserByUsername("cached_admin");
        if (first instanceof org.springframework.security.core.CredentialsContainer container) {
            container.eraseCredentials();
        }
        UserDetails second = service.loadUserByUsername("cached_admin");
        assertEquals(first.getUsername(), second.getUsername());
        assertEquals("hashed", second.getPassword(),
                "eraseCredentials() on a returned copy must never wipe the cached password");
        verify(userRepo, times(1)).findByUsername("cached_admin");

        service.evictUser("cached_admin");
        service.loadUserByUsername("cached_admin");
        verify(userRepo, times(2)).findByUsername("cached_admin");

        service.evictAllUsers();
        service.loadUserByUsername("cached_admin");
        verify(userRepo, times(3)).findByUsername("cached_admin");
    }

    @Test
    void platformStoreServiceListStoresRunsConstantGroupedQueries() {
        StoreRepository storeRepo = mock(StoreRepository.class);
        SystemSettingsRepository settingsRepo = mock(SystemSettingsRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        ProductRepository productRepo = mock(ProductRepository.class);
        OrderRepository orderRepo = mock(OrderRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuditService audit = mock(AuditService.class);

        Store s1 = Store.builder().id(1L).code("S1").name("Store 1").isActive(true).build();
        Store s2 = Store.builder().id(2L).code("S2").name("Store 2").isActive(true).build();
        Store s3 = Store.builder().id(3L).code("S3").name("Store 3").isActive(false).build();
        when(storeRepo.findAll(any(Sort.class))).thenReturn(List.of(s1, s2, s3));
        when(userRepo.countUsersGroupedByStoreId()).thenReturn(List.of());
        when(productRepo.countProductsGroupedByStoreId()).thenReturn(List.of());
        when(orderRepo.countOrdersGroupedByStoreId()).thenReturn(List.of());

        PlatformStoreServiceImpl service = new PlatformStoreServiceImpl(
                storeRepo, settingsRepo, userRepo, productRepo, orderRepo, encoder, audit);

        List<PlatformStoreDTO> stores = service.listStores();
        assertEquals(3, stores.size());
        verify(userRepo, times(1)).countUsersGroupedByStoreId();
        verify(productRepo, times(1)).countProductsGroupedByStoreId();
        verify(orderRepo, times(1)).countOrdersGroupedByStoreId();
        verify(userRepo, times(0)).countByStoreId(any());
        verify(productRepo, times(0)).countByStoreId(any());
        verify(orderRepo, times(0)).countByStoreId(any());
    }
}
