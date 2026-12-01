package com.erainfotechbd.notification_service.batch;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.springframework.batch.infrastructure.item.ItemReader;

import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

/**
 * Pulls rows from the queue table in pages of {@code pageSize} (= the chunk size, so one pull feeds exactly one
 * chunk). Every page is CLAIMED (PENDING -> PROCESSING) atomically, hence concurrent partitions and instances never
 * see the same row. One instance per partition (step scoped).
 */
public class ClaimingItemReader implements ItemReader<EmailRecord> {

    private final EmailQueueRepository queue;
    private final long minId;
    private final long maxId;
    private final int pageSize;
    private final String worker;
    private final Deque<EmailRecord> buffer = new ArrayDeque<>();
    private long lastId;
    private boolean exhausted;

    public ClaimingItemReader(EmailQueueRepository queue, long minId, long maxId, int pageSize, String worker) {
        this.queue = queue;
        this.minId = minId;
        this.maxId = maxId;
        this.pageSize = pageSize;
        this.worker = worker;
        this.lastId = minId - 1;
    }

    @Override
    public EmailRecord read() {
        if (buffer.isEmpty() && !exhausted) {
            List<EmailRecord> page = queue.claim(minId, maxId, lastId, pageSize, worker);
            if (page.size() < pageSize) {
                exhausted = true;
            }
            buffer.addAll(page);
            if (!page.isEmpty()) {
                lastId = page.get(page.size() - 1).id();
            }
        }
        return buffer.poll();
    }
}
