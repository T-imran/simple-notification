package com.erainfotechbd.notification_service.mail;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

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

import io.mailtrap.client.MailtrapClient;
import io.mailtrap.config.MailtrapConfig;
import io.mailtrap.factory.MailtrapClientFactory;
import io.mailtrap.model.request.emails.Address;
import io.mailtrap.model.request.emails.EmailAttachment;
import io.mailtrap.model.request.emails.MailtrapMail;
import io.mailtrap.model.response.emails.SendResponse;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.util.ByteArrayDataSource;

/**
 * Delivers one queued message.
 * <p>When MAILTRAP_API_TOKEN is set, sends via the Mailtrap HTTP API (transactional). Otherwise
 * falls back to the configured SMTP relay (Mailpit for local dev). Never throws — always returns a
 * {@link SendOutcome} so one bad message never fails the whole batch chunk.
 */
@Component
public class MailDispatcher {

    private final JavaMailSender smtpSender;
    private final AppProperties.Mail mailProps;
    private final MailtrapClient mailtrapClient; // null = use SMTP fallback

    public MailDispatcher(JavaMailSender smtpSender, AppProperties props) {
        this.smtpSender = smtpSender;
        this.mailProps = props.mail();
        String token = props.mail().mailtrapToken();
        this.mailtrapClient = (token != null && !token.isBlank())
                ? MailtrapClientFactory.createMailtrapClient(new MailtrapConfig.Builder().token(token).build())
                : null;
    }

    public SendOutcome send(EmailRecord email, List<AttachmentData> attachments) {
        return mailtrapClient != null
                ? sendViaMailtrap(email, attachments)
                : sendViaSmtp(email, attachments);
    }

    // ── Mailtrap HTTP API ──────────────────────────────────────────────────────

    private SendOutcome sendViaMailtrap(EmailRecord email, List<AttachmentData> attachments) {
        try {
            MailtrapMail mail = buildMailtrapMail(email, attachments);
            SendResponse response = mailtrapClient.send(mail);
            String messageId = (response != null && response.getMessageIds() != null && !response.getMessageIds().isEmpty())
                    ? response.getMessageIds().get(0)
                    : String.valueOf(email.id());
            return SendOutcome.sent(email, messageId);
        } catch (IllegalArgumentException e) {
            return SendOutcome.failed(email, true, "BAD_MESSAGE", e.getMessage());
        } catch (Exception e) {
            String msg = e.getMessage();
            // 401/403 → auth/perm failure (retrying won't help); 422 → bad payload
            boolean permanent = msg != null && (msg.contains("401") || msg.contains("403") || msg.contains("422"));
            return SendOutcome.failed(email, permanent, "MAILTRAP_ERROR", msg);
        }
    }

    private MailtrapMail buildMailtrapMail(EmailRecord e, List<AttachmentData> attachments) {
        String fromName = mailProps.fromName();
        Address from = (fromName == null || fromName.isBlank())
                ? new Address(mailProps.from())
                : new Address(mailProps.from(), fromName);

        var builder = MailtrapMail.builder()
                .from(from)
                .to(e.to().stream().map(Address::new).toList())
                .subject(e.subject())
                .headers(Map.of("X-Notification-Id", String.valueOf(e.id())));

        if (!e.cc().isEmpty()) {
            builder.cc(e.cc().stream().map(Address::new).toList());
        }
        if (!e.bcc().isEmpty()) {
            builder.bcc(e.bcc().stream().map(Address::new).toList());
        }

        if (e.html()) {
            builder.html(e.body());
        } else {
            builder.text(e.body());
        }

        if (!attachments.isEmpty()) {
            builder.attachments(attachments.stream()
                    .map(a -> EmailAttachment.builder()
                            .filename(a.filename())
                            .type(a.contentType())
                            .content(Base64.getEncoder().encodeToString(a.content()))
                            .build())
                    .toList());
        }

        return builder.build();
    }

    // ── SMTP fallback (Mailpit / office relay) ─────────────────────────────────

    private SendOutcome sendViaSmtp(EmailRecord email, List<AttachmentData> attachments) {
        MimeMessage mime;
        try {
            mime = buildMimeMessage(email, attachments);
        } catch (MessagingException | UnsupportedEncodingException | MailParseException | IllegalArgumentException e) {
            return SendOutcome.failed(email, true, "BAD_MESSAGE", e.getMessage());
        }
        try {
            smtpSender.send(mime);
            return SendOutcome.sent(email, mime.getMessageID());
        } catch (MailException e) {
            return classifySmtpError(email, e);
        } catch (MessagingException | RuntimeException e) {
            return SendOutcome.failed(email, false, "SMTP_ERROR", rootMessage(e));
        }
    }

    private MimeMessage buildMimeMessage(EmailRecord e, List<AttachmentData> attachments)
            throws MessagingException, UnsupportedEncodingException {
        MimeMessage mime = smtpSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(mime, !attachments.isEmpty(), StandardCharsets.UTF_8.name());
        String name = mailProps.fromName();
        h.setFrom(name == null || name.isBlank()
                ? new InternetAddress(mailProps.from())
                : new InternetAddress(mailProps.from(), name, "UTF-8"));
        h.setTo(smtpAddresses(e.to()));
        if (!e.cc().isEmpty()) h.setCc(smtpAddresses(e.cc()));
        if (!e.bcc().isEmpty()) h.setBcc(smtpAddresses(e.bcc()));
        h.setSubject(e.subject());
        h.setText(e.body(), e.html());
        for (AttachmentData a : attachments) {
            h.addAttachment(a.filename(), new ByteArrayDataSource(a.content(), a.contentType()));
        }
        mime.setHeader("X-Notification-Id", String.valueOf(e.id()));
        mime.setHeader("Auto-Submitted", "auto-generated");
        return mime;
    }

    private static InternetAddress[] smtpAddresses(List<String> list) throws MessagingException {
        InternetAddress[] out = new InternetAddress[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = new InternetAddress(list.get(i));
            out[i].validate();
        }
        return out;
    }

    static SendOutcome classifySmtpError(EmailRecord email, MailException e) {
        if (e instanceof MailAuthenticationException) {
            return SendOutcome.failed(email, false, "SMTP_AUTH", "SMTP authentication failed");
        }
        if (e instanceof MailSendException) {
            for (Throwable t = e.getCause(); t != null; t = t.getCause()) {
                if (t instanceof SendFailedException sfe && isPermanentSmtpFailure(sfe)) {
                    return SendOutcome.failed(email, true, "SMTP_REJECTED", rootMessage(sfe));
                }
            }
            return SendOutcome.failed(email, false, "SMTP_SEND",
                    rootMessage(e.getCause() != null ? e.getCause() : e));
        }
        return SendOutcome.failed(email, false, "SMTP_ERROR", e.getMessage());
    }

    private static boolean isPermanentSmtpFailure(SendFailedException sfe) {
        jakarta.mail.Address[] invalid = sfe.getInvalidAddresses();
        if (invalid != null && invalid.length > 0) return true;
        return String.valueOf(sfe.getMessage()).matches("(?s).*\\b5[0-9]{2}[ -].*");
    }

    private static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null) r = r.getCause();
        return r.getClass().getSimpleName() + ": " + r.getMessage();
    }
}
