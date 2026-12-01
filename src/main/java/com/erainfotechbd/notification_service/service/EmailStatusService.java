package com.erainfotechbd.notification_service.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.erainfotechbd.notification_service.domain.AppException;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository.EmailView;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.MessageStatusResponse;
import com.erainfotechbd.notification_service.web.dto.EmailDtos.RequestStatusResponse;

@Service
public class EmailStatusService {

    private final EmailQueueRepository queue;

    public EmailStatusService(EmailQueueRepository queue) {
        this.queue = queue;
    }

    public RequestStatusResponse request(UUID requestId) {
        var createdAt = queue.requestCreatedAt(requestId)
                .orElseThrow(() -> AppException.notFound("Unknown request " + requestId));
        Map<String, Long> counts = queue.countsByStatus(requestId);
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        long open = counts.getOrDefault("PENDING", 0L) + counts.getOrDefault("PROCESSING", 0L);
        return new RequestStatusResponse(requestId, createdAt, total, counts, open == 0);
    }

    public List<MessageStatusResponse> messages(UUID requestId, int page, int size) {
        queue.requestCreatedAt(requestId).orElseThrow(() -> AppException.notFound("Unknown request " + requestId));
        int s = Math.min(Math.max(size, 1), 500);
        return queue.pageOfRequest(requestId, s, (long) Math.max(page, 0) * s).stream().map(EmailStatusService::map).toList();
    }

    public MessageStatusResponse message(long id) {
        return queue.findView(id).map(EmailStatusService::map)
                .orElseThrow(() -> AppException.notFound("Unknown message " + id));
    }

    private static MessageStatusResponse map(EmailView v) {
        return new MessageStatusResponse(v.id(), v.requestId(), v.reference(), v.to(), v.subject(), v.status(),
                v.attempts(), v.nextAttemptAt(), v.lastErrorCode(), v.lastError(), v.providerMessageId(),
                v.createdAt(), v.sentAt());
    }
}
