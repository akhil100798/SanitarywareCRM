package com.sanitaryware.crm.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sanitaryware.crm.dto.WhatsAppMessageResponse;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class MetaCloudWhatsAppProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void isConfiguredRequiresNonBlankTokenAndPhoneNumberId() {
        MetaCloudWhatsAppProvider blank = new MetaCloudWhatsAppProvider(
                objectMapper, HttpClient.newHttpClient(), "", "", "v20.0", "https://graph.facebook.com");
        assertFalse(blank.isConfigured());

        MetaCloudWhatsAppProvider configured = new MetaCloudWhatsAppProvider(
                objectMapper, HttpClient.newHttpClient(), "meta-token-123", "1092837465", "v20.0", "https://graph.facebook.com");
        assertTrue(configured.isConfigured());
        assertEquals("META_CLOUD", configured.getProviderName());
    }

    @Test
    void sendPostsToMetaCloudApiAndExtractsWamid() throws Exception {
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedPath = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedPath.set(exchange.getRequestURI().getPath());
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"messaging_product\":\"whatsapp\",\"messages\":[{\"id\":\"wamid.HBgMOTE5ODc2NTQzMjEw\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            MetaCloudWhatsAppProvider provider = new MetaCloudWhatsAppProvider(
                    objectMapper, HttpClient.newHttpClient(), "meta-live-token", "5551234", "v20.0", baseUrl);

            WhatsAppMessageResponse response = provider.send("+919876543210", "Quotation QT-101 ready");

            assertEquals("SENT", response.getStatus());
            assertEquals("wamid.HBgMOTE5ODc2NTQzMjEw", response.getMessageId());
            assertEquals("Bearer meta-live-token", capturedAuth.get());
            assertEquals("/v20.0/5551234/messages", capturedPath.get());
            assertTrue(capturedBody.get().contains("\"to\":\"919876543210\""));
            assertTrue(capturedBody.get().contains("Quotation QT-101 ready"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendReturnsFailedStatusOnNon2xxResponse() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] resp = "{\"error\":{\"message\":\"Invalid OAuth access token\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            MetaCloudWhatsAppProvider provider = new MetaCloudWhatsAppProvider(
                    objectMapper, HttpClient.newHttpClient(), "bad-token", "5551234", "v20.0", baseUrl);

            WhatsAppMessageResponse response = provider.send("+919876543210", "Test");
            assertEquals("FAILED", response.getStatus());
            assertTrue(response.getDetail().contains("HTTP 401"));
        } finally {
            server.stop(0);
        }
    }
}
