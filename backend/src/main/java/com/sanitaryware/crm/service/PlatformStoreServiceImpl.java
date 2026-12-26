package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.CreatePlatformStoreRequest;
import com.sanitaryware.crm.dto.CreateStoreOwnerRequest;
import com.sanitaryware.crm.dto.PlatformStoreDTO;
import com.sanitaryware.crm.dto.UpdatePlatformStoreRequest;
import com.sanitaryware.crm.dto.UpdateStoreStatusRequest;
import com.sanitaryware.crm.dto.UserAdminDTO;
import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.entity.SystemSettings;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.StoreRepository;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlatformStoreServiceImpl implements PlatformStoreService {

    private final StoreRepository storeRepository;
    private final SystemSettingsRepository systemSettingsRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.sanitaryware.crm.security.CustomUserDetailsService customUserDetailsService;

    @Override
    @Transactional(readOnly = true)
    public List<PlatformStoreDTO> listStores() {
        List<Store> stores = storeRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
        Map<Long, Long> userCounts = userRepository.countUsersGroupedByStoreId().stream()
                .collect(Collectors.toMap(UserRepository.StoreUserCount::getStoreId,
                        UserRepository.StoreUserCount::getCount));
        Map<Long, Long> productCounts = productRepository.countProductsGroupedByStoreId().stream()
                .collect(Collectors.toMap(ProductRepository.StoreProductCount::getStoreId,
                        ProductRepository.StoreProductCount::getCount));
        Map<Long, Long> orderCounts = orderRepository.countOrdersGroupedByStoreId().stream()
                .collect(Collectors.toMap(OrderRepository.StoreOrderCount::getStoreId,
                        OrderRepository.StoreOrderCount::getCount));

        return stores.stream()
                .map(store -> toDTO(
                        store,
                        userCounts.getOrDefault(store.getId(), 0L),
                        productCounts.getOrDefault(store.getId(), 0L),
                        orderCounts.getOrDefault(store.getId(), 0L)))
                .toList();
    }

    @Override
    @Transactional
    public PlatformStoreDTO createStore(CreatePlatformStoreRequest request) {
        String normalizedCode = request.getCode().trim().toUpperCase(Locale.ROOT);
        String cleanName = request.getName().trim();
        String ownerUsername = request.getOwnerUsername().trim();
        String ownerEmail = request.getOwnerEmail().trim().toLowerCase(Locale.ROOT);

        if (storeRepository.existsByCodeIgnoreCase(normalizedCode)) {
            throw new ConflictException("Store code already exists: " + normalizedCode);
        }
        if (userRepository.existsByUsernameIgnoreCase(ownerUsername)) {
            throw new ConflictException("Owner username already exists: " + ownerUsername);
        }
        if (userRepository.existsByEmailIgnoreCase(ownerEmail)) {
            throw new ConflictException("Owner email already exists: " + ownerEmail);
        }

        Store store = storeRepository.saveAndFlush(Store.builder()
                .code(normalizedCode)
                .name(cleanName)
                .gstNumber(trimToNull(request.getGstNumber()))
                .contactEmail(trimToNull(request.getContactEmail()))
                .contactPhone(trimToNull(request.getContactPhone()))
                .isActive(true)
                .build());

        SystemSettings settings = new SystemSettings();
        settings.setStoreId(store.getId());
        settings.setCompanyName(cleanName);
        settings.setGstNumber(store.getGstNumber());
        settings.setEmail(store.getContactEmail());
        settings.setPhone(store.getContactPhone());
        settings.setCurrencySymbol(hasText(request.getCurrencySymbol())
                ? request.getCurrencySymbol().trim()
                : "INR");
        systemSettingsRepository.save(settings);

        User owner = new User();
        owner.setStoreId(store.getId());
        owner.setUsername(ownerUsername);
        owner.setEmail(ownerEmail);
        owner.setPassword(passwordEncoder.encode(request.getOwnerPassword()));
        owner.setFullName(request.getOwnerFullName().trim());
        owner.setPhoneNumber(trimToNull(request.getOwnerPhoneNumber()));
        owner.setRole(User.UserRole.ADMIN);
        owner.setIsActive(true);
        owner.setTotpEnabled(false);
        userRepository.save(owner);

        recordStoreAudit(store.getId(), "CREATE_STORE",
                "Created store " + store.getCode() + " with initial owner " + owner.getUsername());

        return toDTO(store, 1L, 0L, 0L);
    }

    @Override
    @Transactional
    public PlatformStoreDTO updateStore(Long storeId, UpdatePlatformStoreRequest request) {
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Store not found with id: " + storeId));

        store.setName(request.getName().trim());
        store.setGstNumber(trimToNull(request.getGstNumber()));
        store.setContactEmail(trimToNull(request.getContactEmail()));
        store.setContactPhone(trimToNull(request.getContactPhone()));

        Store saved = storeRepository.save(store);
        recordStoreAudit(saved.getId(), "UPDATE_STORE", "Updated store metadata for " + saved.getCode());
        return toDTOWithCounts(saved);
    }

    @Override
    @Transactional
    public PlatformStoreDTO updateStoreStatus(Long storeId, UpdateStoreStatusRequest request) {
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Store not found with id: " + storeId));

        boolean active = Boolean.TRUE.equals(request.getActive());
        store.setIsActive(active);
        Store saved = storeRepository.save(store);
        if (customUserDetailsService != null) {
            customUserDetailsService.evictAllUsers();
        }

        recordStoreAudit(saved.getId(), active ? "ACTIVATE_STORE" : "SUSPEND_STORE",
                (active ? "Activated" : "Suspended") + " store " + saved.getCode());
        return toDTOWithCounts(saved);
    }

    @Override
    @Transactional
    public UserAdminDTO addStoreOwner(Long storeId, CreateStoreOwnerRequest request) {
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Store not found with id: " + storeId));

        String username = request.getUsername().trim();
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("Username already exists: " + username);
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email already exists: " + email);
        }

        User owner = new User();
        owner.setStoreId(store.getId());
        owner.setUsername(username);
        owner.setEmail(email);
        owner.setPassword(passwordEncoder.encode(request.getPassword()));
        owner.setFullName(request.getFullName().trim());
        owner.setPhoneNumber(trimToNull(request.getPhoneNumber()));
        owner.setRole(User.UserRole.ADMIN);
        owner.setIsActive(true);
        owner.setTotpEnabled(false);

        User savedOwner = userRepository.save(owner);
        recordStoreAudit(store.getId(), "ADD_STORE_OWNER",
                "Added owner " + savedOwner.getUsername() + " to store " + store.getCode());
        return UserAdminDTO.from(savedOwner);
    }

    private PlatformStoreDTO toDTOWithCounts(Store store) {
        long users = userRepository.countByStoreId(store.getId());
        long products = productRepository.countByStoreId(store.getId());
        long orders = orderRepository.countByStoreId(store.getId());
        return toDTO(store, users, products, orders);
    }

    private PlatformStoreDTO toDTO(Store store, long userCount, long productCount, long orderCount) {
        return PlatformStoreDTO.builder()
                .id(store.getId())
                .code(store.getCode())
                .name(store.getName())
                .gstNumber(store.getGstNumber())
                .contactEmail(store.getContactEmail())
                .contactPhone(store.getContactPhone())
                .isActive(store.getIsActive())
                .userCount(userCount)
                .productCount(productCount)
                .orderCount(orderCount)
                .createdAt(store.getCreatedAt())
                .updatedAt(store.getUpdatedAt())
                .build();
    }

    private void recordStoreAudit(Long storeId, String action, String details) {
        String actor = resolveCurrentActorUsername();
        Runnable writeAudit = () -> TenantContext.runWithStore(storeId,
                () -> auditService.logEvent(actor, action, "STORE", storeId, details));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeAudit.run();
                }
            });
        } else {
            writeAudit.run();
        }
    }

    private String resolveCurrentActorUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        return "system";
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
