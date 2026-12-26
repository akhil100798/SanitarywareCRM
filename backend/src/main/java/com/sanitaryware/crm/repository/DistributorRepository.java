package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Distributor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DistributorRepository extends JpaRepository<Distributor, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Distributor d where d.id = :id")
    Optional<Distributor> findByIdForUpdate(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Distributor d where d.id = :id and d.storeId = :storeId")
    Optional<Distributor> findByIdAndStoreIdForUpdate(@Param("id") Long id, @Param("storeId") Long storeId);

    Optional<Distributor> findByIdAndStoreId(Long id, Long storeId);
    Page<Distributor> findByStoreId(Long storeId, Pageable pageable);
    List<Distributor> findByStoreId(Long storeId);
    Page<Distributor> findByIsActiveTrue(Pageable pageable);
    List<Distributor> findByIsActiveTrue();
    List<Distributor> findByStoreIdAndIsActiveTrue(Long storeId);

    @Query("SELECT d FROM Distributor d WHERE LOWER(d.name) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' " +
           "OR LOWER(d.contactPerson) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' " +
           "OR LOWER(d.phoneNumber) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\'")
    Page<Distributor> searchDistributors(String search, Pageable pageable);

    @Query("SELECT d FROM Distributor d WHERE d.storeId = :storeId AND (" +
           "LOWER(d.name) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' " +
           "OR LOWER(d.contactPerson) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' " +
           "OR LOWER(d.phoneNumber) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\')")
    Page<Distributor> searchDistributorsByStoreId(@Param("search") String search, @Param("storeId") Long storeId, Pageable pageable);
}
