package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.CatalogImportJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogImportJobRepository extends JpaRepository<CatalogImportJob, String> {

    Optional<CatalogImportJob> findByJobIdAndStoreId(String jobId, Long storeId);

    List<CatalogImportJob> findByStatusIn(Collection<String> statuses);

    @Modifying
    @Transactional
    @Query("DELETE FROM CatalogImportJob j WHERE j.createdAt < :cutoff AND j.status IN ('COMPLETED', 'FAILED')")
    int deleteTerminalJobsOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
