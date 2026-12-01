package com.erainfotechbd.notification_service.domain;

import java.util.List;

/** A validated, decoded message ready to be written to the queue. */
public record NewEmail(String reference, List<String> to, List<String> cc, List<String> bcc, String subject,
                       String body, boolean html, List<AttachmentData> attachments) {
}
