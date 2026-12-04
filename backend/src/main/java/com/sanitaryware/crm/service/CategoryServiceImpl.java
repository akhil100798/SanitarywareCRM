package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.CategoryDTO;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.CategoryMapper;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final AuditService auditService;

    @Override
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId() + ':roots'")
    public CategoryDTO createCategory(CategoryDTO categoryDTO) {
        Long storeId = TenantContext.requireStoreId();
        Category parent = null;
        if (categoryDTO.getParentId() != null) {
            parent = categoryRepository.findByIdAndStoreId(categoryDTO.getParentId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with id: " + categoryDTO.getParentId()));
        }
        Category category = CategoryMapper.toEntity(categoryDTO, parent);
        category.setStoreId(storeId);
        Category savedCategory = categoryRepository.save(category);

        auditService.logEvent("CREATE", "CATEGORY", savedCategory.getId(),
                "Created category " + savedCategory.getName());

        return CategoryMapper.toDTO(savedCategory);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId() + ':roots'")
    public CategoryDTO updateCategory(Long id, CategoryDTO categoryDTO) {
        Long storeId = TenantContext.requireStoreId();
        Category category = categoryRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        
        Category parent = null;
        if (categoryDTO.getParentId() != null) {
            if (categoryDTO.getParentId().equals(id)) {
                throw new IllegalArgumentException("Category cannot be its own parent");
            }
            parent = categoryRepository.findByIdAndStoreId(categoryDTO.getParentId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with id: " + categoryDTO.getParentId()));

            Category current = parent;
            while (current != null) {
                if (current.getId().equals(id)) {
                    throw new IllegalArgumentException("Circular category hierarchy detected");
                }
                current = current.getParent();
            }
        }
        
        CategoryMapper.updateEntity(category, categoryDTO, parent);
        Category updatedCategory = categoryRepository.save(category);

        auditService.logEvent("UPDATE", "CATEGORY", updatedCategory.getId(),
                "Updated category " + updatedCategory.getName());

        return CategoryMapper.toDTO(updatedCategory);
    }

    @Override
    @Transactional(readOnly = true)
    public CategoryDTO getCategoryById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Category category = categoryRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        return CategoryMapper.toDTO(category);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getAllCategories() {
        Long storeId = TenantContext.requireStoreId();
        return categoryRepository.findByStoreId(storeId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getAllCategoriesByBrand(Long brandId) {
        Long storeId = TenantContext.requireStoreId();
        return categoryRepository.findAllCategoriesByBrandIdAndStoreId(brandId, storeId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getActiveCategories() {
        Long storeId = TenantContext.requireStoreId();
        return categoryRepository.findByStoreIdAndIsActiveTrue(storeId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getActiveCategoriesByBrand(Long brandId) {
        Long storeId = TenantContext.requireStoreId();
        return categoryRepository.findActiveCategoriesByBrandIdAndStoreId(brandId, storeId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId() + ':roots'")
    public List<CategoryDTO> getRootCategories() {
        Long storeId = TenantContext.requireStoreId();
        return categoryRepository.findByStoreIdAndParentIsNull(storeId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getSubCategories(Long parentId) {
        Long storeId = TenantContext.requireStoreId();
        Category parent = categoryRepository.findByIdAndStoreId(parentId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with id: " + parentId));
        return parent.getSubCategories().stream()
                .filter(c -> storeId.equals(c.getStoreId()))
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE,
            key = "'store:' + T(com.sanitaryware.crm.security.TenantContext).requireStoreId() + ':roots'")
    public void deleteCategory(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Category category = categoryRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        category.setIsActive(false);
        categoryRepository.save(category);

        auditService.logEvent("DEACTIVATE", "CATEGORY", id,
                "Deactivated category " + category.getName());
    }
}
