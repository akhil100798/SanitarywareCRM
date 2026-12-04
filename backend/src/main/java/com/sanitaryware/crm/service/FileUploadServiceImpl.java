package com.sanitaryware.crm.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Stores, streams, and deletes uploaded product assets and vendor catalogues
 * on either the local filesystem or Cloudflare R2 (S3-compatible object storage).
 */
@Service
public class FileUploadServiceImpl implements FileUploadService {

    enum StorageProvider {
        LOCAL,
        R2
    }

    private static final List<String> ALLOWED_EXTENSIONS = Arrays.asList(
            ".jpg", ".jpeg", ".png", ".pdf", ".doc", ".docx", ".csv", ".xlsx"
    );
    private static final long MAX_UPLOAD_SIZE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_CATALOG_SIZE_BYTES = 160L * 1024 * 1024;
    private static final Map<String, List<String>> ALLOWED_MEDIA_TYPES = Map.of(
            ".jpg", List.of("image/jpeg"),
            ".jpeg", List.of("image/jpeg"),
            ".png", List.of("image/png"),
            ".pdf", List.of("application/pdf"),
            ".doc", List.of("application/msword"),
            ".docx", List.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            ".xlsx", List.of("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            ".csv", List.of("text/csv", "application/csv", "application/vnd.ms-excel")
    );

    private final StorageProvider storageProvider;
    private final Path fileStorageLocation;
    private final S3Client s3Client;
    private final String r2BucketName;

    public FileUploadServiceImpl(String uploadDir) {
        this(uploadDir, "local", "", "", "", "", "");
    }

    @Autowired
    public FileUploadServiceImpl(
            @Value("${file.upload-dir:./uploads}") String uploadDir,
            @Value("${app.storage.provider:local}") String configuredProvider,
            @Value("${STORAGE_PROVIDER:}") String explicitProviderOverride,
            @Value("${app.storage.r2.endpoint:}") String r2Endpoint,
            @Value("${app.storage.r2.access-key-id:}") String r2AccessKeyId,
            @Value("${app.storage.r2.secret-access-key:}") String r2SecretAccessKey,
            @Value("${app.storage.r2.bucket-name:}") String r2BucketName
    ) {
        this.storageProvider = resolveStorageProvider(configuredProvider, explicitProviderOverride, r2BucketName);
        if (this.storageProvider == StorageProvider.R2) {
            String endpoint = requireNonBlank(r2Endpoint, "R2_ENDPOINT");
            String accessKeyId = requireNonBlank(r2AccessKeyId, "R2_ACCESS_KEY_ID");
            String secretAccessKey = requireNonBlank(r2SecretAccessKey, "R2_SECRET_ACCESS_KEY");
            this.r2BucketName = requireNonBlank(r2BucketName, "R2_BUCKET_NAME");
            this.s3Client = buildR2Client(endpoint, accessKeyId, secretAccessKey);
            this.fileStorageLocation = null;
        } else {
            this.s3Client = null;
            this.r2BucketName = "";
            this.fileStorageLocation = Paths.get(uploadDir).toAbsolutePath().normalize();
            try {
                Files.createDirectories(this.fileStorageLocation);
            } catch (Exception ex) {
                throw new RuntimeException("Could not create the directory where the uploaded files will be stored.", ex);
            }
        }
    }

    FileUploadServiceImpl(S3Client s3Client, String r2BucketName) {
        this.storageProvider = StorageProvider.R2;
        this.s3Client = Objects.requireNonNull(s3Client, "S3Client must not be null");
        this.r2BucketName = requireNonBlank(r2BucketName, "R2_BUCKET_NAME");
        this.fileStorageLocation = null;
    }

    static StorageProvider resolveStorageProvider(String configuredProvider,
                                                  String explicitProviderOverride,
                                                  String r2BucketName) {
        String configured = configuredProvider == null ? "" : configuredProvider.trim();
        String explicit = explicitProviderOverride == null ? "" : explicitProviderOverride.trim();
        if ("r2".equalsIgnoreCase(configured)) {
            return StorageProvider.R2;
        }
        if ("local".equalsIgnoreCase(explicit)) {
            return StorageProvider.LOCAL;
        }
        if (hasText(r2BucketName)) {
            return StorageProvider.R2;
        }
        if (!configured.isEmpty() && !"local".equalsIgnoreCase(configured)) {
            throw new IllegalStateException("Unsupported app.storage.provider: " + configuredProvider);
        }
        return StorageProvider.LOCAL;
    }

    static S3Client buildR2Client(String endpoint, String accessKeyId, String secretAccessKey) {
        return S3Client.builder()
                .region(Region.of("auto"))
                .endpointOverride(URI.create(endpoint.trim()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKeyId.trim(), secretAccessKey.trim())))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .chunkedEncodingEnabled(false)
                        .build())
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
    }

    @Override
    public String storeFile(MultipartFile file, String subDirectory) {
        if (file == null || file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()) {
            throw new IllegalArgumentException("Filename is required");
        }
        String originalFileName = StringUtils.cleanPath(file.getOriginalFilename());

        try {
            if (originalFileName.contains("..")) {
                throw new IllegalArgumentException("Filename contains invalid path sequence");
            }

            String normalizedDir = normalizeOptionalSubDirectory(subDirectory);

            String fileExtension = "";
            int i = originalFileName.lastIndexOf('.');
            if (i > 0) {
                fileExtension = originalFileName.substring(i).toLowerCase(Locale.ROOT);
            }

            if (!ALLOWED_EXTENSIONS.contains(fileExtension)) {
                throw new IllegalArgumentException("Unsupported file type");
            }

            validateUpload(file, fileExtension);

            String objectKey = buildObjectKey(normalizedDir, fileExtension);
            String contentType = hasText(file.getContentType())
                    ? file.getContentType()
                    : defaultContentType(fileExtension);

            try (InputStream input = file.getInputStream()) {
                persistStream(objectKey, input, file.getSize(), contentType);
            }
            return objectKey;
        } catch (IOException ex) {
            throw new RuntimeException("Could not store file " + originalFileName + ". Please try again!", ex);
        }
    }

    @Override
    public String storeCatalogFile(MultipartFile file, String subDirectory) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_CATALOG_SIZE_BYTES) {
            throw new IllegalArgumentException("Catalog PDF must be non-empty and no larger than 160 MB");
        }
        String originalFileName = StringUtils.cleanPath(file.getOriginalFilename() == null
                ? "" : file.getOriginalFilename());
        if (originalFileName.contains("..") || !originalFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new IllegalArgumentException("A valid PDF catalog is required");
        }

        try (InputStream input = file.getInputStream()) {
            if (!startsWith(input.readNBytes(5), 0x25, 0x50, 0x44, 0x46, 0x2D)) {
                throw new IllegalArgumentException("Uploaded catalog content is not a PDF");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the catalog PDF", exception);
        }

        String normalizedDir = normalizeRequiredSubDirectory(subDirectory, "Invalid catalog storage directory");
        String objectKey = buildObjectKey(normalizedDir, ".pdf");

        try (InputStream input = file.getInputStream()) {
            persistStream(objectKey, input, file.getSize(), "application/pdf");
            return objectKey;
        } catch (IOException exception) {
            throw new RuntimeException("Could not store brand catalog PDF", exception);
        }
    }

    @Override
    public String storeGeneratedFile(byte[] content, String extension, String subDirectory) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("Generated file content cannot be empty");
        }
        String normalizedExtension = extension == null ? "" : extension.trim().toLowerCase(Locale.ROOT);
        if (!normalizedExtension.startsWith(".")) {
            normalizedExtension = "." + normalizedExtension;
        }
        if (!ALLOWED_EXTENSIONS.contains(normalizedExtension)) {
            throw new IllegalArgumentException("Generated file type not allowed: " + normalizedExtension);
        }

        String normalizedDir = normalizeRequiredSubDirectory(subDirectory, "A valid generated-file directory is required");
        String objectKey = buildObjectKey(normalizedDir, normalizedExtension);

        try {
            persistBytes(objectKey, content, defaultContentType(normalizedExtension));
            return objectKey;
        } catch (IOException ex) {
            throw new RuntimeException("Could not store generated catalogue image", ex);
        }
    }

    @Override
    public Resource loadFileAsResource(String fileName) {
        String normalizedKey = normalizeObjectKey(fileName);
        if (storageProvider == StorageProvider.R2) {
            try {
                return loadR2Resource(normalizedKey);
            } catch (ResourceNotFoundException ex) {
                if (normalizedKey.startsWith("stores/1/")) {
                    return loadR2Resource(normalizedKey.substring("stores/1/".length()));
                }
                throw ex;
            }
        }

        try {
            return loadLocalResource(normalizedKey);
        } catch (ResourceNotFoundException ex) {
            if (normalizedKey.startsWith("stores/1/")) {
                return loadLocalResource(normalizedKey.substring("stores/1/".length()));
            }
            throw ex;
        }
    }

    private Resource loadR2Resource(String objectKey) {
        try {
            ResponseInputStream<GetObjectResponse> objectStream = s3Client.getObject(
                    GetObjectRequest.builder()
                            .bucket(r2BucketName)
                            .key(objectKey)
                            .build()
            );
            Long length = objectStream.response() != null ? objectStream.response().contentLength() : null;
            return new NamedInputStreamResource(objectStream, extractLeafFileName(objectKey), length);
        } catch (NoSuchKeyException ex) {
            throw new ResourceNotFoundException("File not found");
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                throw new ResourceNotFoundException("File not found");
            }
            throw ex;
        }
    }

    private Resource loadLocalResource(String normalizedKey) {
        try {
            Path filePath = resolveLocalPath(normalizedKey);
            Resource resource = new UrlResource(filePath.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new ResourceNotFoundException("File not found");
        } catch (MalformedURLException ex) {
            throw new ResourceNotFoundException("File not found");
        }
    }

    @Override
    public void deleteFile(String fileName) {
        String normalizedKey = normalizeObjectKey(fileName);
        if (storageProvider == StorageProvider.R2) {
            try {
                s3Client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(r2BucketName)
                        .key(normalizedKey)
                        .build());
                return;
            } catch (S3Exception ex) {
                throw new RuntimeException("Failed to delete file " + fileName, ex);
            }
        }

        try {
            Path filePath = resolveLocalPath(normalizedKey);
            if (filePath.equals(this.fileStorageLocation)) {
                throw new IllegalArgumentException("Invalid file path");
            }
            Files.deleteIfExists(filePath);
        } catch (IOException ex) {
            throw new RuntimeException("Failed to delete file " + fileName, ex);
        }
    }

    private void persistStream(String objectKey, InputStream input, long contentLength, String contentType) throws IOException {
        if (storageProvider == StorageProvider.R2) {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(r2BucketName)
                            .key(objectKey)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromInputStream(input, contentLength)
            );
            return;
        }
        Path finalPath = resolveLocalPath(objectKey);
        Files.createDirectories(finalPath.getParent());
        Files.copy(input, finalPath, StandardCopyOption.REPLACE_EXISTING);
    }

    private void persistBytes(String objectKey, byte[] content, String contentType) throws IOException {
        if (storageProvider == StorageProvider.R2) {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(r2BucketName)
                            .key(objectKey)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromBytes(content)
            );
            return;
        }
        Path finalPath = resolveLocalPath(objectKey);
        Files.createDirectories(finalPath.getParent());
        Files.write(finalPath, content);
    }

    private Path resolveLocalPath(String normalizedKey) {
        Path resolved = this.fileStorageLocation.resolve(normalizedKey).normalize();
        if (!resolved.startsWith(this.fileStorageLocation)) {
            throw new IllegalArgumentException("Invalid file path");
        }
        return resolved;
    }

    private String normalizeOptionalSubDirectory(String subDirectory) {
        if (subDirectory == null || subDirectory.trim().isEmpty()) {
            return "";
        }
        return validateSubDirectory(subDirectory, "Invalid characters in directory type");
    }

    private String normalizeRequiredSubDirectory(String subDirectory, String errorMessage) {
        if (subDirectory == null || subDirectory.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return validateSubDirectory(subDirectory, errorMessage);
    }

    private String validateSubDirectory(String subDirectory, String errorMessage) {
        String cleaned = subDirectory.trim().replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        while (cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.isEmpty() || cleaned.contains("..")) {
            throw new IllegalArgumentException(errorMessage);
        }
        return cleaned;
    }

    private String buildObjectKey(String normalizedDir, String extension) {
        String leaf = UUID.randomUUID() + extension;
        String basePath = normalizedDir.isEmpty() ? leaf : normalizedDir + "/" + leaf;
        Long storeId = com.sanitaryware.crm.security.TenantContext.getStoreId();
        if (storeId != null && !basePath.startsWith("stores/")) {
            return "stores/" + storeId + "/" + basePath;
        }
        return basePath;
    }

    private String normalizeObjectKey(String fileName) {
        if (!hasText(fileName)) {
            throw new IllegalArgumentException("Invalid file path");
        }
        String cleaned = fileName.trim().replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        if (cleaned.isEmpty() || cleaned.contains("..")) {
            throw new IllegalArgumentException("Invalid file path");
        }
        return cleaned;
    }

    private String extractLeafFileName(String objectKey) {
        int lastSlash = objectKey.lastIndexOf('/');
        return lastSlash >= 0 ? objectKey.substring(lastSlash + 1) : objectKey;
    }

    private void validateUpload(MultipartFile file, String extension) throws IOException {
        if (file.isEmpty() || file.getSize() <= 0) {
            throw new IllegalArgumentException("File must not be empty");
        }
        if (file.getSize() > MAX_UPLOAD_SIZE_BYTES) {
            throw new IllegalArgumentException("File exceeds the maximum allowed size");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_MEDIA_TYPES.get(extension).contains(contentType.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("File media type does not match its extension");
        }

        try (InputStream input = file.getInputStream()) {
            byte[] signature = input.readNBytes(8);
            if (!hasExpectedSignature(extension, signature)) {
                throw new IllegalArgumentException("File content does not match its extension");
            }
        }
    }

    private boolean hasExpectedSignature(String extension, byte[] signature) {
        return switch (extension) {
            case ".jpg", ".jpeg" -> startsWith(signature, 0xFF, 0xD8, 0xFF);
            case ".png" -> startsWith(signature, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case ".pdf" -> startsWith(signature, 0x25, 0x50, 0x44, 0x46, 0x2D);
            case ".doc" -> startsWith(signature, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1);
            case ".docx", ".xlsx" -> startsWith(signature, 0x50, 0x4B, 0x03, 0x04);
            case ".csv" -> isTextual(signature);
            default -> false;
        };
    }

    private String defaultContentType(String extension) {
        List<String> candidates = ALLOWED_MEDIA_TYPES.get(extension);
        return (candidates != null && !candidates.isEmpty()) ? candidates.get(0) : "application/octet-stream";
    }

    private boolean startsWith(byte[] data, int... expected) {
        if (data.length < expected.length) return false;
        for (int index = 0; index < expected.length; index++) {
            if (Byte.toUnsignedInt(data[index]) != expected[index]) return false;
        }
        return true;
    }

    private boolean isTextual(byte[] data) {
        for (byte value : data) {
            int unsigned = Byte.toUnsignedInt(value);
            if (unsigned == 0 || (unsigned < 9) || (unsigned > 13 && unsigned < 32)) return false;
        }
        return true;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String requireNonBlank(String value, String propertyName) {
        if (!hasText(value)) {
            throw new IllegalStateException(propertyName + " must be configured when R2 storage is enabled");
        }
        return value.trim();
    }

    private static final class NamedInputStreamResource extends InputStreamResource {
        private final String filename;
        private final Long contentLength;

        private NamedInputStreamResource(InputStream inputStream, String filename, Long contentLength) {
            super(inputStream);
            this.filename = filename;
            this.contentLength = contentLength;
        }

        @Override
        public String getFilename() {
            return filename;
        }

        @Override
        public long contentLength() throws IOException {
            if (contentLength != null && contentLength >= 0) {
                return contentLength;
            }
            throw new IOException("Content length unavailable for streamed R2 object");
        }
    }
}
