package com.erainfotechbd.notification_service.batch;

import java.util.UUID;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.domain.SendOutcome;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;

/**
 * The delivery job ("grid + chunk"):
 *
 * <pre>
 *  emailMasterStep --EmailPartitioner--> up to gridSize partitions (id ranges), run in parallel
 *     each partition: ClaimingItemReader (pull chunkSize rows) -> EmailItemProcessor (send) -> EmailItemWriter (save)
 * </pre>
 * Both knobs are plain properties: {@code app.batch.grid-size} (parallel senders) and {@code app.batch.chunk-size}
 * (rows pulled per claim = rows per chunk transaction).
 */
@Configuration
public class EmailJobConfig {

    private final int gridSize;
    private final int chunkSize;

    public EmailJobConfig(AppProperties props) {
        this.gridSize = Math.max(1, props.batch().gridSize());
        this.chunkSize = Math.max(1, props.batch().chunkSize());
    }

    @Bean
    Job emailDispatchJob(JobRepository jobRepository, Step emailMasterStep) {
        return new JobBuilder("emailDispatchJob", jobRepository).start(emailMasterStep).build();
    }

    @Bean
    Step emailMasterStep(JobRepository jobRepository, EmailPartitioner partitioner, Step emailWorkerStep,
                         TaskExecutor emailPartitionExecutor) {
        return new StepBuilder("emailMasterStep", jobRepository)
                .partitioner("emailWorkerStep", partitioner)
                .step(emailWorkerStep)
                .gridSize(gridSize)
                .taskExecutor(emailPartitionExecutor)
                .build();
    }

    @Bean
    Step emailWorkerStep(JobRepository jobRepository, ClaimingItemReader emailReader,
                         ItemProcessor<EmailRecord, SendOutcome> emailProcessor, EmailItemWriter writer) {
        return new StepBuilder("emailWorkerStep", jobRepository)
                .<EmailRecord, SendOutcome>chunk(chunkSize)
                .reader(emailReader)
                .processor(emailProcessor)
                .writer(writer)
                .build();
    }

    /** One reader per partition; minId/maxId come from the partitioner's ExecutionContext. */
    @Bean
    @StepScope
    ClaimingItemReader emailReader(EmailQueueRepository queue,
                                   @Value("#{stepExecutionContext['minId']}") Long minId,
                                   @Value("#{stepExecutionContext['maxId']}") Long maxId) {
        String worker = "w-" + UUID.randomUUID().toString().substring(0, 8);
        return new ClaimingItemReader(queue, minId, maxId, chunkSize, worker);
    }

    @Bean
    ItemProcessor<EmailRecord, SendOutcome> emailProcessor(EmailItemProcessor processor) {
        return processor;
    }

    @Bean
    TaskExecutor emailPartitionExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(gridSize);
        executor.setMaxPoolSize(gridSize);
        executor.setThreadNamePrefix("email-part-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }
}
