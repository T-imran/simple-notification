package com.erainfotechbd.notification_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

/** Housekeeping: re-queue rows abandoned by a crashed worker, purge old data. */
@Component
public class MaintenanceScheduler {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceScheduler.class);

    private final EmailQueueRepository queue;
    private final AppProperties props;

    public MaintenanceScheduler(EmailQueueRepository queue, AppProperties props) {
        this.queue = queue;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${app.maintenance.interval-ms:30000}", initialDelayString = "${app.maintenance.interval-ms:30000}")
    public void requeueStuck() {
        try {
            int n = queue.requeueStuck(props.dispatch().lockTimeout().toSeconds(), props.dispatch().maxAttempts());
            if (n > 0) {
                log.warn("Re-queued {} message(s) whose worker did not finish in time", n);
            }
        } catch (Exception e) {
            log.error("Stuck-message sweep failed", e);
        }
    }

    @Scheduled(cron = "${app.retention.purge-cron:0 15 3 * * *}")
    public void purge() {
        try {
            int days = props.retention().days();
            int n = queue.purgeFinished(days);
            queue.purgeBatchMetadata(days);
            log.info("Retention purge removed {} finished message(s) older than {} days", n, days);
        } catch (Exception e) {
            log.error("Retention purge failed", e);
        }
    }
}
