package com.sanitaryware.crm.config;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.SentryEvent;
import io.sentry.SentryOptions;
import io.sentry.protocol.Message;
import io.sentry.protocol.Request;
import io.sentry.protocol.SentryException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Configures Sentry PII scrubbing so passwords, JWTs, auth headers, and phone numbers
 * are stripped before any telemetry leaves the backend.
 */
@Configuration
public class SentryObservabilityConfig {

    private static final String REDACTED = "[REDACTED]";
    private static final Pattern JWT_PATTERN = Pattern.compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");
    private static final Pattern PASSWORD_KV_PATTERN = Pattern.compile(
            "(?i)(\"?(?:password|currentPassword|newPassword|secret|token|refreshToken|accessToken)\"?\\s*[:=]\\s*\")([^\"]*)(\")");
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._-]+");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?<!\\d)(?:\\+91[-\\s]?|0)?[6-9]\\d{9}(?!\\d)");

    @Bean
    public SentryOptions.BeforeSendCallback sentryBeforeSendCallback() {
        return (event, hint) -> scrubEvent(event);
    }

    @Bean
    public SentryOptions.BeforeBreadcrumbCallback sentryBeforeBreadcrumbCallback() {
        return (breadcrumb, hint) -> scrubBreadcrumb(breadcrumb);
    }

    static SentryEvent scrubEvent(SentryEvent event) {
        if (event == null) {
            return null;
        }
        event.setUser(null);

        Request req = event.getRequest();
        if (req != null) {
            req.setCookies(null);
            req.setData(null);
            req.setQueryString(scrubText(req.getQueryString()));
            if (req.getHeaders() != null) {
                Map<String, String> cleaned = new HashMap<>();
                for (Map.Entry<String, String> entry : req.getHeaders().entrySet()) {
                    String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
                    if (isSensitiveKey(key)) {
                        cleaned.put(entry.getKey(), REDACTED);
                    } else {
                        cleaned.put(entry.getKey(), scrubText(entry.getValue()));
                    }
                }
                req.setHeaders(cleaned);
            }
        }

        Message msg = event.getMessage();
        if (msg != null) {
            msg.setMessage(scrubText(msg.getMessage()));
            msg.setFormatted(scrubText(msg.getFormatted()));
        }

        List<SentryException> exceptions = event.getExceptions();
        if (exceptions != null) {
            for (SentryException ex : exceptions) {
                if (ex.getValue() != null) {
                    ex.setValue(scrubText(ex.getValue()));
                }
            }
        }

        Map<String, Object> extras = event.getExtras();
        if (extras != null) {
            for (Map.Entry<String, Object> entry : new HashMap<>(extras).entrySet()) {
                if (entry.getKey() != null && isSensitiveKey(entry.getKey().toLowerCase(Locale.ROOT))) {
                    event.setExtra(entry.getKey(), REDACTED);
                } else if (entry.getValue() instanceof String str) {
                    event.setExtra(entry.getKey(), scrubText(str));
                }
            }
        }
        return event;
    }

    static Breadcrumb scrubBreadcrumb(Breadcrumb breadcrumb) {
        if (breadcrumb == null) {
            return null;
        }
        if (breadcrumb.getMessage() != null) {
            breadcrumb.setMessage(scrubText(breadcrumb.getMessage()));
        }
        Map<String, Object> data = breadcrumb.getData();
        if (data != null) {
            for (Map.Entry<String, Object> entry : new HashMap<>(data).entrySet()) {
                if (entry.getKey() != null && isSensitiveKey(entry.getKey().toLowerCase(Locale.ROOT))) {
                    breadcrumb.setData(entry.getKey(), REDACTED);
                } else if (entry.getValue() instanceof String str) {
                    breadcrumb.setData(entry.getKey(), scrubText(str));
                }
            }
        }
        return breadcrumb;
    }

    static String scrubText(String input) {
        if (input == null) {
            return null;
        }
        String scrubbed = JWT_PATTERN.matcher(input).replaceAll(REDACTED);
        scrubbed = BEARER_PATTERN.matcher(scrubbed).replaceAll("Bearer " + REDACTED);
        scrubbed = PASSWORD_KV_PATTERN.matcher(scrubbed).replaceAll("$1" + REDACTED + "$3");
        scrubbed = PHONE_PATTERN.matcher(scrubbed).replaceAll(REDACTED);
        return scrubbed;
    }

    private static boolean isSensitiveKey(String lowerKey) {
        return lowerKey.contains("authorization")
                || lowerKey.contains("cookie")
                || lowerKey.contains("password")
                || lowerKey.contains("secret")
                || lowerKey.contains("token")
                || lowerKey.contains("phone")
                || lowerKey.contains("mobile");
    }
}
