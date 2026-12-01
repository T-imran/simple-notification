package com.erainfotechbd.notification_service.domain;

public record AttachmentData(String filename, String contentType, byte[] content) {
}
