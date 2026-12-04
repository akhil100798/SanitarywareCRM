package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Brand;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BrandRepository extends JpaRepository<Brand, Long> {
    Optional<Brand> findByName(String name);
    Optional<Brand> findByNameAndStoreId(String name, Long storeId);
    Optional<Brand> findByIdAndStoreId(Long id, Long storeId);
    List<Brand> findByStoreId(Long storeId);
    List<Brand> findByStoreIdAndIsActiveTrue(Long storeId);
}
