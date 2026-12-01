package com.erainfotechbd.notification_service.web.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request / response contracts of the public API. */
public final class EmailDtos {

    private EmailDtos() {
    }

    @Schema(description = "One request carries 1..N messages (bulk). Every message is queued independently.")
    public record SendEmailsRequest(
            @NotEmpty List<@NotNull @Valid EmailMessage> messages) {
    }

    public record EmailMessage(
            @Schema(description = "Optional caller correlation id, echoed back in the responses") @Size(max = 200) String reference,
            @NotEmpty List<@NotBlank @Email @Size(max = 320) String> to,
            List<@NotBlank @Email @Size(max = 320) String> cc,
            List<@NotBlank @Email @Size(max = 320) String> bcc,
            @NotBlank @Size(max = 998) String subject,
            @NotBlank String body,
            @Schema(description = "true = body is HTML, false/absent = plain text") Boolean html,
            @Valid List<@NotNull @Valid Attachment> attachments) {
    }

    public record Attachment(
            @NotBlank @Size(max = 255) String filename,
            @Schema(example = "application/pdf", description = "Defaults to application/octet-stream") @Size(max = 255) String contentType,
            @Schema(description = "File content, Base64 encoded") @NotBlank String contentBase64) {
    }

    public record AcceptedResponse(UUID requestId, int accepted, boolean duplicate, List<MessageRef> messages) {
    }

    public record MessageRef(int index, long id, String reference) {
    }

    public record RequestStatusResponse(UUID requestId, OffsetDateTime createdAt, long total,
                                        Map<String, Long> countsByStatus, boolean completed) {
    }

    public record MessageStatusResponse(long id, UUID requestId, String reference, List<String> to, String subject,
                                        String status, int attempts, OffsetDateTime nextAttemptAt,
                                        String lastErrorCode, String lastError, String providerMessageId,
                                        OffsetDateTime createdAt, OffsetDateTime sentAt) {
    }

    public record ErrorResponse(String error, String message, List<String> details) {
    }
}
