package com.erainfotechbd.notification_service.batch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

/**
 * Starts the delivery job when (and only when) the queue has claimable rows; an idle service costs one indexed
 * EXISTS per tick and writes nothing. Several instances may run side by side: rows are claimed with
 * SKIP LOCKED, so no leader election is needed.
 */
@Component
public class EmailJobLauncher {

    private static final Logger log = LoggerFactory.getLogger(EmailJobLauncher.class);

    private final EmailQueueRepository queue;
    private final JobOperator jobOperator;
    private final Job emailDispatchJob;
    private final boolean enabled;

    public EmailJobLauncher(EmailQueueRepository queue, JobOperator jobOperator, Job emailDispatchJob,
                            AppProperties props) {
        this.queue = queue;
        this.jobOperator = jobOperator;
        this.emailDispatchJob = emailDispatchJob;
        this.enabled = props.batch().enabled();
    }

    @Scheduled(fixedDelayString = "${app.batch.interval-ms:2000}", initialDelayString = "${app.batch.initial-delay-ms:5000}")
    public void tick() {
        if (!enabled) {
            return;
        }
        try {
            if (!queue.hasWork()) {
                return;
            }
            JobParameters params = new JobParametersBuilder().addLong("runAt", System.currentTimeMillis()).toJobParameters();
            var exec = jobOperator.start(emailDispatchJob, params);
            log.info("Email dispatch job finished: id={} status={}", exec.getId(), exec.getStatus());
        } catch (Exception e) {
            log.error("Email dispatch tick failed", e);
        }
    }
}
