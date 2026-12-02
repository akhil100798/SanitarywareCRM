package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CategoryRepository extends JpaRepository<Category, Long> {
    Optional<Category> findByName(String name);
    List<Category> findByIsActiveTrue();

    @Query("SELECT DISTINCT p.category FROM Product p WHERE p.category IS NOT NULL AND p.category.isActive = true AND p.brand.id = :brandId AND p.isActive = true ORDER BY p.category.name ASC")
    List<Category> findActiveCategoriesByBrandId(@Param("brandId") Long brandId);

    @Query("SELECT DISTINCT p.category FROM Product p WHERE p.category IS NOT NULL AND p.brand.id = :brandId ORDER BY p.category.name ASC")
    List<Category> findAllCategoriesByBrandId(@Param("brandId") Long brandId);
}
