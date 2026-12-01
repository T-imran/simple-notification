package com.erainfotechbd.notification_service.persistence;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.erainfotechbd.notification_service.domain.AttachmentData;
import com.erainfotechbd.notification_service.domain.EmailRecord;
import com.erainfotechbd.notification_service.domain.NewEmail;

/** All SQL of the queue lives here (plain JDBC: the claim query needs FOR UPDATE SKIP LOCKED + RETURNING). */
@Repository
public class EmailQueueRepository {

    public record PartitionRange(long minId, long maxId) {
    }

    /** Read model for the status endpoints. */
    public record EmailView(long id, UUID requestId, String reference, List<String> to, String subject, String status,
                            int attempts, OffsetDateTime nextAttemptAt, String lastErrorCode, String lastError,
                            String providerMessageId, OffsetDateTime createdAt, OffsetDateTime sentAt) {
    }

    private static final String CLAIM_SQL = """
            UPDATE email_queue
               SET status = 'PROCESSING', locked_by = ?, locked_at = now(), updated_at = now()
             WHERE id IN (SELECT id FROM email_queue
                           WHERE status = 'PENDING' AND next_attempt_at <= now()
                             AND id BETWEEN ? AND ? AND id > ?
                           ORDER BY id
                           LIMIT ?
                           FOR UPDATE SKIP LOCKED)
            RETURNING id, request_id, reference, to_addresses, cc_addresses, bcc_addresses, subject, body, html, attempts
            """;

    private static final RowMapper<EmailRecord> EMAIL_MAPPER = (rs, i) -> new EmailRecord(
            rs.getLong("id"), rs.getObject("request_id", UUID.class), rs.getString("reference"),
            strings(rs, "to_addresses"), strings(rs, "cc_addresses"), strings(rs, "bcc_addresses"),
            rs.getString("subject"), rs.getString("body"), rs.getBoolean("html"), rs.getInt("attempts"));

    private static final RowMapper<EmailView> VIEW_MAPPER = (rs, i) -> new EmailView(
            rs.getLong("id"), rs.getObject("request_id", UUID.class), rs.getString("reference"),
            strings(rs, "to_addresses"), rs.getString("subject"), rs.getString("status"), rs.getInt("attempts"),
            rs.getObject("next_attempt_at", OffsetDateTime.class), rs.getString("last_error_code"),
            rs.getString("last_error"), rs.getString("provider_message_id"),
            rs.getObject("created_at", OffsetDateTime.class), rs.getObject("sent_at", OffsetDateTime.class));

    private final JdbcTemplate jdbc;

    public EmailQueueRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------------------------------------ intake

    public Optional<UUID> findRequestByIdempotencyKey(String key) {
        return jdbc.query("SELECT id FROM email_request WHERE idempotency_key = ?",
                (rs, i) -> rs.getObject("id", UUID.class), key).stream().findFirst();
    }

    public void insertRequest(UUID id, String idempotencyKey, int count) {
        jdbc.update("INSERT INTO email_request (id, idempotency_key, message_count) VALUES (?, ?, ?)",
                id, idempotencyKey, count);
    }

    /** Pre-allocates n ids (ascending) so messages and attachments can be written with plain JDBC batches. */
    public long[] allocateIds(int n) {
        List<Long> ids = jdbc.query("""
                SELECT nextval(pg_get_serial_sequence('email_queue', 'id')) AS id FROM generate_series(1, ?)
                """, (rs, i) -> rs.getLong("id"), n);
        return ids.stream().mapToLong(Long::longValue).sorted().toArray();
    }

