package com.sanitaryware.crm.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.entity.NotificationDispatchLog;
import com.sanitaryware.crm.repository.NotificationDispatchLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/webhooks/whatsapp")
@RequiredArgsConstructor
@Slf4j
public class WhatsAppWebhookController {

    private final NotificationDispatchLogRepository dispatchLogRepository;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private Environment environment;

    @Value("${whatsapp.webhook.verify-token:${WHATSAPP_WEBHOOK_VERIFY_TOKEN:}}")
    private String verifyToken;

    @Value("${whatsapp.cloud.app-secret:${WHATSAPP_APP_SECRET:}}")
    private String appSecret;

    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> verifyWebhook(
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if ("subscribe".equals(mode)
                && verifyToken != null && !verifyToken.isBlank()
                && token != null
                && MessageDigest.isEqual(verifyToken.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.ok(challenge != null ? challenge : "");
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Forbidden");
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> receiveWebhook(
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signatureHeader,
            @RequestBody(required = false) String rawBody) {
        String body = rawBody != null ? rawBody : "{}";
        boolean isDevOrQa = environment != null && environment.acceptsProfiles(Profiles.of("dev", "qa"));
        if (appSecret == null || appSecret.isBlank()) {
            if (!isDevOrQa) {
                log.warn("Rejecting WhatsApp webhook POST: WHATSAPP_APP_SECRET is not configured");
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("error", "Webhook verification secret not configured"));
            }
        } else if (!isValidSignature(body, signatureHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid webhook signature"));
        }

        int processed = 0;
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode entries = root.path("entry");
            if (entries.isArray()) {
                for (JsonNode entry : entries) {
                    JsonNode changes = entry.path("changes");
                    if (!changes.isArray()) continue;
                    for (JsonNode change : changes) {
                        JsonNode statuses = change.path("value").path("statuses");
                        if (!statuses.isArray()) continue;
                        for (JsonNode statusNode : statuses) {
                            recordStatusUpdate(statusNode);
                            processed++;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to parse WhatsApp webhook payload: {}", ex.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", "Malformed webhook payload"));
        }

        return ResponseEntity.ok(Map.of("received", true, "statusesProcessed", processed));
    }

    private void recordStatusUpdate(JsonNode statusNode) {
        String externalId = statusNode.path("id").asText(null);
        String rawStatus = statusNode.path("status").asText("UNKNOWN");
        String mappedStatus = rawStatus.toUpperCase();
        String recipient = statusNode.path("recipient_id").asText("unknown");
        String errorDetail = extractErrors(statusNode.path("errors"));

        Long resolvedStoreId = null;
        if (externalId != null && !externalId.isBlank()) {
            Optional<NotificationDispatchLog> existingOpt = dispatchLogRepository
                    .findTopByExternalMessageIdOrderByIdDesc(externalId);
            if (existingOpt.isPresent()) {
                NotificationDispatchLog existing = existingOpt.get();
                resolvedStoreId = existing.getStoreId();
                existing.setDeliveryStatus(mappedStatus);
                if (errorDetail != null) {
                    existing.setErrorDetail(errorDetail);
                }
                if (existing.getSentAt() == null && !"FAILED".equals(mappedStatus)) {
                    existing.setSentAt(LocalDateTime.now());
                }
                dispatchLogRepository.save(existing);
            }
        }

        if (resolvedStoreId == null) {
            log.warn("Ignoring unmapped WhatsApp webhook status update (externalId={}, status={}): no matching store dispatch log found",
                    externalId, mappedStatus);
            return;
        }

        dispatchLogRepository.save(NotificationDispatchLog.builder()
                .storeId(resolvedStoreId)
                .channel("WHATSAPP")
                .recipient(recipient)
                .subject("Meta Webhook Delivery Status")
                .messageContent("WhatsApp webhook status: " + mappedStatus)
                .notificationType("WHATSAPP_WEBHOOK_STATUS")
                .deliveryStatus(mappedStatus)
                .errorDetail(errorDetail)
                .externalMessageId(externalId)
                .referenceNumber(externalId)
                .sentAt("FAILED".equals(mappedStatus) ? null : LocalDateTime.now())
                .build());
    }

    private String extractErrors(JsonNode errorsNode) {
        if (!errorsNode.isArray() || errorsNode.isEmpty()) {
            return null;
        }
        JsonNode first = errorsNode.get(0);
        String title = first.path("title").asText("");
        String message = first.path("message").asText("");
        String combined = (title + " " + message).trim();
        return combined.isEmpty() ? first.toString() : combined;
    }

    private boolean isValidSignature(String payload, String signatureHeader) {
        if (signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String expected = "sha256=" + HexFormat.of().formatHex(digest);
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.getBytes(StandardCharsets.UTF_8)
            );
        } catch (Exception ex) {
            return false;
        }
    }
}
