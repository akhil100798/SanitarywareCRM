package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.CatalogVersion;
import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.BrandDTO;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.repository.BrandRepository;
import com.sanitaryware.crm.repository.CatalogVersionRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrandServiceImplTest {
    @Mock
    private BrandRepository brandRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private FileUploadService fileUploadService;
    @Mock
    private StoreCacheEvictor storeCacheEvictor;
    @Mock
    private CatalogVersionRepository catalogVersionRepository;
    @InjectMocks
    private BrandServiceImpl brandService;

    @BeforeEach
    void setTenant() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void createBrandTrimsNameBeforeDuplicateCheckAndPersistence() {
        BrandDTO request = BrandDTO.builder().name("  Parryware  ").build();
        when(brandRepository.findByNameAndStoreId("Parryware", 1L)).thenReturn(Optional.empty());
        when(brandRepository.save(any(Brand.class))).thenAnswer(invocation -> {
            Brand brand = invocation.getArgument(0);
            brand.setId(7L);
            return brand;
        });

        BrandDTO result = brandService.createBrand(request);

        assertEquals("Parryware", result.getName());
        verify(brandRepository).findByNameAndStoreId("Parryware", 1L);
        verify(brandRepository).save(org.mockito.ArgumentMatchers.argThat(brand -> "Parryware".equals(brand.getName())));
        verify(auditService).logEvent("CREATE", "BRAND", 7L, "Created brand Parryware");
        verify(storeCacheEvictor).evictCacheEntryAfterCommit(
                com.sanitaryware.crm.config.CacheConfig.BRANDS_ACTIVE_CACHE, "store:1:active");
    }

    @Test
    void createBrandRejectsWhitespaceOnlyNameBeforeRepositoryAccess() {
        BrandDTO request = BrandDTO.builder().name(" \t ").build();

        assertThrows(BusinessValidationException.class, () -> brandService.createBrand(request));

        verifyNoInteractions(brandRepository);
    }

    @Test
    void createBrandRejectsDuplicateTrimmedName() {
        Brand existing = new Brand();
        existing.setId(12L);
        existing.setName("Parryware");
        when(brandRepository.findByNameAndStoreId("Parryware", 1L)).thenReturn(Optional.of(existing));

        assertThrows(ConflictException.class,
                () -> brandService.createBrand(BrandDTO.builder().name(" Parryware ").build()));

        verify(brandRepository).findByNameAndStoreId("Parryware", 1L);
        org.mockito.Mockito.verify(brandRepository, org.mockito.Mockito.never()).save(any(Brand.class));
    }

    @Test
    void attachCatalogAssociatesStoredPdfWithExistingBrand() {
        Brand brand = new Brand();
        brand.setId(42L);
        brand.setName("Parryware");
        MockMultipartFile file = new MockMultipartFile(
                "file", "Parryware catalog.pdf", "application/pdf", "%PDF-1.4 fixture".getBytes());
        when(brandRepository.findByIdAndStoreId(42L, 1L)).thenReturn(Optional.of(brand));
        when(fileUploadService.storeCatalogFile(file, "brand-catalogs/42"))
                .thenReturn("brand-catalogs/42/uuid.pdf");
        when(brandRepository.save(brand)).thenReturn(brand);
        when(catalogVersionRepository.save(any(CatalogVersion.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var saved = brandService.attachCatalog(42L, file);

        assertEquals("Parryware catalog.pdf", saved.getCatalogFileName());
        assertEquals("brand-catalogs/42/uuid.pdf", brand.getCatalogStorageKey());
        verify(catalogVersionRepository).save(org.mockito.ArgumentMatchers.argThat(version ->
                Long.valueOf(1L).equals(version.getStoreId())
                        && brand.equals(version.getBrand())
                        && "Parryware catalog.pdf".equals(version.getFileName())
                        && "ACTIVE".equals(version.getStatus())
                        && version.getSha256() != null && version.getSha256().length() == 64));
        verify(auditService).logEvent("UPLOAD_CATALOG", "BRAND", 42L,
                "Associated catalog Parryware catalog.pdf with brand Parryware");
    }
}
