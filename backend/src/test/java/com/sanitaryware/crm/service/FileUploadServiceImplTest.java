package com.sanitaryware.crm.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FileUploadServiceImplTest {
    @TempDir
    Path directory;

    @Test
    void refusesDeletionOutsideUploadRoot() throws Exception {
        Path outside = Files.writeString(directory.resolve("outside.txt"), "keep");
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.resolve("uploads").toString());
        assertThrows(IllegalArgumentException.class, () -> service.deleteFile("../outside.txt"));
        assertEquals("keep", Files.readString(outside));
    }

    @Test
    void deletesOnlyRequestedUpload() throws Exception {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        Path file = Files.writeString(directory.resolve("upload.txt"), "delete");
        service.deleteFile("upload.txt");
        assertFalse(Files.exists(file));
        service.deleteFile("upload.txt");
    }

    @Test
    void acceptsNonEmptyPngWithMatchingSignatureAndMediaType() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile("file", "image.png", "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00});

        String storedName = service.storeFile(file, "products");

        assertTrue(storedName.startsWith("products/"));
        assertTrue(storedName.endsWith(".png"));
    }

    @Test
    void rejectsZeroByteUpload() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);

        assertThrows(IllegalArgumentException.class, () -> service.storeFile(file, "products"));
    }

    @Test
    void rejectsTextDisguisedAsPng() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile("file", "fake.png", "image/png", "not an image".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.storeFile(file, "products"));
    }

    @Test
    void rejectsUnsupportedUploadType() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile("file", "script.txt", "text/plain", "safe text".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.storeFile(file, "products"));
    }

    @Test
    void rejectsUploadOverMaximumSize() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile("file", "large.pdf", "application/pdf",
                new byte[10 * 1024 * 1024 + 1]);

        assertThrows(IllegalArgumentException.class, () -> service.storeFile(file, "invoices"));
    }

    @Test
    void storesBrandCatalogPdfUnderGeneratedName() throws Exception {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "brand price list.pdf", "application/pdf", "%PDF-1.4\nfixture".getBytes());

        String storageKey = service.storeCatalogFile(file, "brand-catalogs/42");

        assertTrue(storageKey.matches("brand-catalogs/42/[0-9a-f-]+\\.pdf"));
        assertArrayEquals(file.getBytes(), Files.readAllBytes(directory.resolve(storageKey)));
    }

    @Test
    void rejectsNonPdfBrandCatalogContent() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "catalog.pdf", "application/pdf", "not a pdf".getBytes());

        assertThrows(IllegalArgumentException.class,
                () -> service.storeCatalogFile(file, "brand-catalogs/42"));
    }

    @Test
    void rejectsNullOrBlankOriginalFilename() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());
        MockMultipartFile nullName = new MockMultipartFile("file", null, "image/png", new byte[]{1, 2, 3});
        MockMultipartFile blankName = new MockMultipartFile("file", "   ", "image/png", new byte[]{1, 2, 3});

        assertThrows(IllegalArgumentException.class, () -> service.storeFile(nullName, "general"));
        assertThrows(IllegalArgumentException.class, () -> service.storeFile(blankName, "general"));
    }

    @Test
    void r2ProviderResolutionHandlesDefaultAndBucketOverrides() {
        assertEquals(FileUploadServiceImpl.StorageProvider.LOCAL,
                FileUploadServiceImpl.resolveStorageProvider("local", "", ""));
        assertEquals(FileUploadServiceImpl.StorageProvider.R2,
                FileUploadServiceImpl.resolveStorageProvider("local", "", "crm-media"));
        assertEquals(FileUploadServiceImpl.StorageProvider.R2,
                FileUploadServiceImpl.resolveStorageProvider("r2", "", "crm-media"));
        assertEquals(FileUploadServiceImpl.StorageProvider.LOCAL,
                FileUploadServiceImpl.resolveStorageProvider("local", "local", "crm-media"));
    }

    @Test
    void r2StoreFileAndGeneratedAndCatalogUploadToS3Client() throws Exception {
        S3Client mockS3 = mock(S3Client.class);
        when(mockS3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        FileUploadServiceImpl service = new FileUploadServiceImpl(mockS3, "crm-r2-bucket");

        MockMultipartFile pngFile = new MockMultipartFile(
                "file", "basin.png", "image/png",
                new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01});
        String imageKey = service.storeFile(pngFile, "products");
        assertTrue(imageKey.matches("products/[0-9a-f-]+\\.png"));

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "catalog.pdf", "application/pdf", "%PDF-1.4\ncatalog".getBytes());
        String catalogKey = service.storeCatalogFile(pdfFile, "brand-catalogs/7");
        assertTrue(catalogKey.matches("brand-catalogs/7/[0-9a-f-]+\\.pdf"));

        String generatedKey = service.storeGeneratedFile(new byte[]{1, 2, 3}, "jpg", "products");
        assertTrue(generatedKey.matches("products/[0-9a-f-]+\\.jpg"));

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(mockS3, times(3)).putObject(putCaptor.capture(), any(RequestBody.class));
        assertEquals("crm-r2-bucket", putCaptor.getAllValues().get(0).bucket());
        assertEquals(imageKey, putCaptor.getAllValues().get(0).key());
        assertEquals("image/png", putCaptor.getAllValues().get(0).contentType());
        assertEquals(catalogKey, putCaptor.getAllValues().get(1).key());
        assertEquals("application/pdf", putCaptor.getAllValues().get(1).contentType());
        assertEquals(generatedKey, putCaptor.getAllValues().get(2).key());
        assertEquals("image/jpeg", putCaptor.getAllValues().get(2).contentType());
    }

    @Test
    void r2LoadFileAsResourceStreamsObjectAndRejectsMissingKeys() throws Exception {
        S3Client mockS3 = mock(S3Client.class);
        byte[] payload = "streamed-pdf-bytes".getBytes();
        GetObjectResponse meta = GetObjectResponse.builder().contentLength((long) payload.length).build();
        ResponseInputStream<GetObjectResponse> stream = new ResponseInputStream<>(
                meta, AbortableInputStream.create(new ByteArrayInputStream(payload)));

        when(mockS3.getObject(any(GetObjectRequest.class))).thenReturn(stream);

        FileUploadServiceImpl service = new FileUploadServiceImpl(mockS3, "crm-r2-bucket");
        Resource resource = service.loadFileAsResource("brand-catalogs/7/pricelist.pdf");

        assertEquals("pricelist.pdf", resource.getFilename());
        assertEquals(payload.length, resource.contentLength());
        assertArrayEquals(payload, resource.getInputStream().readAllBytes());

        ArgumentCaptor<GetObjectRequest> getCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(mockS3).getObject(getCaptor.capture());
        assertEquals("crm-r2-bucket", getCaptor.getValue().bucket());
        assertEquals("brand-catalogs/7/pricelist.pdf", getCaptor.getValue().key());

        when(mockS3.getObject(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("Missing").build());
        assertThrows(com.sanitaryware.crm.exception.ResourceNotFoundException.class,
                () -> service.loadFileAsResource("products/missing.png"));
    }

    @Test
    void localLoadFileAsResourceRejectsMissingFileAsNotFound() {
        FileUploadServiceImpl service = new FileUploadServiceImpl(directory.toString());

        assertThrows(com.sanitaryware.crm.exception.ResourceNotFoundException.class,
                () -> service.loadFileAsResource("products/missing.png"));
    }

    @Test
    void r2DeleteFileDeletesObjectAndRejectsTraversal() {
        S3Client mockS3 = mock(S3Client.class);
        FileUploadServiceImpl service = new FileUploadServiceImpl(mockS3, "crm-r2-bucket");

        service.deleteFile("products/item.png");

        ArgumentCaptor<DeleteObjectRequest> delCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(mockS3).deleteObject(delCaptor.capture());
        assertEquals("crm-r2-bucket", delCaptor.getValue().bucket());
        assertEquals("products/item.png", delCaptor.getValue().key());

        assertThrows(IllegalArgumentException.class, () -> service.deleteFile("../outside.txt"));
        verifyNoMoreInteractions(mockS3);
    }

    @Test
    void r2ClientBuildsWithEndpointAndAutoRegion() {
        try (S3Client client = FileUploadServiceImpl.buildR2Client(
                "https://account123.r2.cloudflarestorage.com", "key123", "secret123")) {
            assertNotNull(client);
            assertEquals("auto", client.serviceClientConfiguration().region().id());
        }
    }
}
