package com.erainfotechbd.notification_service.domain;

import java.time.OffsetDateTime;
import java.util.List;

public record EmailTemplate(
        int id, String type, String name, String subject,
        String bodyHtml, List<String> variables, boolean active,
        OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
