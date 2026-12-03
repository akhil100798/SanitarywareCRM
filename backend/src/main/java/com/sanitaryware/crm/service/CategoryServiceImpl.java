package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.CategoryDTO;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.CategoryMapper;
import com.sanitaryware.crm.repository.CategoryRepository;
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
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE, allEntries = true)
    public CategoryDTO createCategory(CategoryDTO categoryDTO) {
        Category parent = null;
        if (categoryDTO.getParentId() != null) {
            parent = categoryRepository.findById(categoryDTO.getParentId())
                    .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with id: " + categoryDTO.getParentId()));
        }
        Category category = CategoryMapper.toEntity(categoryDTO, parent);
        Category savedCategory = categoryRepository.save(category);

        auditService.logEvent("CREATE", "CATEGORY", savedCategory.getId(),
                "Created category " + savedCategory.getName());

        return CategoryMapper.toDTO(savedCategory);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE, allEntries = true)
    public CategoryDTO updateCategory(Long id, CategoryDTO categoryDTO) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        
        Category parent = null;
        if (categoryDTO.getParentId() != null) {
            if (categoryDTO.getParentId().equals(id)) {
                throw new IllegalArgumentException("Category cannot be its own parent");
            }
            parent = categoryRepository.findById(categoryDTO.getParentId())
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
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        return CategoryMapper.toDTO(category);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getAllCategories() {
        return categoryRepository.findAll().stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getAllCategoriesByBrand(Long brandId) {
        return categoryRepository.findAllCategoriesByBrandId(brandId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getActiveCategories() {
        return categoryRepository.findAll().stream()
                .filter(Category::getIsActive)
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getActiveCategoriesByBrand(Long brandId) {
        return categoryRepository.findActiveCategoriesByBrandId(brandId).stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE, key = "'roots'")
    public List<CategoryDTO> getRootCategories() {
        return categoryRepository.findAll().stream()
                .filter(c -> c.getParent() == null)
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDTO> getSubCategories(Long parentId) {
        Category parent = categoryRepository.findById(parentId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent category not found with id: " + parentId));
        return parent.getSubCategories().stream()
                .map(CategoryMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES_ROOTS_CACHE, allEntries = true)
    public void deleteCategory(Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + id));
        category.setIsActive(false);
        categoryRepository.save(category);

        auditService.logEvent("DEACTIVATE", "CATEGORY", id,
                "Deactivated category " + category.getName());
    }
}
