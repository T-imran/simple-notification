package com.erainfotechbd.notification_service.batch;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.domain.RetryPolicy;
import com.erainfotechbd.notification_service.domain.SendOutcome;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** Persists the outcomes of a chunk in one transaction: SENT, back to PENDING with back-off, or terminal FAILED. */
@Component
public class EmailItemWriter implements ItemWriter<SendOutcome> {

    private static final Logger log = LoggerFactory.getLogger(EmailItemWriter.class);

    private final EmailQueueRepository queue;
    private final RetryPolicy retry;
    private final boolean clearAttachments;
    private final Counter sent;
    private final Counter retried;
    private final Counter failed;

    public EmailItemWriter(EmailQueueRepository queue, AppProperties props, MeterRegistry metrics) {
        this.queue = queue;
        AppProperties.Dispatch d = props.dispatch();
        this.retry = new RetryPolicy(d.maxAttempts(), d.retryBaseDelay(), d.retryMaxDelay());
        this.clearAttachments = d.clearAttachmentsOnSent();
        this.sent = Counter.builder("notification.email").tag("outcome", "sent").register(metrics);
        this.retried = Counter.builder("notification.email").tag("outcome", "retry").register(metrics);
        this.failed = Counter.builder("notification.email").tag("outcome", "failed").register(metrics);
    }

    @Override
    public void write(Chunk<? extends SendOutcome> chunk) {
        List<EmailRecord> okEmails = new ArrayList<>();
        List<String> providerIds = new ArrayList<>();
        for (SendOutcome o : chunk.getItems()) {
            if (o.success()) {
                okEmails.add(o.email());
                providerIds.add(o.providerMessageId());
                continue;
            }
            boolean terminal = o.permanent() || retry.exhausted(o.email().attempts() + 1);
            Double delay = terminal ? null : (double) retry.delayAfter(o.email().attempts() + 1).toSeconds();
            queue.markFailed(o.email(), o.errorCode(), o.errorMessage(), delay);
            (terminal ? failed : retried).increment();
            log.warn("E-mail {} {} ({}): {}", o.email().id(), terminal ? "FAILED" : "will be retried",
                    o.errorCode(), o.errorMessage());
        }
        if (!okEmails.isEmpty()) {
            queue.markSent(okEmails, providerIds);
            sent.increment(okEmails.size());
            if (clearAttachments) {
                queue.deleteAttachments(okEmails.stream().map(EmailRecord::id).toList());
            }
        }
    }
}
