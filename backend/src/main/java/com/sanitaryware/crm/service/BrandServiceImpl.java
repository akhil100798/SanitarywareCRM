package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.BrandDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.BrandMapper;
import com.sanitaryware.crm.repository.BrandRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class BrandServiceImpl implements BrandService {

    private final BrandRepository brandRepository;
    private final AuditService auditService;
    private final FileUploadService fileUploadService;

    @Override
    @CacheEvict(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE, allEntries = true)
    public BrandDTO createBrand(BrandDTO brandDTO) {
        String name = normalizedBrandName(brandDTO);
        if (brandRepository.findByName(name).isPresent()) {
            throw new ConflictException("Brand name already exists");
        }
        brandDTO.setName(name);
        Brand brand = BrandMapper.toEntity(brandDTO);
        Brand savedBrand = brandRepository.save(brand);

        auditService.logEvent("CREATE", "BRAND", savedBrand.getId(),
                "Created brand " + savedBrand.getName());

        return BrandMapper.toDTO(savedBrand);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE, allEntries = true)
    public BrandDTO updateBrand(Long id, BrandDTO brandDTO) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        String name = normalizedBrandName(brandDTO);
        brandRepository.findByName(name)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> { throw new ConflictException("Brand name already exists"); });
        brandDTO.setName(name);
        BrandMapper.updateEntity(brand, brandDTO);
        Brand updatedBrand = brandRepository.save(brand);

        auditService.logEvent("UPDATE", "BRAND", updatedBrand.getId(),
                "Updated brand " + updatedBrand.getName());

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
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        return BrandMapper.toDTO(brand);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BrandDTO> getAllBrands() {
        return brandRepository.findAll().stream()
                .map(BrandMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE, key = "'active'")
    public List<BrandDTO> getActiveBrands() {
        // Assuming findByIsActiveTrue exists in Repo, let's check
        return brandRepository.findAll().stream()
                .filter(Brand::getIsActive)
                .map(BrandMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE, allEntries = true)
    public BrandDTO attachCatalog(Long id, MultipartFile file) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        String storageKey = fileUploadService.storeCatalogFile(file, "brand-catalogs/" + id);
        brand.setCatalogFileName(org.springframework.util.StringUtils.cleanPath(file.getOriginalFilename()));
        brand.setCatalogStorageKey(storageKey);
        Brand savedBrand = brandRepository.save(brand);
        auditService.logEvent("UPLOAD_CATALOG", "BRAND", id,
                "Associated catalog " + savedBrand.getCatalogFileName() + " with brand " + savedBrand.getName());
        return BrandMapper.toDTO(savedBrand);
    }

    @Override
    @Transactional(readOnly = true)
    public BrandCatalogFile getCatalog(Long id) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        if (brand.getCatalogStorageKey() == null || brand.getCatalogFileName() == null) {
            throw new ResourceNotFoundException("No catalog is associated with brand: " + brand.getName());
        }
        Resource catalog = fileUploadService.loadFileAsResource(brand.getCatalogStorageKey());
        return new BrandCatalogFile(catalog, brand.getCatalogFileName());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.BRANDS_ACTIVE_CACHE, allEntries = true)
    public void deleteBrand(Long id) {
        Brand brand = brandRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + id));
        brand.setIsActive(false);
        brandRepository.save(brand);

        auditService.logEvent("DEACTIVATE", "BRAND", id,
                "Deactivated brand " + brand.getName());
    }
}
