package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.CatalogImportPreviewResponse;
import com.sanitaryware.crm.dto.CatalogJobProgressDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.CatalogImportJob;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CatalogImportJobRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("qa")
class CatalogJobServicePersistenceTest {

    @Autowired
    private CatalogJobService catalogJobService;

    @Autowired
    private CatalogImportJobRepository jobRepository;

    @Autowired
    private BrandRepository brandRepository;

    @MockBean
    private CatalogPdfImportService catalogPdfImportService;

    @BeforeEach
    void setTenant() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void persistedCatalogPreviewJobSurvivesInMemoryCacheRestart() throws Exception {
        Brand brand = new Brand();
        brand.setStoreId(1L);
        brand.setName("Jaquar-Persist-" + UUID.randomUUID().toString().substring(0, 6));
        brand.setIsActive(true);
        brand = brandRepository.save(brand);

        CatalogImportPreviewResponse preview = new CatalogImportPreviewResponse(
                brand.getId(), brand.getName(), "catalog.pdf", 128L,
                "sha256-test", 2, 3, 2, 1, 0, 0, true, List.of(), List.of()
        );
        when(catalogPdfImportService.previewCatalog(any(Brand.class), any(), any()))
                .thenReturn(preview);

        MockMultipartFile file = new MockMultipartFile(
                "file", "catalog.pdf", "application/pdf", "%PDF-1.4\ntest".getBytes());

        CatalogJobProgressDTO submitted = catalogJobService.submitPreviewJob(brand.getId(), file);
        assertNotNull(submitted.jobId());

        CatalogJobProgressDTO completed = submitted;
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline && !"COMPLETED".equals(completed.status())) {
            Thread.sleep(50L);
            completed = catalogJobService.getJobProgress(submitted.jobId());
        }
        assertEquals("COMPLETED", completed.status());
        assertEquals(100, completed.progressPercent());

        // Simulate server restart by clearing in-memory concurrent maps
        ((Map<?, ?>) ReflectionTestUtils.getField(catalogJobService, "jobs")).clear();
        ((Map<?, ?>) ReflectionTestUtils.getField(catalogJobService, "emitters")).clear();

        CatalogJobProgressDTO reloaded = catalogJobService.getJobProgress(submitted.jobId());
        assertEquals("COMPLETED", reloaded.status());
        assertNotNull(reloaded.previewResult());
        assertEquals(3, reloaded.previewResult().candidateCount());
        assertEquals("sha256-test", reloaded.previewResult().sha256());

        SseEmitter emitter = catalogJobService.registerEmitter(submitted.jobId());
        assertNotNull(emitter);
    }

    @Test
    void orphanedProcessingJobsAreMarkedFailedOnStartupRecovery() {
        String orphanId = "orphan-" + UUID.randomUUID();
        CatalogImportJob orphan = new CatalogImportJob();
        orphan.setJobId(orphanId);
        orphan.setStoreId(1L);
        orphan.setJobType("IMPORT");
        orphan.setBrandId(1L);
        orphan.setBrandName("TestBrand");
        orphan.setFileName("orphan.pdf");
        orphan.setStatus("PROCESSING");
        orphan.setCurrentPage(1);
        orphan.setTotalPages(10);
        orphan.setProgressPercent(10);
        orphan.setProductsFound(4);
        orphan.setImagesCropped(2);
        orphan.setCreatedAt(LocalDateTime.now().minusMinutes(5));
        orphan.setUpdatedAt(LocalDateTime.now().minusMinutes(5));
        jobRepository.save(orphan);

        catalogJobService.recoverOrphanedJobsAfterRestart();

        CatalogJobProgressDTO recovered = catalogJobService.getJobProgress(orphanId);
        assertEquals("FAILED", recovered.status());
        assertTrue(recovered.stageMessage().contains("restarted"));
        assertTrue(recovered.errorMessage().contains("restart"));
    }
}
