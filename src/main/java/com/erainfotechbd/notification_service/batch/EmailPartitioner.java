package com.erainfotechbd.notification_service.batch;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.batch.core.partition.Partitioner;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.stereotype.Component;

import com.erainfotechbd.notification_service.config.AppProperties;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository;
import com.erainfotechbd.notification_service.persistence.EmailQueueRepository.PartitionRange;

/** Splits the claimable rows of this run into one id range (minId/maxId) per grid worker. */
@Component
public class EmailPartitioner implements Partitioner {

    private final EmailQueueRepository queue;
    private final int maxRowsPerRun;

    public EmailPartitioner(EmailQueueRepository queue, AppProperties props) {
        this.queue = queue;
        this.maxRowsPerRun = props.batch().maxRowsPerRun();
    }

    @Override
    public Map<String, ExecutionContext> partition(int gridSize) {
        List<PartitionRange> ranges = queue.plan(gridSize, maxRowsPerRun);
        Map<String, ExecutionContext> partitions = new LinkedHashMap<>();
        if (ranges.isEmpty()) {
            ExecutionContext ctx = new ExecutionContext();
            ctx.putLong("minId", 0L);
            ctx.putLong("maxId", -1L); // matches nothing
            partitions.put("partition0", ctx);
            return partitions;
        }
        int i = 0;
        for (PartitionRange r : ranges) {
            ExecutionContext ctx = new ExecutionContext();
            ctx.putLong("minId", r.minId());
            ctx.putLong("maxId", r.maxId());
            partitions.put("partition" + i++, ctx);
        }
        return partitions;
    }
}
