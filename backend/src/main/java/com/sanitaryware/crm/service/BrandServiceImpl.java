package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.BrandDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.CatalogVersion;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.BrandMapper;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CatalogVersionRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class BrandServiceImpl implements BrandService {

    private final BrandRepository brandRepository;
    private final AuditService auditService;
    private final FileUploadService fileUploadService;
    private final StoreCacheEvictor storeCacheEvictor;
    private final CatalogVersionRepository catalogVersionRepository;

    private void evictActiveBrands(Long storeId) {
        storeCacheEvictor.evictCacheEntryAfterCommit(
                CacheConfig.BRANDS_ACTIVE_CACHE, "store:" + storeId + ":active");
    }

    @Override
    public BrandDTO createBrand(BrandDTO brandDTO) {
        Long storeId = TenantContext.requireStoreId();
        String name = normalizedBrandName(brandDTO);
        if (brandRepository.findByNameAndStoreId(name, storeId).isPresent()) {
            throw new ConflictException("Brand name already exists");
        }
        brandDTO.setName(name);
        Brand brand = BrandMapper.toEntity(brandDTO);
        brand.setStoreId(storeId);
        Brand savedBrand = brandRepository.save(brand);

        auditService.logEvent("CREATE", "BRAND", savedBrand.getId(),
                "Created brand " + savedBrand.getName());
        evictActiveBrands(storeId);

        return BrandMapper.toDTO(savedBrand);
    }

    @Override
    public BrandDTO updateBrand(Long id, BrandDTO brandDTO) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        String name = normalizedBrandName(brandDTO);
        brandRepository.findByNameAndStoreId(name, storeId)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> { throw new ConflictException("Brand name already exists"); });
        brandDTO.setName(name);
        BrandMapper.updateEntity(brand, brandDTO);
        Brand updatedBrand = brandRepository.save(brand);

        auditService.logEvent("UPDATE", "BRAND", updatedBrand.getId(),
                "Updated brand " + updatedBrand.getName());
        evictActiveBrands(storeId);

        return BrandMapper.toDTO(updatedBrand);
    }

    private String normalizedBrandName(BrandDTO brandDTO) {
        if (brandDTO == null || brandDTO.getName() == null) {
            throw new BusinessValidationException("Brand name is required");
        }
        String name = brandDTO.getName().trim();
        if (name.isEmpty()) {
            throw new BusinessValidationException("Brand name is required");
        }
        return name;
    }

    @Override
    @Transactional(readOnly = true)
    public BrandDTO getBrandById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        return BrandMapper.toDTO(brand);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BrandDTO> getAllBrands() {
        Long storeId = TenantContext.requireStoreId();
        return brandRepository.findByStoreId(storeId).stream()
                .map(BrandMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId() + ':active'")
    public List<BrandDTO> getActiveBrands() {
        Long storeId = TenantContext.requireStoreId();
        return brandRepository.findByStoreIdAndIsActiveTrue(storeId).stream()
                .map(BrandMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    public BrandDTO attachCatalog(Long id, MultipartFile file) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        String storageKey = fileUploadService.storeCatalogFile(file, "brand-catalogs/" + id);
        String cleanedFileName = org.springframework.util.StringUtils.cleanPath(
                file.getOriginalFilename() != null ? file.getOriginalFilename() : "catalog.pdf");
        brand.setCatalogFileName(cleanedFileName);
        brand.setCatalogStorageKey(storageKey);
        Brand savedBrand = brandRepository.save(brand);

        if (catalogVersionRepository != null) {
            String baseTag = cleanedFileName.replaceFirst("(?i)\\.pdf$", "");
            CatalogVersion version = CatalogVersion.builder()
                    .storeId(storeId)
                    .brand(savedBrand)
                    .fileName(cleanedFileName)
                    .versionTag(savedBrand.getName() + " - " + baseTag)
                    .sha256(computeFileSha256(file, cleanedFileName))
                    .totalProducts(0)
                    .createdCount(0)
                    .updatedCount(0)
                    .status("ACTIVE")
                    .build();
            catalogVersionRepository.save(version);
        }

        auditService.logEvent("UPLOAD_CATALOG", "BRAND", id,
                "Associated catalog " + savedBrand.getCatalogFileName() + " with brand " + savedBrand.getName());
        evictActiveBrands(storeId);
        return BrandMapper.toDTO(savedBrand);
    }

    private String computeFileSha256(MultipartFile file, String fallbackSeed) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = file.getBytes();
            byte[] hash = digest.digest(bytes != null && bytes.length > 0
                    ? bytes
                    : fallbackSeed.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            return String.format("%064x", fallbackSeed.hashCode());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public BrandCatalogFile getCatalog(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        if (brand.getCatalogStorageKey() == null || brand.getCatalogFileName() == null) {
            throw new ResourceNotFoundException("No catalog is associated with brand: " + brand.getName());
        }
        Resource catalog = fileUploadService.loadFileAsResource(brand.getCatalogStorageKey());
        return new BrandCatalogFile(catalog, brand.getCatalogFileName());
    }

    @Override
    public void deleteBrand(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Brand brand = brandRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        brand.setIsActive(false);
        brandRepository.save(brand);

        auditService.logEvent("DEACTIVATE", "BRAND", id,
                "Deactivated brand " + brand.getName());
        evictActiveBrands(storeId);
    }
}