    public void insertEmails(UUID requestId, long[] ids, List<NewEmail> emails) {
        jdbc.batchUpdate("""
                INSERT INTO email_queue (id, request_id, reference, to_addresses, cc_addresses, bcc_addresses,
                                         subject, body, html)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                NewEmail e = emails.get(i);
                Connection c = ps.getConnection();
                ps.setLong(1, ids[i]);
                ps.setObject(2, requestId);
                ps.setString(3, e.reference());
                ps.setArray(4, textArray(c, e.to()));
                ps.setArray(5, textArray(c, e.cc()));
                ps.setArray(6, textArray(c, e.bcc()));
                ps.setString(7, e.subject());
                ps.setString(8, e.body());
                ps.setBoolean(9, e.html());
            }

            @Override
            public int getBatchSize() {
                return emails.size();
            }
        });
    }

    public void insertAttachments(long[] ids, List<NewEmail> emails) {
        record Row(long emailId, AttachmentData a) {
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < emails.size(); i++) {
            for (AttachmentData a : emails.get(i).attachments()) {
                rows.add(new Row(ids[i], a));
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        jdbc.batchUpdate("""
                INSERT INTO email_attachment (email_id, filename, content_type, size_bytes, content)
                VALUES (?, ?, ?, ?, ?)
                """, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                Row r = rows.get(i);
                ps.setLong(1, r.emailId());
                ps.setString(2, r.a().filename());
                ps.setString(3, r.a().contentType());
                ps.setLong(4, r.a().content().length);
                ps.setBytes(5, r.a().content());
            }

            @Override
            public int getBatchSize() {
                return rows.size();
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ batch job

    public boolean hasWork() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM email_queue WHERE status = 'PENDING' AND next_attempt_at <= now())",
                Boolean.class));
    }

    /**
     * Splits the next {@code maxRows} claimable rows (id order) into at most {@code grid} contiguous id ranges with
     * (almost) the same row count, so every partition worker gets a similar share.
     */
    public List<PartitionRange> plan(int grid, int maxRows) {
        return jdbc.query("""
                SELECT min(id) AS min_id, max(id) AS max_id
                  FROM (SELECT id, ntile(?) OVER (ORDER BY id) AS bucket
                          FROM (SELECT id FROM email_queue
                                 WHERE status = 'PENDING' AND next_attempt_at <= now()
                                 ORDER BY id LIMIT ?) s) t
                 GROUP BY bucket ORDER BY bucket
                """, (rs, i) -> new PartitionRange(rs.getLong("min_id"), rs.getLong("max_id")), grid, maxRows);
    }

    /**
     * Atomically claims up to {@code limit} rows of the range: PENDING -> PROCESSING, committed immediately in its
     * own transaction, so the rows are owned by this worker even while the (long) send phase runs. SKIP LOCKED
     * makes concurrent partitions and concurrent service instances take disjoint rows.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<EmailRecord> claim(long minId, long maxId, long afterId, int limit, String worker) {
        List<EmailRecord> rows = new ArrayList<>(jdbc.query(CLAIM_SQL, EMAIL_MAPPER, worker, minId, maxId, afterId, limit));
        rows.sort((a, b) -> Long.compare(a.id(), b.id())); // RETURNING order is unspecified
        return rows;
    }

    public List<AttachmentData> attachmentsOf(long emailId) {
        return jdbc.query("SELECT filename, content_type, content FROM email_attachment WHERE email_id = ? ORDER BY id",
                (rs, i) -> new AttachmentData(rs.getString("filename"), rs.getString("content_type"),
                        rs.getBytes("content")), emailId);
    }

    public void markSent(List<EmailRecord> emails, List<String> providerIds) {
        jdbc.batchUpdate("""
                UPDATE email_queue SET status = 'SENT', attempts = attempts + 1, provider_message_id = ?,
                       sent_at = now(), updated_at = now(), locked_by = NULL, locked_at = NULL,
                       last_error_code = NULL, last_error = NULL
                 WHERE id = ?
                """, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                ps.setString(1, providerIds.get(i));
                ps.setLong(2, emails.get(i).id());
            }

            @Override
            public int getBatchSize() {
                return emails.size();
            }
        });
    }

    /** Failure bookkeeping. {@code retryDelaySeconds == null} means terminal FAILED, otherwise back to PENDING. */
    public void markFailed(EmailRecord e, String code, String message, Double retryDelaySeconds) {
        String err = message == null ? null : (message.length() > 2000 ? message.substring(0, 2000) : message);
        if (retryDelaySeconds == null) {
            jdbc.update("""
                    UPDATE email_queue SET status = 'FAILED', attempts = attempts + 1, last_error_code = ?, last_error = ?,
                           updated_at = now(), locked_by = NULL, locked_at = NULL WHERE id = ?
                    """, code, err, e.id());
        } else {
            jdbc.update("""
                    UPDATE email_queue SET status = 'PENDING', attempts = attempts + 1, last_error_code = ?, last_error = ?,
                           next_attempt_at = now() + make_interval(secs => ?), updated_at = now(),
                           locked_by = NULL, locked_at = NULL WHERE id = ?
                    """, code, err, retryDelaySeconds, e.id());
        }
    }

    public void deleteAttachments(List<Long> emailIds) {
        if (emailIds.isEmpty()) {
            return;
        }
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("DELETE FROM email_attachment WHERE email_id = ANY (?)");
            ps.setArray(1, con.createArrayOf("bigint", emailIds.toArray()));
            return ps;
        });
    }

    // ------------------------------------------------------------------------------------------------ maintenance

    /** Rows whose worker vanished (crash/kill) are re-queued; a row that keeps killing workers eventually FAILs. */
    public int requeueStuck(long lockTimeoutSeconds, int maxAttempts) {
        return jdbc.update("""
                UPDATE email_queue
                   SET attempts = attempts + 1,
                       status = CASE WHEN attempts + 1 >= ? THEN 'FAILED' ELSE 'PENDING' END,
                       next_attempt_at = now(), last_error_code = 'LOCK_EXPIRED',
                       last_error = 'Worker did not finish this message in time', locked_by = NULL, locked_at = NULL,
                       updated_at = now()
                 WHERE status = 'PROCESSING' AND locked_at < now() - make_interval(secs => ?)
                """, maxAttempts, (double) lockTimeoutSeconds);
    }

    public int purgeFinished(int retentionDays) {
        int emails = jdbc.update("""
                DELETE FROM email_queue WHERE status IN ('SENT', 'FAILED')
                   AND updated_at < now() - make_interval(days => ?)
                """, retentionDays);
        jdbc.update("""
                DELETE FROM email_request r WHERE r.created_at < now() - make_interval(days => ?)
                   AND NOT EXISTS (SELECT 1 FROM email_queue q WHERE q.request_id = r.id)
                """, retentionDays);
        return emails;
    }

    /** Old Spring Batch metadata (one job instance per run) - children first because of the foreign keys. */
    public void purgeBatchMetadata(int retentionDays) {
        String old = "(SELECT job_execution_id FROM batch_job_execution WHERE end_time < now() - make_interval(days => ?))";
        jdbc.update("DELETE FROM batch_step_execution_context WHERE step_execution_id IN "
                + "(SELECT step_execution_id FROM batch_step_execution WHERE job_execution_id IN " + old + ")", retentionDays);
        jdbc.update("DELETE FROM batch_step_execution WHERE job_execution_id IN " + old, retentionDays);
        jdbc.update("DELETE FROM batch_job_execution_context WHERE job_execution_id IN " + old, retentionDays);
        jdbc.update("DELETE FROM batch_job_execution_params WHERE job_execution_id IN " + old, retentionDays);
        jdbc.update("DELETE FROM batch_job_execution WHERE job_execution_id IN " + old, retentionDays);
        jdbc.update("DELETE FROM batch_job_instance i WHERE NOT EXISTS "
                + "(SELECT 1 FROM batch_job_execution e WHERE e.job_instance_id = i.job_instance_id)");
    }

    // ------------------------------------------------------------------------------------------------ status queries

    public List<Long> idsOfRequest(UUID requestId) {
        return jdbc.query("SELECT id FROM email_queue WHERE request_id = ? ORDER BY id",
                (rs, i) -> rs.getLong("id"), requestId);
    }

    public List<String> referencesOfRequest(UUID requestId) {
        return jdbc.query("SELECT reference FROM email_queue WHERE request_id = ? ORDER BY id",
                (rs, i) -> rs.getString("reference"), requestId);
    }

    public Optional<OffsetDateTime> requestCreatedAt(UUID requestId) {
        return jdbc.query("SELECT created_at FROM email_request WHERE id = ?",
                (rs, i) -> rs.getObject("created_at", OffsetDateTime.class), requestId).stream().findFirst();
    }

    public Map<String, Long> countsByStatus(UUID requestId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbc.query("SELECT status, count(*) AS n FROM email_queue WHERE request_id = ? GROUP BY status",
                (ResultSet rs) -> {
                    counts.put(rs.getString("status"), rs.getLong("n"));
                }, requestId);
        return counts;
    }

    public List<EmailView> pageOfRequest(UUID requestId, int limit, long offset) {
        return jdbc.query("SELECT * FROM email_queue WHERE request_id = ? ORDER BY id LIMIT ? OFFSET ?",
                VIEW_MAPPER, requestId, limit, offset);
    }

    public Optional<EmailView> findView(long id) {
        return jdbc.query("SELECT * FROM email_queue WHERE id = ?", VIEW_MAPPER, id).stream().findFirst();
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static Array textArray(Connection c, List<String> values) throws SQLException {
        return c.createArrayOf("text", (values == null ? List.<String>of() : values).toArray());
    }

    private static List<String> strings(ResultSet rs, String col) throws SQLException {
        Array a = rs.getArray(col);
        if (a == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) a.getArray()).map(String::valueOf).toList();
    }
}
