package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.dto.BulkUploadResponse;
import com.sanitaryware.crm.dto.CatalogImportPreviewResponse;
import com.sanitaryware.crm.dto.ProductDTO;
import com.sanitaryware.crm.dto.ProductFilterDTO;
import com.sanitaryware.crm.dto.ProductImageDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.ProductImage;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.ProductMapper;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CategoryRepository;
import com.sanitaryware.crm.repository.ProductImageRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.specification.ProductSpecification;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ProductImageRepository productImageRepository;
    private final FileUploadService fileUploadService;
    private final AuditService auditService;
    private final CatalogPdfImportService catalogPdfImportService;
    private final AccessControlService accessControlService;
    private final jakarta.persistence.EntityManager entityManager;

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public ProductDTO createProduct(ProductDTO productDTO) {
        validatePricing(productDTO);
        if (productDTO.getSku() != null && !productDTO.getSku().isBlank()) {
            productRepository.findBySku(productDTO.getSku().trim()).ifPresent(existing -> {
                throw new ConflictException("Product with SKU " + productDTO.getSku() + " already exists");
            });
        }

        if (productDTO.getBarcode() != null && !productDTO.getBarcode().isBlank()) {
            productRepository.findByBarcode(productDTO.getBarcode().trim()).ifPresent(existing -> {
                throw new ConflictException("Product with barcode " + productDTO.getBarcode() + " already exists");
            });
        }

        Category category = categoryRepository.findById(productDTO.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + productDTO.getCategoryId()));
        Brand brand = brandRepository.findById(productDTO.getBrandId())
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + productDTO.getBrandId()));

        Product product = ProductMapper.toEntity(productDTO, category, brand);
        Product savedProduct = productRepository.save(product);

        auditService.logEvent("CREATE", "PRODUCT", savedProduct.getId(),
                "Created product " + savedProduct.getName() + " (SKU: " + savedProduct.getSku() + ", Stock: " + savedProduct.getStockQuantity() + ")");

        return ProductMapper.toDTO(savedProduct);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public ProductDTO updateProduct(Long id, ProductDTO productDTO) {
        validatePricing(productDTO);
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));

        if (productDTO.getSku() != null && !productDTO.getSku().isBlank()) {
            productRepository.findBySku(productDTO.getSku().trim()).ifPresent(existing -> {
                if (!existing.getId().equals(id)) {
                    throw new ConflictException("Product with SKU " + productDTO.getSku() + " already exists");
                }
            });
        }

        if (productDTO.getBarcode() != null && !productDTO.getBarcode().isBlank()) {
            productRepository.findByBarcode(productDTO.getBarcode().trim()).ifPresent(existing -> {
                if (!existing.getId().equals(id)) {
                    throw new ConflictException("Product with barcode " + productDTO.getBarcode() + " already exists");
                }
            });
        }
        
        Category category = categoryRepository.findById(productDTO.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + productDTO.getCategoryId()));
        Brand brand = brandRepository.findById(productDTO.getBrandId())
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + productDTO.getBrandId()));

        String oldBin = product.getBinLocation();
        String newBin = productDTO.getBinLocation();
        ProductMapper.updateEntity(product, productDTO, category, brand);
        Product updatedProduct = productRepository.save(product);

        if (newBin != null && !java.util.Objects.equals(oldBin, newBin)) {
            auditService.logEvent("BIN_RELOCATED", "PRODUCT", updatedProduct.getId(),
                    "Product " + updatedProduct.getSku() + " bin relocated: " + (oldBin != null ? oldBin : "None") + " -> " + newBin);
        }

        auditService.logEvent("UPDATE", "PRODUCT", updatedProduct.getId(),
                "Updated product " + updatedProduct.getName() + " (SKU: " + updatedProduct.getSku() + ")");

        return ProductMapper.toDTO(updatedProduct);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDTO getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        return toResponseDto(product);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> getAllProducts(Pageable pageable) {
        return productRepository.findAll(pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> getProductsWithFilters(ProductFilterDTO filter, Pageable pageable) {
        validateFilter(filter);
        return productRepository.findAll(ProductSpecification.withFilters(filter), pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> searchProducts(String search, Pageable pageable) {
        if (search == null || search.isBlank()) {
            return getAllProducts(pageable);
        }
        ProductFilterDTO filter = ProductFilterDTO.builder().query(search).build();
        return productRepository.findAll(ProductSpecification.withFilters(filter), pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> getProductsByCategory(Long categoryId, Pageable pageable) {
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with id: " + categoryId));
        return productRepository.findByCategoryId(categoryId, pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> getProductsByBrand(Long brandId, Pageable pageable) {
        brandRepository.findById(brandId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + brandId));
        return productRepository.findByBrandId(brandId, pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDTO getProductByBarcode(String barcode) {
        if (!StringUtils.hasText(barcode)) {
            throw new IllegalArgumentException("Barcode cannot be blank");
        }
        Product product = productRepository.findByBarcode(barcode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with barcode: " + barcode));
        return toResponseDto(product);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ProductDTO> getProductsByHsnCode(String hsnCode, Pageable pageable) {
        if (!StringUtils.hasText(hsnCode)) {
            throw new IllegalArgumentException("HSN code cannot be blank");
        }
        return productRepository.findByHsnCode(hsnCode.trim(), pageable)
                .map(this::toResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDTO> getLowStockProducts() {
        return productRepository.findLowStockProducts().stream()
                .map(this::toResponseDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDTO> getFeaturedProducts() {
        return productRepository.findByIsActiveTrueAndIsFeaturedTrue().stream()
                .map(this::toResponseDto)
                .collect(Collectors.toList());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public void deleteProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        product.setIsActive(false);
        productRepository.save(product);

        auditService.logEvent("DEACTIVATE", "PRODUCT", id,
                "Deactivated product " + product.getName() + " (SKU: " + product.getSku() + ")");
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public void updateStock(Long id, Integer quantity) {
        updateStock(id, quantity, "MANUAL_ADJUSTMENT", null);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public void updateStock(Long id, Integer quantity, String reason, String rmaCode) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new BusinessValidationException("Reason for adjustment is mandatory");
        }
        Product product = productRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        entityManager.refresh(product, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        int currentStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        int delta = quantity != null ? quantity : 0;
        if (currentStock + delta < 0) {
            throw new BusinessValidationException("Adjustment cannot reduce inventory below zero (Max reduction: " + currentStock + ")");
        }
        product.setStockQuantity(currentStock + delta);
        productRepository.save(product);

        String auditMsg = "Adjusted stock of product " + product.getName() + " by " + quantity + " (new stock: " + product.getStockQuantity() + "). Reason: " + reason.trim();
        if (rmaCode != null && !rmaCode.trim().isEmpty()) {
            auditMsg += " [RMA: " + rmaCode.trim() + "]";
        }

        auditService.logEvent("ADJUST_STOCK", "PRODUCT", id, auditMsg);
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogImportPreviewResponse previewCatalogUpload(Long brandId, MultipartFile file) {
        Brand brand = brandRepository.findById(brandId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + brandId));
        return catalogPdfImportService.previewCatalog(brand, file);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public BulkUploadResponse bulkCatalogUpload(Long brandId, MultipartFile file, String reviewedSha256) {
        return bulkCatalogUpload(brandId, file, reviewedSha256, null, java.util.Set.of());
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public BulkUploadResponse bulkCatalogUpload(Long brandId, MultipartFile file, String reviewedSha256,
                                                List<String> selectedSkus, java.util.Set<String> unavailableSkus) {
        Brand brand = brandRepository.findById(brandId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found with id: " + brandId));
        BulkUploadResponse response = selectedSkus == null && unavailableSkus.isEmpty()
                ? catalogPdfImportService.importCatalog(brand, file, reviewedSha256)
                : catalogPdfImportService.importCatalog(
                        brand, file, reviewedSha256, selectedSkus, unavailableSkus);
        auditService.logEvent("BULK_IMPORT", "PRODUCT", brandId,
                "Imported " + response.getTotalProcessed() + " catalogue products and linked "
                        + response.getImagesLinkedCount() + " images for brand " + brand.getName());
        return response;
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public ProductDTO updateProductAvailability(Long id, boolean available) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        product.setIsAvailable(available);
        Product saved = productRepository.save(product);
        auditService.logEvent(available ? "MARK_AVAILABLE" : "MARK_UNAVAILABLE", "PRODUCT", id,
                (available ? "Marked available " : "Marked unavailable ") + saved.getName()
                        + " (SKU: " + saved.getSku() + ")");
        return ProductMapper.toDTO(saved);
    }

    @Override
    public ProductImageDTO addProductImage(Long productId, MultipartFile file, Boolean isPrimary, Integer displayOrder) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        String storedFileName = fileUploadService.storeFile(file, "products");
        String fileDownloadUri = "/api/files/download/" + storedFileName;

        List<ProductImage> existingImages = productImageRepository.findByProductIdOrderByDisplayOrderAsc(productId);
        boolean effectivePrimary = (isPrimary != null && isPrimary) || existingImages.isEmpty();
        if (effectivePrimary) {
            for (ProductImage img : existingImages) {
                if (Boolean.TRUE.equals(img.getIsPrimary())) {
                    img.setIsPrimary(false);
                    productImageRepository.save(img);
                }
            }
        }

        int effectiveDisplayOrder = displayOrder != null ? displayOrder : existingImages.size();

        ProductImage newImage = new ProductImage();
        newImage.setProduct(product);
        newImage.setImageUrl(fileDownloadUri);
        newImage.setIsPrimary(effectivePrimary);
        newImage.setDisplayOrder(effectiveDisplayOrder);

        ProductImage savedImage = productImageRepository.save(newImage);

        return ProductImageDTO.builder()
                .id(savedImage.getId())
                .productId(productId)
                .imageUrl(savedImage.getImageUrl())
                .isPrimary(savedImage.getIsPrimary())
                .displayOrder(savedImage.getDisplayOrder())
                .uploadedAt(savedImage.getUploadedAt())
                .build();
    }

    @Override
    public void deleteProductImage(Long productId, Long imageId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        ProductImage image = productImageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Image not found with id: " + imageId + " for product: " + productId));

        try {
            String imgUrl = image.getImageUrl();
            if (imgUrl.contains("/api/files/download/")) {
                String relPath = imgUrl.substring(imgUrl.indexOf("/api/files/download/") + "/api/files/download/".length());
                fileUploadService.deleteFile(relPath);
            }
        } catch (Exception ignored) {
        }

        boolean wasPrimary = Boolean.TRUE.equals(image.getIsPrimary());
        productImageRepository.delete(image);

        if (wasPrimary) {
            List<ProductImage> remaining = productImageRepository.findByProductIdOrderByDisplayOrderAsc(productId);
            if (!remaining.isEmpty()) {
                ProductImage newPrimary = remaining.get(0);
                newPrimary.setIsPrimary(true);
                productImageRepository.save(newPrimary);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductImageDTO> getProductImages(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        return productImageRepository.findByProductIdOrderByDisplayOrderAsc(productId).stream()
                .map(img -> ProductImageDTO.builder()
                        .id(img.getId())
                        .productId(productId)
                        .imageUrl(img.getImageUrl())
                        .isPrimary(img.getIsPrimary())
                        .displayOrder(img.getDisplayOrder())
                        .uploadedAt(img.getUploadedAt())
                        .build())
                .collect(Collectors.toList());
    }

    private void validateFilter(ProductFilterDTO filter) {
        if (filter == null) return;

        if (filter.getMinPrice() != null && filter.getMinPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Minimum price cannot be negative");
        }
        if (filter.getMaxPrice() != null && filter.getMaxPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Maximum price cannot be negative");
        }
        if (filter.getMinPrice() != null && filter.getMaxPrice() != null
                && filter.getMinPrice().compareTo(filter.getMaxPrice()) > 0) {
            throw new IllegalArgumentException("Minimum price cannot exceed maximum price");
        }
        if (filter.getBarcode() != null && filter.getBarcode().length() > 100) {
            throw new IllegalArgumentException("Barcode cannot exceed 100 characters");
        }
        if (filter.getHsnCode() != null && filter.getHsnCode().length() > 20) {
            throw new IllegalArgumentException("HSN code cannot exceed 20 characters");
        }
    }

    private ProductDTO toResponseDto(Product product) {
        ProductDTO dto = ProductMapper.toDTO(product);
        User currentUser = accessControlService.currentUser();
        if (currentUser.getRole() != User.UserRole.ADMIN && currentUser.getRole() != User.UserRole.MANAGER) {
            dto.setPurchasePrice(null);
        }
        return dto;
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.DASHBOARD_STATS_CACHE, allEntries = true)
    public void deleteAllProducts() {
        productImageRepository.deleteAll();
        productRepository.deleteAll();
        auditService.logEvent("DELETE_ALL", "PRODUCT", 0L, "Deleted all products from catalogue");
    }

    private void validatePricing(ProductDTO productDTO) {
        if (productDTO.getMrp() != null && productDTO.getMrp().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessValidationException("MRP must be greater than zero");
        }
        if (productDTO.getSellingPrice() != null && productDTO.getSellingPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessValidationException("Selling price must be greater than zero");
        }
        if (productDTO.getSellingPrice() != null && productDTO.getMrp() != null
                && productDTO.getSellingPrice().compareTo(productDTO.getMrp()) > 0) {
            throw new BusinessValidationException("Selling price cannot exceed MRP");
        }
    }
}
