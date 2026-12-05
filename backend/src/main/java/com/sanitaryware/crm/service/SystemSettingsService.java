package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.SystemSettingsDTO;
import com.sanitaryware.crm.entity.SystemSettings;
import com.sanitaryware.crm.repository.SystemSettingsRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SystemSettingsService {

    private final SystemSettingsRepository systemSettingsRepository;
    private final AuditService auditService;
    private final StoreCacheEvictor storeCacheEvictor;

    @Cacheable(cacheNames = CacheConfig.SYSTEM_SETTINGS_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId()")
    public SystemSettingsDTO getSettings() {
        return getSettingsForStore(TenantContext.requireStoreId());
    }

    public SystemSettingsDTO getSettingsForStore(Long storeId) {
        SystemSettings settings = systemSettingsRepository.findByStoreId(storeId).orElse(null);
        if (settings == null) {
            settings = SystemSettings.builder()
                    .storeId(storeId)
                    .companyName("My Company")
                    .currencySymbol("₹")
                    .build();
            settings = systemSettingsRepository.save(settings);
        }
        return mapToDTO(settings);
    }

    public SystemSettingsDTO updateSettings(SystemSettingsDTO dto) {
        Long storeId = TenantContext.requireStoreId();
        SystemSettings settings = systemSettingsRepository.findByStoreId(storeId).orElse(null);
        if (settings == null) {
            settings = new SystemSettings();
            settings.setStoreId(storeId);
        }

        settings.setCompanyName(dto.getCompanyName());
        settings.setAddress(dto.getAddress());
        settings.setCity(dto.getCity());
        settings.setState(dto.getState());
        settings.setPincode(dto.getPincode());
        settings.setPhone(dto.getPhone());
        settings.setEmail(dto.getEmail());
        settings.setWebsite(dto.getWebsite());
        settings.setGstNumber(dto.getGstNumber());
        settings.setCurrencySymbol(dto.getCurrencySymbol());
        settings.setLogoUrl(dto.getLogoUrl());

        SystemSettings saved = systemSettingsRepository.save(settings);

        auditService.logEvent("UPDATE", "SYSTEM_SETTINGS", saved.getId(),
                "Updated system settings (Company: " + saved.getCompanyName() + ", Currency: " + saved.getCurrencySymbol() + ")");
        storeCacheEvictor.evictCacheEntryAfterCommit(
                CacheConfig.SYSTEM_SETTINGS_CACHE, "store:" + storeId);

        return mapToDTO(saved);
    }

    private SystemSettingsDTO mapToDTO(SystemSettings entity) {
        return SystemSettingsDTO.builder()
                .id(entity.getId())
                .companyName(entity.getCompanyName())
                .address(entity.getAddress())
                .city(entity.getCity())
                .state(entity.getState())
                .pincode(entity.getPincode())
                .phone(entity.getPhone())
                .email(entity.getEmail())
                .website(entity.getWebsite())
                .gstNumber(entity.getGstNumber())
                .currencySymbol(entity.getCurrencySymbol())
                .logoUrl(entity.getLogoUrl())
                .build();
    }
}
