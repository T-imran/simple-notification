package com.erainfotechbd.notification_service.web.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class TemplateDtos {

    private TemplateDtos() {
    }

    public record TemplateResponse(
            int id, String type, String name, String subject,
            String bodyHtml, List<String> variables, boolean active,
            OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    }

    public record CreateTemplateRequest(
            @NotBlank @Size(max = 50) String type,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 998) String subject,
            @NotBlank String bodyHtml,
            List<@NotBlank String> variables) {
    }

    public record UpdateTemplateRequest(
            @NotBlank @Size(max = 50) String type,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 998) String subject,
            @NotBlank String bodyHtml,
            List<@NotBlank String> variables,
            @NotNull Boolean active) {
    }

    public record SendNotificationRequest(
            @Schema(description = "Template type: OTP or TEMP_PASS") @NotBlank String type,
            @NotEmpty List<@NotBlank String> to,
            List<String> cc,
            List<String> bcc,
            @Schema(description = "Variable values e.g. otp_value, expiry_minutes, app_name")
            Map<String, String> variables) {
    }
}
