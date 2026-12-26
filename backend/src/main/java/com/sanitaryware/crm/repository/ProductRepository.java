package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
    long countByStockQuantityLessThan(Integer threshold);
    long countByStoreIdAndStockQuantityLessThan(Long storeId, Integer threshold);
    long countByStoreId(Long storeId);

    interface StoreProductCount {
        Long getStoreId();
        Long getCount();
    }

    @Query("SELECT p.storeId AS storeId, COUNT(p) AS count FROM Product p GROUP BY p.storeId")
    List<StoreProductCount> countProductsGroupedByStoreId();

    Optional<Product> findBySku(String sku);
    Optional<Product> findBySkuAndStoreId(String sku, Long storeId);
    List<Product> findBySkuIn(Collection<String> skus);
    List<Product> findByStoreIdAndSkuIn(Long storeId, Collection<String> skus);
    Optional<Product> findByBarcode(String barcode);
    @EntityGraph(attributePaths = {"brand", "category"})
    Optional<Product> findByBarcodeAndStoreId(String barcode, Long storeId);
    @EntityGraph(attributePaths = {"brand", "category"})
    Optional<Product> findByIdAndStoreId(Long id, Long storeId);
    interface LowStockSummaryRow {
        Long getId();
        String getSku();
        String getName();
        Integer getStockQuantity();
    }

    @EntityGraph(attributePaths = {"brand", "category"})
    List<Product> findByStoreId(Long storeId);
    @EntityGraph(attributePaths = {"brand", "category"})
    List<Product> findByStoreIdAndStockQuantityLessThan(Long storeId, Integer threshold);

    @Query("SELECT p.id AS id, p.sku AS sku, p.name AS name, p.stockQuantity AS stockQuantity " +
           "FROM Product p WHERE p.storeId = :storeId AND p.stockQuantity IS NOT NULL AND p.stockQuantity < 10")
    List<LowStockSummaryRow> findLowStockSummaryByStoreId(@Param("storeId") Long storeId);

    @EntityGraph(attributePaths = {"brand", "category"})
    Page<Product> findByStoreId(Long storeId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"brand", "category"})
    Page<Product> findAll(org.springframework.data.jpa.domain.Specification<Product> spec, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id AND p.storeId = :storeId")
    Optional<Product> findByIdAndStoreIdForUpdate(@Param("id") Long id, @Param("storeId") Long storeId);
    
    @Query("SELECT p FROM Product p WHERE " +
           "LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(p.sku) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(p.description) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(p.barcode, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\'")
    Page<Product> searchProducts(@Param("search") String search, Pageable pageable);
    
    Page<Product> findByCategoryId(Long categoryId, Pageable pageable);
    @EntityGraph(attributePaths = {"brand", "category"})
    Page<Product> findByCategoryIdAndStoreId(Long categoryId, Long storeId, Pageable pageable);
    Page<Product> findByBrandId(Long brandId, Pageable pageable);
    @EntityGraph(attributePaths = {"brand", "category"})
    Page<Product> findByBrandIdAndStoreId(Long brandId, Long storeId, Pageable pageable);
    List<Product> findByStoreIdAndBrandId(Long storeId, Long brandId);
    Page<Product> findByHsnCode(String hsnCode, Pageable pageable);
    @EntityGraph(attributePaths = {"brand", "category"})
    Page<Product> findByHsnCodeAndStoreId(String hsnCode, Long storeId, Pageable pageable);
    
    @Query("SELECT p FROM Product p WHERE p.isActive = true AND p.stockQuantity <= p.reorderLevel")
    List<Product> findLowStockProducts();

    @EntityGraph(attributePaths = {"brand", "category"})
    @Query("SELECT p FROM Product p WHERE p.storeId = :storeId AND p.isActive = true AND p.stockQuantity <= p.reorderLevel")
    List<Product> findLowStockProductsByStoreId(@Param("storeId") Long storeId);
    
    List<Product> findByIsActiveTrueAndIsFeaturedTrue();
    @EntityGraph(attributePaths = {"brand", "category"})
    List<Product> findByStoreIdAndIsActiveTrueAndIsFeaturedTrue(Long storeId);
    
    Page<Product> findByIsActiveTrue(Pageable pageable);
    Page<Product> findByStoreIdAndIsActiveTrue(Long storeId, Pageable pageable);
}
