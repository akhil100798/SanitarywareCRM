package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.DistributorInvoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DistributorInvoiceRepository extends JpaRepository<DistributorInvoice, Long> {

    @EntityGraph(attributePaths = {"brand", "distributor"})
    Page<DistributorInvoice> findByStoreIdOrderByCreatedAtDesc(Long storeId, Pageable pageable);

    @EntityGraph(attributePaths = {"brand", "distributor", "items", "items.product"})
    Optional<DistributorInvoice> findByIdAndStoreId(Long id, Long storeId);
}
