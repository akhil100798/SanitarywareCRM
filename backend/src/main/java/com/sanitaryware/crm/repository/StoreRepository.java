package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Store;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StoreRepository extends JpaRepository<Store, Long> {
    Optional<Store> findByCode(String code);
    List<Store> findByIsActiveTrue();
    boolean existsByCode(String code);
}
