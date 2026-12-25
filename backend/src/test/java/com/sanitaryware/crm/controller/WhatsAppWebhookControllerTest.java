package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.WhatsAppMessageResponse;
import com.sanitaryware.crm.entity.NotificationDispatchLog;
import com.sanitaryware.crm.repository.NotificationDispatchLogRepository;
import com.sanitaryware.crm.service.WhatsAppService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
@TestPropertySource(properties = {
        "whatsapp.webhook.verify-token=crm-verify-secret-123",
        "whatsapp.cloud.app-secret=meta-app-secret-xyz"
})
class WhatsAppWebhookControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private NotificationDispatchLogRepository dispatchLogRepository;
    @Autowired private WhatsAppService whatsAppService;

    @Test
    void verifyWebhookRequiresMatchingToken() throws Exception {
        mockMvc.perform(get("/api/webhooks/whatsapp")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "crm-verify-secret-123")
                        .param("hub.challenge", "challenge-98765"))
                .andExpect(status().isOk())
                .andExpect(content().string("challenge-98765"));

        mockMvc.perform(get("/api/webhooks/whatsapp")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "wrong-token")
                        .param("hub.challenge", "challenge-98765"))
                .andExpect(status().isForbidden());
    }

    @Test
    void webhookStatusUpdatesDispatchLogAndRejectsInvalidHmacSignature() throws Exception {
        String wamid = "wamid.test." + UUID.randomUUID();
        NotificationDispatchLog initial = dispatchLogRepository.save(NotificationDispatchLog.builder()
                .storeId(1L)
                .channel("WHATSAPP")
                .recipient("+919876543210")
                .subject("WhatsApp - QUOTATION_SHARE")
                .messageContent("Your quotation is ready")
                .notificationType("QUOTATION_SHARE")
                .deliveryStatus("SENT")
                .externalMessageId(wamid)
                .sentAt(LocalDateTime.now())
                .build());

        String webhookPayload = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "changes": [{
                      "value": {
                        "statuses": [{
                          "id": "%s",
                          "status": "delivered",
                          "recipient_id": "919876543210"
                        }]
                      }
                    }]
                  }]
                }
                """.formatted(wamid);

        // Invalid signature rejected
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Hub-Signature-256", "sha256=deadbeef")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isUnauthorized());

        String validSig = sign(webhookPayload, "meta-app-secret-xyz");
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Hub-Signature-256", validSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true))
                .andExpect(jsonPath("$.statusesProcessed").value(1));

        NotificationDispatchLog updated = dispatchLogRepository.findById(initial.getId()).orElseThrow();
        assertEquals("DELIVERED", updated.getDeliveryStatus());

        assertTrue(dispatchLogRepository.findAll().stream().anyMatch(entry ->
                "WHATSAPP_WEBHOOK_STATUS".equals(entry.getNotificationType())
                        && wamid.equals(entry.getExternalMessageId())
                        && "DELIVERED".equals(entry.getDeliveryStatus())
        ));
    }

    @Test
    void webhookIgnoresUnmappedMessageWithoutDefaultingToStoreOne() throws Exception {
        String unknownWamid = "wamid.unknown." + UUID.randomUUID();
        String webhookPayload = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "changes": [{
                      "value": {
                        "statuses": [{
                          "id": "%s",
                          "status": "delivered",
                          "recipient_id": "919999000000"
                        }]
                      }
                    }]
                  }]
                }
                """.formatted(unknownWamid);

        String validSig = sign(webhookPayload, "meta-app-secret-xyz");
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Hub-Signature-256", validSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookPayload))
                .andExpect(status().isOk());

        assertTrue(dispatchLogRepository.findTopByExternalMessageIdOrderByIdDesc(unknownWamid).isEmpty());
    }

    @Test
    void whatsAppServiceSimulatesAndLogsWhenProvidersUnconfigured() {
        WhatsAppMessageResponse response = whatsAppService.sendMessage("+919811223344", "Simulation check");
        assertEquals("SIMULATED", response.getStatus());
        assertNotNull(response.getMessageId());

        NotificationDispatchLog saved = dispatchLogRepository
                .findTopByExternalMessageIdOrderByIdDesc(response.getMessageId())
                .orElseThrow();
        assertEquals("SIMULATED", saved.getDeliveryStatus());
        assertEquals("WHATSAPP", saved.getChannel());
    }

    private String sign(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
