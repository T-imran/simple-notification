package com.erainfotechbd.notification_service.service;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.domain.AppException;
import com.erainfotechbd.notification_service.domain.AttachmentData;
import com.erainfotechbd.notification_service.domain.NewEmail;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.AcceptedResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.Attachment;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.EmailMessage;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.MessageRef;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.SendEmailsRequest;

/**
 * The only thing the API does synchronously: validate, decode attachments and persist everything in ONE
 * transaction. Delivery happens later in the Spring Batch job - the caller just gets a request id back.
 */
@Service
public class EmailIntakeService {

    private final EmailQueueRepository queue;
    private final AppProperties.Limits limits;
    private final TransactionTemplate tx;

    public EmailIntakeService(EmailQueueRepository queue, AppProperties props, TransactionTemplate tx) {
        this.queue = queue;
        this.limits = props.limits();
        this.tx = tx;
    }

    public AcceptedResponse accept(String idempotencyKey, SendEmailsRequest request) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (key != null && key.length() > 200) {
            throw AppException.badRequest("Idempotency-Key is longer than 200 characters");
        }
        if (key != null) {
            Optional<UUID> existing = queue.findRequestByIdempotencyKey(key);
            if (existing.isPresent()) {
                return duplicate(existing.get());
            }
        }
        List<NewEmail> emails = validateAndDecode(request);
        try {
            return tx.execute(status -> persist(key, emails));
        } catch (DuplicateKeyException race) {
            // two concurrent calls with the same Idempotency-Key: the loser returns the winner's request
            if (key != null) {
                Optional<UUID> existing = queue.findRequestByIdempotencyKey(key);
                if (existing.isPresent()) {
                    return duplicate(existing.get());
                }
            }
            throw race;
        }
    }

    private AcceptedResponse persist(String key, List<NewEmail> emails) {
        UUID requestId = UUID.randomUUID();
        queue.insertRequest(requestId, key, emails.size());
        long[] ids = queue.allocateIds(emails.size());
        queue.insertEmails(requestId, ids, emails);
        queue.insertAttachments(ids, emails);
        List<MessageRef> refs = new ArrayList<>(emails.size());
        for (int i = 0; i < ids.length; i++) {
            refs.add(new MessageRef(i, ids[i], emails.get(i).reference()));
        }
        return new AcceptedResponse(requestId, emails.size(), false, refs);
    }

    private AcceptedResponse duplicate(UUID requestId) {
        List<Long> ids = queue.idsOfRequest(requestId);
        List<String> refs = queue.referencesOfRequest(requestId);
        List<MessageRef> out = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            out.add(new MessageRef(i, ids.get(i), refs.get(i)));
        }
        return new AcceptedResponse(requestId, out.size(), true, out);
    }

    private List<NewEmail> validateAndDecode(SendEmailsRequest request) {
        if (request.messages().size() > limits.maxMessagesPerRequest()) {
            throw AppException.badRequest("A request may contain at most " + limits.maxMessagesPerRequest() + " messages");
        }
        List<NewEmail> out = new ArrayList<>(request.messages().size());
        int idx = 0;
        for (EmailMessage m : request.messages()) {
            out.add(decode(idx++, m));
        }
        return out;
    }

    private NewEmail decode(int idx, EmailMessage m) {
        String at = "messages[" + idx + "]";
        List<String> to = nonNull(m.to());
        List<String> cc = nonNull(m.cc());
        List<String> bcc = nonNull(m.bcc());
        if (to.size() + cc.size() + bcc.size() > limits.maxRecipientsPerMessage()) {
            throw AppException.badRequest(at + ": at most " + limits.maxRecipientsPerMessage() + " recipients (to+cc+bcc)");
        }
        List<Attachment> in = m.attachments() == null ? List.of() : m.attachments();
        if (in.size() > limits.maxAttachmentsPerMessage()) {
            throw AppException.badRequest(at + ": at most " + limits.maxAttachmentsPerMessage() + " attachments");
        }
        List<AttachmentData> attachments = new ArrayList<>(in.size());
        long total = 0;
        for (int i = 0; i < in.size(); i++) {
            Attachment a = in.get(i);
            byte[] bytes;
            try {
                bytes = Base64.getMimeDecoder().decode(a.contentBase64());
            } catch (IllegalArgumentException e) {
                throw AppException.badRequest(at + ".attachments[" + i + "]: contentBase64 is not valid Base64");
            }
            if (bytes.length > limits.maxAttachmentBytes()) {
                throw AppException.badRequest(at + ".attachments[" + i + "]: larger than "
                        + limits.maxAttachmentBytes() + " bytes");
            }
            total += bytes.length;
            if (total > limits.maxTotalAttachmentBytes()) {
                throw AppException.badRequest(at + ": attachments exceed " + limits.maxTotalAttachmentBytes() + " bytes in total");
            }
            String type = (a.contentType() == null || a.contentType().isBlank()) ? "application/octet-stream" : a.contentType();
            attachments.add(new AttachmentData(a.filename(), type, bytes));
        }
        return new NewEmail(m.reference(), List.copyOf(to), List.copyOf(cc), List.copyOf(bcc), m.subject(), m.body(),
                Boolean.TRUE.equals(m.html()), attachments);
    }

    private static List<String> nonNull(List<String> l) {
        return l == null ? List.of() : l;
    }
}
