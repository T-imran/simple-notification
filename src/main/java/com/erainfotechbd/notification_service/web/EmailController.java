package com.erainfotechbd.notification_service.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.erainfotechbd.notification_service.service.EmailIntakeService;
import com.erainfotechbd.notification_service.service.EmailStatusService;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.AcceptedResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.MessageStatusResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.RequestStatusResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.SendEmailsRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Open (unauthenticated) e-mail API. Sending is asynchronous: POST returns 202 and the batch job delivers. */
@RestController
@RequestMapping("/api/v1/emails")
@Tag(name = "Emails")
public class EmailController {

    private final EmailIntakeService intake;
    private final EmailStatusService status;

    public EmailController(EmailIntakeService intake, EmailStatusService status) {
        this.intake = intake;
        this.status = status;
    }

    @PostMapping
    @Operation(summary = "Queue one or many e-mails (bulk) for asynchronous delivery",
            description = "Returns 202 as soon as the messages are stored. Send an optional Idempotency-Key header to "
                    + "make retries of this call safe (the same key returns the original request).")
    public ResponseEntity<AcceptedResponse> send(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SendEmailsRequest request) {
        AcceptedResponse accepted = intake.accept(idempotencyKey, request);
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/emails/requests/" + accepted.requestId()))
                .body(accepted);
    }

    @GetMapping("/requests/{requestId}")
    @Operation(summary = "Progress of a request: counts per status (PENDING, PROCESSING, SENT, FAILED)")
    public RequestStatusResponse request(@PathVariable UUID requestId) {
        return status.request(requestId);
    }

    @GetMapping("/requests/{requestId}/messages")
    @Operation(summary = "Per-message status of a request (paged)")
    public List<MessageStatusResponse> messages(@PathVariable UUID requestId,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "100") int size) {
        return status.messages(requestId, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Status of a single message")
    public MessageStatusResponse message(@PathVariable long id) {
        return status.message(id);
    }
}
