package com.erainfotechbd.notification_service.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.erainfotechbd.notification_service.domain.EmailTemplate;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.AcceptedResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.EmailMessage;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.SendEmailsRequest;
import com.erainfotechbd.notification_service.web.dto.TemplateDtos.SendNotificationRequest;

@Service
public class NotificationService {

    private final EmailIntakeService intake;
    private final TemplateService templates;

    public NotificationService(EmailIntakeService intake, TemplateService templates) {
        this.intake = intake;
        this.templates = templates;
    }

    public AcceptedResponse send(SendNotificationRequest req) {
        EmailTemplate template = templates.requireActiveByType(req.type());

        String subject = resolve(template.subject(), req.variables());
        String body = resolve(template.bodyHtml(), req.variables());

        EmailMessage message = new EmailMessage(
                null,
                req.to(),
                req.cc(),
                req.bcc(),
                subject,
                body,
                true,
                List.of());

        SendEmailsRequest sendReq = new SendEmailsRequest(List.of(message));
        return intake.accept(null, sendReq);
    }

    private String resolve(String template, Map<String, String> vars) {
        if (vars == null || vars.isEmpty()) return template;
        String result = template;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            result = result.replace("{{" + entry.getKey() + "}}",
                    entry.getValue() == null ? "" : entry.getValue());
        }
        return result;
    }
}
