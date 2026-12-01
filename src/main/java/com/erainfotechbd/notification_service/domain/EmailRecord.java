package com.erainfotechbd.notification_service.domain;

import java.util.List;
import java.util.UUID;

/** One queued e-mail as read by the batch job (attachments are loaded lazily, one message at a time). */
public record EmailRecord(long id, UUID requestId, String reference, List<String> to, List<String> cc,
                          List<String> bcc, String subject, String body, boolean html, int attempts) {
}
