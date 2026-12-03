package com.sanitaryware.crm.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class CrmMetricsService {

    public static final String PDF_GENERATION_TIMER = "crm.pdf.generation";
    public static final String REPORT_GENERATION_TIMER = "crm.report.generation";
    public static final String AUTH_LOGIN_TIMER = "crm.auth.login";

    private final MeterRegistry meterRegistry;

    public CrmMetricsService(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
    }

    public <T> T recordPdf(String documentType, Supplier<T> action) {
        return recordTimer(PDF_GENERATION_TIMER, "document", documentType, action);
    }

    public <T> T recordReport(String reportType, Supplier<T> action) {
        return recordTimer(REPORT_GENERATION_TIMER, "report", reportType, action);
    }

    public void recordLogin(String outcome, long elapsedNanos) {
        if (meterRegistry == null) {
            return;
        }
        Timer.builder(AUTH_LOGIN_TIMER)
                .description("Authentication login attempt duration")
                .tag("outcome", outcome != null ? outcome : "unknown")
                .register(meterRegistry)
                .record(Math.max(0L, elapsedNanos), TimeUnit.NANOSECONDS);
    }

    public static <T> T timePdf(CrmMetricsService metrics, String documentType, Supplier<T> action) {
        return metrics == null ? action.get() : metrics.recordPdf(documentType, action);
    }

    public static <T> T timeReport(CrmMetricsService metrics, String reportType, Supplier<T> action) {
        return metrics == null ? action.get() : metrics.recordReport(reportType, action);
    }

    private <T> T recordTimer(String metricName, String tagKey, String tagValue, Supplier<T> action) {
        if (meterRegistry == null) {
            return action.get();
        }
        Timer.Sample sample = Timer.start(meterRegistry);
        String outcome = "success";
        try {
            return action.get();
        } catch (RuntimeException ex) {
            outcome = "error";
            throw ex;
        } finally {
            sample.stop(Timer.builder(metricName)
                    .tag(tagKey, tagValue != null ? tagValue : "unknown")
                    .tag("outcome", outcome)
                    .register(meterRegistry));
        }
    }
}
