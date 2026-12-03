package com.sanitaryware.crm.config;

import io.sentry.Breadcrumb;
import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.User;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SentryObservabilityConfigTest {

    @Test
    void scrubEventRemovesUsersCookiesAndRedactsJwtsPasswordsAndPhones() {
        SentryEvent event = new SentryEvent();
        User user = new User();
        user.setEmail("owner@store.com");
        user.setIpAddress("10.0.0.1");
        event.setUser(user);

        Request req = new Request();
        req.setCookies("crm_refresh_token=secret-cookie");
        req.setData("{\"password\":\"MyPass123!\"}");
        req.setHeaders(Map.of(
                "Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig",
                "Cookie", "crm_refresh_token=abc",
                "X-Request-Id", "req-abc-123"
        ));
        event.setRequest(req);

        Message msg = new Message();
        msg.setMessage("Failed login token eyJhbGciOiJIUzI1NiJ9.payload123.sig456 for phone +91 9876543210");
        event.setMessage(msg);

        SentryException sentryEx = new SentryException();
        sentryEx.setValue("Error {\"password\":\"TopSecret1!\"} phone 9876543210");
        event.setExceptions(List.of(sentryEx));
        event.setExtra("phoneNumber", "+919876543210");

        SentryEvent scrubbed = SentryObservabilityConfig.scrubEvent(event);

        assertNull(scrubbed.getUser());
        assertNull(scrubbed.getRequest().getCookies());
        assertNull(scrubbed.getRequest().getData());
        assertEquals("[REDACTED]", scrubbed.getRequest().getHeaders().get("Authorization"));
        assertEquals("[REDACTED]", scrubbed.getRequest().getHeaders().get("Cookie"));
        assertEquals("req-abc-123", scrubbed.getRequest().getHeaders().get("X-Request-Id"));
        assertFalse(scrubbed.getMessage().getMessage().contains("9876543210"));
        assertFalse(scrubbed.getMessage().getMessage().contains("eyJhbGciOiJIUzI1NiJ9"));
        assertFalse(scrubbed.getExceptions().get(0).getValue().contains("TopSecret1!"));
        assertFalse(scrubbed.getExceptions().get(0).getValue().contains("9876543210"));
        assertEquals("[REDACTED]", scrubbed.getExtras().get("phoneNumber"));
    }

    @Test
    void scrubBreadcrumbStripsAuthHeadersAndPhoneNumbers() {
        Breadcrumb breadcrumb = new Breadcrumb();
        breadcrumb.setMessage("POST failed for +919876543210 with Bearer eyJhbGciOiJIUzI1NiJ9.abc.xyz");
        breadcrumb.setData("authorization", "Bearer abc.def.ghi");
        breadcrumb.setData("url", "/api/orders");

        Breadcrumb scrubbed = SentryObservabilityConfig.scrubBreadcrumb(breadcrumb);

        assertFalse(scrubbed.getMessage().contains("9876543210"));
        assertFalse(scrubbed.getMessage().contains("eyJhbGciOiJIUzI1NiJ9"));
        assertEquals("[REDACTED]", scrubbed.getData("authorization"));
        assertEquals("/api/orders", scrubbed.getData("url"));
    }
}
