package com.erainfotechbd.notification_service.mail;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.domain.AttachmentData;
import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.domain.SendOutcome;

import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.util.ByteArrayDataSource;

/**
 * Sends one queued message through the configured SMTP server (Mailpit by default). Never throws: the result is a
 * {@link SendOutcome} so one bad message can never fail the chunk it is part of.
 * <p>Failure classification: bad address / rejected recipient (5xx) = permanent, everything else (connection,
 * auth, 4xx, timeouts) = transient and will be retried with back-off.
 */
@Component
public class MailDispatcher {

    private final JavaMailSender sender;
    private final AppProperties.Mail mail;

    public MailDispatcher(JavaMailSender sender, AppProperties props) {
        this.sender = sender;
        this.mail = props.mail();
    }

    public SendOutcome send(EmailRecord email, List<AttachmentData> attachments) {
        MimeMessage mime;
        try {
            mime = build(email, attachments);
        } catch (MessagingException | UnsupportedEncodingException | MailParseException | IllegalArgumentException e) {
            // The message cannot even be built (bad address/content) -> retrying cannot help.
            return SendOutcome.failed(email, true, "BAD_MESSAGE", e.getMessage());
        }
        try {
            sender.send(mime);
            return SendOutcome.sent(email, mime.getMessageID());
        } catch (MailException e) {
            return classify(email, e);
        } catch (MessagingException | RuntimeException e) {
            return SendOutcome.failed(email, false, "SMTP_ERROR", rootMessage(e));
        }
    }

    private MimeMessage build(EmailRecord e, List<AttachmentData> attachments)
            throws MessagingException, UnsupportedEncodingException {
        MimeMessage mime = sender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(mime, !attachments.isEmpty(), StandardCharsets.UTF_8.name());
        String name = mail.fromName();
        h.setFrom(name == null || name.isBlank() ? new InternetAddress(mail.from())
                : new InternetAddress(mail.from(), name, "UTF-8"));
        h.setTo(addresses(e.to()));
        if (!e.cc().isEmpty()) {
            h.setCc(addresses(e.cc()));
        }
        if (!e.bcc().isEmpty()) {
            h.setBcc(addresses(e.bcc()));
        }
        h.setSubject(e.subject());
        h.setText(e.body(), e.html());
        for (AttachmentData a : attachments) {
            h.addAttachment(a.filename(), new ByteArrayDataSource(a.content(), a.contentType()));
        }
        mime.setHeader("X-Notification-Id", String.valueOf(e.id()));
        mime.setHeader("Auto-Submitted", "auto-generated");
        return mime;
    }

    private static InternetAddress[] addresses(List<String> list) throws MessagingException {
        InternetAddress[] out = new InternetAddress[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = new InternetAddress(list.get(i));
            out[i].validate(); // strict RFC 822 check: a malformed recipient can never succeed
        }
        return out;
    }

    static SendOutcome classify(EmailRecord email, MailException e) {
        if (e instanceof MailAuthenticationException) {
            return SendOutcome.failed(email, false, "SMTP_AUTH", "SMTP authentication failed");
        }
        if (e instanceof MailSendException) {
            for (Throwable t = e.getCause(); t != null; t = t.getCause()) {
                if (t instanceof SendFailedException sfe && isPermanent(sfe)) {
                    return SendOutcome.failed(email, true, "SMTP_REJECTED", rootMessage(sfe));
                }
            }
            return SendOutcome.failed(email, false, "SMTP_SEND", rootMessage(e.getCause() != null ? e.getCause() : e));
        }
        return SendOutcome.failed(email, false, "SMTP_ERROR", e.getMessage());
    }

    private static boolean isPermanent(SendFailedException sfe) {
        Address[] invalid = sfe.getInvalidAddresses();
        if (invalid != null && invalid.length > 0) {
            return true;
        }
        return String.valueOf(sfe.getMessage()).matches("(?s).*\\b5[0-9]{2}[ -].*");
    }

    private static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null) {
            r = r.getCause();
        }
        return r.getClass().getSimpleName() + ": " + r.getMessage();
    }
}
