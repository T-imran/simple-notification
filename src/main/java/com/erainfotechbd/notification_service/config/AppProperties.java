package com.erainfotechbd.notification_service.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Every tunable of the service, bound from the {@code app.*} namespace (see application.yaml). */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Mail mail, Limits limits, Dispatch dispatch, Batch batch, Maintenance maintenance,
                            Retention retention) {

    public record Mail(String from, String fromName, String mailtrapToken) {
    }

    public record Limits(int maxMessagesPerRequest, int maxRecipientsPerMessage, int maxAttachmentsPerMessage,
                         long maxAttachmentBytes, long maxTotalAttachmentBytes) {
    }

    public record Dispatch(int maxAttempts, Duration retryBaseDelay, Duration retryMaxDelay, Duration lockTimeout,
                           boolean clearAttachmentsOnSent) {
    }

    /** gridSize = parallel partitions; chunkSize = rows claimed per pull and per chunk transaction. */
    public record Batch(boolean enabled, long intervalMs, long initialDelayMs, int gridSize, int chunkSize,
                        int maxRowsPerRun) {
    }

    public record Maintenance(long intervalMs) {
    }

    public record Retention(String purgeCron, int days) {
    }
}
