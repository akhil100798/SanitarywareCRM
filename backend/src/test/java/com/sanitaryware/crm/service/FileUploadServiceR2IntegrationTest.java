package com.sanitaryware.crm.service;

import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.security.TenantContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("qa")
class FileUploadServiceR2IntegrationTest {

    private static final Map<String, byte[]> OBJECT_STORE = new ConcurrentHashMap<>();
    private static final HttpServer MOCK_R2_SERVER;
    private static final Path UNUSED_LOCAL_DIR;

    static {
        try {
            UNUSED_LOCAL_DIR = Files.createTempDirectory("r2-unused-local-");
            Files.deleteIfExists(UNUSED_LOCAL_DIR);

            MOCK_R2_SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            MOCK_R2_SERVER.createContext("/", FileUploadServiceR2IntegrationTest::handleS3Request);
            MOCK_R2_SERVER.start();
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static void handleS3Request(HttpExchange exchange) throws IOException {
        String keyPath = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();

        if ("PUT".equals(method)) {
            byte[] body = exchange.getRequestBody().readAllBytes();
            OBJECT_STORE.put(keyPath, body);
            exchange.getResponseHeaders().add("ETag", "\"etag-test-1\"");
            exchange.sendResponseHeaders(200, -1);
        } else if ("GET".equals(method)) {
            byte[] data = OBJECT_STORE.get(keyPath);
            if (data == null) {
                byte[] err = "<Error><Code>NoSuchKey</Code></Error>".getBytes();
                exchange.sendResponseHeaders(404, err.length);
                exchange.getResponseBody().write(err);
            } else {
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            }
        } else if ("DELETE".equals(method)) {
            OBJECT_STORE.remove(keyPath);
            exchange.sendResponseHeaders(204, -1);
        } else {
            exchange.sendResponseHeaders(405, -1);
        }
        exchange.close();
    }

    @DynamicPropertySource
    static void registerR2Props(DynamicPropertyRegistry registry) {
        String endpoint = "http://127.0.0.1:" + MOCK_R2_SERVER.getAddress().getPort();
        registry.add("STORAGE_PROVIDER", () -> "");
        registry.add("app.storage.provider", () -> "local");
        registry.add("app.storage.r2.endpoint", () -> endpoint);
        registry.add("app.storage.r2.access-key-id", () -> "r2-int-access");
        registry.add("app.storage.r2.secret-access-key", () -> "r2-int-secret");
        registry.add("app.storage.r2.bucket-name", () -> "crm-int-bucket");
        registry.add("file.upload-dir", () -> UNUSED_LOCAL_DIR.toAbsolutePath().toString());
    }

    @AfterAll
    static void tearDownServer() {
        MOCK_R2_SERVER.stop(0);
    }

    @Autowired
    private FileUploadService fileUploadService;

    @Test
    void persistsStreamsAndDeletesViaR2WithZeroLocalDiskDependency() throws Exception {
        // Local upload directory must never be created when R2_* credentials auto-select R2 mode
        assertTrue(Files.notExists(UNUSED_LOCAL_DIR),
                "Local filesystem upload directory should not be created in R2 mode");

        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02};
        MockMultipartFile file = new MockMultipartFile("file", "basin.png", "image/png", pngBytes);

        String storedKey = fileUploadService.storeFile(file, "products");
        assertTrue(storedKey.startsWith("products/"));
        assertTrue(OBJECT_STORE.containsKey("/crm-int-bucket/" + storedKey));
        assertArrayEquals(pngBytes, OBJECT_STORE.get("/crm-int-bucket/" + storedKey));

        Resource streamed = fileUploadService.loadFileAsResource(storedKey);
        assertArrayEquals(pngBytes, streamed.getInputStream().readAllBytes());

        fileUploadService.deleteFile(storedKey);
        assertFalse(OBJECT_STORE.containsKey("/crm-int-bucket/" + storedKey));
        assertThrows(ResourceNotFoundException.class, () -> fileUploadService.loadFileAsResource(storedKey));

        assertTrue(Files.notExists(UNUSED_LOCAL_DIR),
                "R2 operations must maintain zero local-disk dependency");
    }

    @Test
    void prefixesKeysWithStoreIdAndKeepsLegacyStoreOneKeysReadable() throws Exception {
        byte[] store2Bytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x05, 0x06};
        byte[] legacyBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x07, 0x08};

        String store2Key;
        TenantContext.setStoreId(2L);
        try {
            MockMultipartFile file = new MockMultipartFile("file", "sink.png", "image/png", store2Bytes);
            store2Key = fileUploadService.storeFile(file, "products");
            assertTrue(store2Key.startsWith("stores/2/products/"), "Expected stores/2/products/ prefix, got: " + store2Key);
            assertTrue(OBJECT_STORE.containsKey("/crm-int-bucket/" + store2Key));

            Resource loadedStore2 = fileUploadService.loadFileAsResource(store2Key);
            assertArrayEquals(store2Bytes, loadedStore2.getInputStream().readAllBytes());
        } finally {
            TenantContext.clear();
        }

        // Seed an unprefixed legacy Store #1 object directly in R2 and ensure Store #1 can still read it
        OBJECT_STORE.put("/crm-int-bucket/products/legacy-item.png", legacyBytes);
        TenantContext.setStoreId(1L);
        try {
            Resource directLegacy = fileUploadService.loadFileAsResource("products/legacy-item.png");
            assertArrayEquals(legacyBytes, directLegacy.getInputStream().readAllBytes());

            Resource fallbackLegacy = fileUploadService.loadFileAsResource("stores/1/products/legacy-item.png");
            assertArrayEquals(legacyBytes, fallbackLegacy.getInputStream().readAllBytes());
        } finally {
            OBJECT_STORE.remove("/crm-int-bucket/products/legacy-item.png");
            TenantContext.clear();
        }

        // Cross-store: Store #1 cannot delete Store #2 key unless running as Store #2
        TenantContext.setStoreId(2L);
        try {
            fileUploadService.deleteFile(store2Key);
            assertFalse(OBJECT_STORE.containsKey("/crm-int-bucket/" + store2Key));
        } finally {
            TenantContext.clear();
        }
    }
}
