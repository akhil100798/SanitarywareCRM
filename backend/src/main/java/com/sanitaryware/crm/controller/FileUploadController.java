package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.service.FileUploadService;
import com.sanitaryware.crm.service.FileDownloadAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileUploadController {

    private static final Set<String> ALLOWED_UPLOAD_TYPES = Set.of("general", "products", "billpads", "invoices");
    private static final Set<String> PUBLIC_PRODUCT_IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png");
    private static final Set<String> PUBLIC_PRODUCT_IMAGE_MIME_TYPES = Set.of("image/jpeg", "image/png");

    private final FileUploadService fileUploadService;
    private final FileDownloadAuthorizationService fileDownloadAuthorizationService;

    @PostMapping("/upload")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Map<String, String>> uploadFile(@RequestParam("file") MultipartFile file, 
                                                          @RequestParam(value = "type", defaultValue = "general") String type) {
        String normalizedType = normalizeAndValidateType(type);
        if ("products".equals(normalizedType)) {
            validatePublicProductImage(file);
        }

        String fileName = fileUploadService.storeFile(file, normalizedType);

        String fileDownloadUri = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/files/download/")
                .path(fileName)
                .toUriString();

        Map<String, String> response = new HashMap<>();
        response.put("fileName", fileName);
        response.put("fileDownloadUri", fileDownloadUri);
        response.put("fileType", file.getContentType());
        response.put("size", String.valueOf(file.getSize()));

        return ResponseEntity.ok(response);
    }

    @GetMapping("/download/stores/{storeId:[0-9]+}/{type}/{subType}/{fileName:.+}")
    public ResponseEntity<Resource> downloadStoreNestedFile(@PathVariable Long storeId,
                                                            @PathVariable String type,
                                                            @PathVariable String subType,
                                                            @PathVariable String fileName,
                                                            HttpServletRequest request) {
        return serveFile("stores/" + storeId + "/" + type + "/" + subType, fileName, request);
    }

    @GetMapping("/download/stores/{storeId:[0-9]+}/{type}/{fileName:.+}")
    public ResponseEntity<Resource> downloadStoreFile(@PathVariable Long storeId,
                                                      @PathVariable String type,
                                                      @PathVariable String fileName,
                                                      HttpServletRequest request) {
        return serveFile("stores/" + storeId + "/" + type, fileName, request);
    }

    @GetMapping("/download/{type}/{subType}/{fileName:.+}")
    public ResponseEntity<Resource> downloadNestedFile(@PathVariable String type,
                                                       @PathVariable String subType,
                                                       @PathVariable String fileName,
                                                       HttpServletRequest request) {
        return serveFile(type + "/" + subType, fileName, request);
    }

    @GetMapping("/download/{type}/{fileName:.+}")
    public ResponseEntity<Resource> downloadFile(@PathVariable String type,
                                                 @PathVariable String fileName,
                                                 HttpServletRequest request) {
        return serveFile(type, fileName, request);
    }

    private ResponseEntity<Resource> serveFile(String type, String fileName, HttpServletRequest request) {
        validateDownloadFileName(fileName);
        fileDownloadAuthorizationService.authorizeDownload(type, fileName);
        // Load file as Resource
        Resource resource = fileUploadService.loadFileAsResource(type + "/" + fileName);
        if (resource == null || !resource.exists() || !resource.isReadable()) {
            throw new com.sanitaryware.crm.exception.ResourceNotFoundException("File not found");
        }

        // Try to determine file's content type
        String contentType = null;
        try {
            if (resource.getFile() != null) {
                contentType = request.getServletContext().getMimeType(resource.getFile().getAbsolutePath());
            }
        } catch (Exception ex) {
            // Fallback
        }

        // Fallback to the default content type if type could not be determined
        if (contentType == null) {
            String lowerName = fileName.toLowerCase();
            if (lowerName.endsWith(".png")) {
                contentType = "image/png";
            } else if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) {
                contentType = "image/jpeg";
            } else if (lowerName.endsWith(".webp")) {
                contentType = "image/webp";
            } else if (lowerName.endsWith(".pdf")) {
                contentType = "application/pdf";
            } else {
                contentType = "application/octet-stream";
            }
        }

        String disposition = contentType.startsWith("image/") ? "inline" : "attachment";

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition + "; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }

    private void validateDownloadFileName(String fileName) {
        if (fileName == null || fileName.isBlank() || fileName.startsWith(".")
                || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")
                || fileName.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid file name");
        }
    }

    private String normalizeAndValidateType(String type) {
        String normalized = (type == null || type.isBlank()) ? "general" : type.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_UPLOAD_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported upload type");
        }
        return normalized;
    }

    private void validatePublicProductImage(MultipartFile file) {
        if (file == null || file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()) {
            throw new IllegalArgumentException("Product image filename is required");
        }
        String lowerName = file.getOriginalFilename().trim().toLowerCase(Locale.ROOT);
        boolean validExt = PUBLIC_PRODUCT_IMAGE_EXTENSIONS.stream().anyMatch(lowerName::endsWith);
        String contentType = file.getContentType() != null ? file.getContentType().trim().toLowerCase(Locale.ROOT) : "";
        if (!validExt || !PUBLIC_PRODUCT_IMAGE_MIME_TYPES.contains(contentType)) {
            throw new IllegalArgumentException("Public product uploads only allow JPG and PNG images");
        }
    }
}
