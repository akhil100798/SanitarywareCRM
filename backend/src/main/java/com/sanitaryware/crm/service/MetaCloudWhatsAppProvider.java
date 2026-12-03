package com.sanitaryware.crm.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.dto.WhatsAppMessageResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

@Component
@Order(1)
@Slf4j
public class MetaCloudWhatsAppProvider implements WhatsAppProvider {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiToken;
    private final String phoneNumberId;
    private final String apiVersion;
    private final String apiBaseUrl;

    @Autowired
    public MetaCloudWhatsAppProvider(
            ObjectMapper objectMapper,
            @Value("${whatsapp.cloud.api-token:${WHATSAPP_API_TOKEN:}}") String apiToken,
            @Value("${whatsapp.cloud.phone-number-id:${WHATSAPP_PHONE_NUMBER_ID:}}") String phoneNumberId,
            @Value("${whatsapp.cloud.api-version:v20.0}") String apiVersion,
            @Value("${whatsapp.cloud.api-base-url:https://graph.facebook.com}") String apiBaseUrl) {
        this(
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                apiToken,
                phoneNumberId,
                apiVersion,
                apiBaseUrl
        );
    }

    MetaCloudWhatsAppProvider(ObjectMapper objectMapper,
                              HttpClient httpClient,
                              String apiToken,
                              String phoneNumberId,
                              String apiVersion,
                              String apiBaseUrl) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.apiToken = apiToken;
        this.phoneNumberId = phoneNumberId;
        this.apiVersion = apiVersion;
        this.apiBaseUrl = apiBaseUrl;
    }

    @Override
    public String getProviderName() {
        return "META_CLOUD";
    }

    @Override
    public boolean isConfigured() {
        return hasText(apiToken)
                && !apiToken.contains("your_whatsapp_api_token")
                && hasText(phoneNumberId)
                && !phoneNumberId.contains("your_phone_number_id");
    }

    @Override
    public WhatsAppMessageResponse send(String recipientE164, String messageText) {
        if (!isConfigured()) {
            throw new IllegalStateException("Meta WhatsApp Cloud API is not configured");
        }
        try {
            String recipientDigits = recipientE164.replaceAll("[^0-9]", "");
            String endpoint = apiBaseUrl.replaceAll("/+$", "") + "/" + apiVersion + "/" + phoneNumberId.trim() + "/messages";
            String payload = objectMapper.writeValueAsString(Map.of(
                    "messaging_product", "whatsapp",
                    "recipient_type", "individual",
                    "to", recipientDigits,
                    "type", "text",
                    "text", Map.of(
                            "preview_url", false,
                            "body", messageText
                    )
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + apiToken.trim())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body() != null ? response.body() : "{}");
                String messageId = root.path("messages").path(0).path("id").asText(null);
                log.info("Dispatched WhatsApp message to {} via Meta Cloud API (id={})", recipientE164, messageId);
                return WhatsAppMessageResponse.builder()
                        .status("SENT")
                        .messageId(messageId)
                        .recipient(recipientE164)
                        .message(messageText)
                        .timestamp(LocalDateTime.now())
                        .detail("Message dispatched successfully via Meta WhatsApp Cloud API")
                        .build();
            }

            log.error("Meta Cloud API returned HTTP {} for recipient {}: {}", response.statusCode(), recipientE164, response.body());
            return WhatsAppMessageResponse.builder()
                    .status("FAILED")
                    .recipient(recipientE164)
                    .message(messageText)
                    .timestamp(LocalDateTime.now())
                    .detail("Meta Cloud API error HTTP " + response.statusCode())
                    .build();
        } catch (Exception ex) {
            log.error("Meta Cloud API dispatch failed for {}: {}", recipientE164, ex.getMessage(), ex);
            return WhatsAppMessageResponse.builder()
                    .status("FAILED")
                    .recipient(recipientE164)
                    .message(messageText)
                    .timestamp(LocalDateTime.now())
                    .detail("Meta Cloud transmission failed: " + ex.getMessage())
                    .build();
        }
    }

    private static boolean hasText(String val) {
        return val != null && !val.trim().isEmpty();
    }
}
