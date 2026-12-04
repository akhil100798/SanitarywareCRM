package com.sanitaryware.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "catalog_import_jobs")
@Getter
@Setter
@NoArgsConstructor
public class CatalogImportJob {

    @Id
    @Column(name = "job_id", length = 64)
    private String jobId;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "job_type", nullable = false, length = 16)
    private String jobType;

    @Column(name = "brand_id")
    private Long brandId;

    @Column(name = "brand_name", length = 255)
    private String brandName;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "current_page", nullable = false)
    private int currentPage;

    @Column(name = "total_pages", nullable = false)
    private int totalPages;

    @Column(name = "progress_percent", nullable = false)
    private int progressPercent;

    @Column(name = "stage_message", length = 500)
    private String stageMessage;

    @Column(name = "products_found", nullable = false)
    private int productsFound;

    @Column(name = "images_cropped", nullable = false)
    private int imagesCropped;

    @Column(name = "preview_result_json", columnDefinition = "LONGTEXT")
    private String previewResultJson;

    @Column(name = "import_result_json", columnDefinition = "LONGTEXT")
    private String importResultJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
