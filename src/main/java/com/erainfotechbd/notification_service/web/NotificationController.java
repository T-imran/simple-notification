package com.erainfotechbd.notification_service.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.erainfotechbd.notification_service.service.NotificationService;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.AcceptedResponse;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.SendNotificationRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @PostMapping("/send")
    @Operation(summary = "Send a notification using a template (OTP, TEMP_PASS, etc.)",
            description = "Looks up the template by type, substitutes {{variables}}, queues the email asynchronously.")
    public ResponseEntity<AcceptedResponse> send(@Valid @RequestBody SendNotificationRequest req) {
        return ResponseEntity.accepted().body(service.send(req));
    }
}
