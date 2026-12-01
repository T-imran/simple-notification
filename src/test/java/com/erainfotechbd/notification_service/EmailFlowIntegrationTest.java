package com.erainfotechbd.notification_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Full stack against a REAL PostgreSQL (embedded) and a REAL SMTP server (GreenMail): HTTP intake -> queue table ->
 * Spring Batch grid/chunk job -> SMTP, including attachments, bulk, idempotency and transient-failure retry.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EmailFlowIntegrationTest {

    static final EmbeddedPostgres PG = startPg();
    static final int SMTP_PORT = freePort();
    static final GreenMail SMTP = new GreenMail(new ServerSetup(SMTP_PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

    static EmbeddedPostgres startPg() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SMTP.start();
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("spring.mail.host", () -> "127.0.0.1");
        r.add("spring.mail.port", () -> String.valueOf(SMTP_PORT));
        r.add("app.mail.from", () -> "noreply@test.local");
        r.add("app.batch.interval-ms", () -> "200");
        r.add("app.batch.initial-delay-ms", () -> "200");
        r.add("app.batch.grid-size", () -> "3");
        r.add("app.batch.chunk-size", () -> "10");
        r.add("app.dispatch.retry-base-delay", () -> "PT1S");
    }

    @AfterAll
    void stop() {
        SMTP.stop(); // the embedded Postgres process is stopped with the JVM (the scheduler is still running here)
    }

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;

    private JsonNode send(Object body, String idempotencyKey, int expectedStatus) throws Exception {
        var req = post("/api/v1/emails").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (idempotencyKey != null) {
            req.header("Idempotency-Key", idempotencyKey);
        }
        MvcResult res = mvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return json.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode getJson(String url) throws Exception {
        MvcResult res = mvc.perform(get(url)).andExpect(status().isOk()).andReturn();
        return json.readTree(res.getResponse().getContentAsString());
    }

    private static Map<String, Object> message(String to, String subject) {
        return Map.of("to", List.of(to), "subject", subject, "body", "Hello " + to);
    }

    private void awaitCompleted(String requestId) {
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(200)).untilAsserted(() ->
                assertThat(getJson("/api/v1/emails/requests/" + requestId).get("completed").asBoolean()).isTrue());
    }

    @Test
    @Order(1)
    void singleMailWithAttachmentIsAcceptedAsyncAndDelivered() throws Exception {
        byte[] pdf = "%PDF-1.4 fake pdf content".getBytes();
        Map<String, Object> msg = Map.of(
                "reference", "order-42",
                "to", List.of("alice@example.com"),
                "cc", List.of("carol@example.com"),
                "subject", "Your invoice",
                "body", "<b>Invoice attached</b>",
                "html", true,
                "attachments", List.of(Map.of("filename", "invoice.pdf", "contentType", "application/pdf",
                        "contentBase64", Base64.getEncoder().encodeToString(pdf))));

        JsonNode accepted = send(Map.of("messages", List.of(msg)), null, 202);
        assertThat(accepted.get("accepted").asInt()).isEqualTo(1);
        assertThat(accepted.get("messages").get(0).get("reference").asString()).isEqualTo("order-42");
        String requestId = accepted.get("requestId").asString();

        awaitCompleted(requestId);
        JsonNode st = getJson("/api/v1/emails/requests/" + requestId);
        assertThat(st.get("countsByStatus").get("SENT").asInt()).isEqualTo(1);

        await().atMost(Duration.ofSeconds(10)).until(() -> SMTP.getReceivedMessages().length >= 2); // to + cc copies
        MimeMessage received = null;
        for (MimeMessage m : SMTP.getReceivedMessages()) {
            if ("Your invoice".equals(m.getSubject())) {
                received = m;
            }
        }
        assertThat(received).isNotNull();
        assertThat(received.getFrom()[0].toString()).contains("noreply@test.local");
        assertThat(received.getContent()).isInstanceOf(Multipart.class);
        assertThat(((Multipart) received.getContent()).getCount()).isEqualTo(2); // body + attachment

        // delivered attachments are cleaned from the DB
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_attachment", Long.class)).isZero();
    }

    @Test
    @Order(2)
    void bulkRequestIsSplitAcrossTheGridAndFullyDelivered() throws Exception {
        int before = SMTP.getReceivedMessages().length;
        List<Map<String, Object>> messages = new ArrayList<>();
        for (int i = 0; i < 95; i++) {
            messages.add(message("bulk" + i + "@example.com", "Bulk " + i));
        }
        JsonNode accepted = send(Map.of("messages", messages), null, 202);
        assertThat(accepted.get("accepted").asInt()).isEqualTo(95);
        String requestId = accepted.get("requestId").asString();

        awaitCompleted(requestId);
        JsonNode st = getJson("/api/v1/emails/requests/" + requestId);
        assertThat(st.get("total").asInt()).isEqualTo(95);
        assertThat(st.get("countsByStatus").get("SENT").asInt()).isEqualTo(95);
        assertThat(SMTP.getReceivedMessages().length - before).isEqualTo(95);

        // no row was sent twice: the claim is exclusive
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_queue WHERE request_id = ?::uuid AND attempts <> 1",
                Long.class, requestId)).isZero();
        // paged detail endpoint
        JsonNode page = getJson("/api/v1/emails/requests/" + requestId + "/messages?page=0&size=10");
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.get(0).get("status").asString()).isEqualTo("SENT");
    }

    @Test
    @Order(3)
    void validationErrorsAreRejectedSynchronously() throws Exception {
        send(Map.of("messages", List.of()), null, 400);
        send(Map.of("messages", List.of(Map.of("to", List.of("not-an-email"), "subject", "s", "body", "b"))), null, 400);
        send(Map.of("messages", List.of(Map.of("to", List.of(), "subject", "s", "body", "b"))), null, 400);
        send(Map.of("messages", List.of(Map.of("to", List.of("a@b.com"), "subject", "s", "body", "b",
                "attachments", List.of(Map.of("filename", "x.bin", "contentBase64", "***not base64***"))))), null, 400);
        mvc.perform(post("/api/v1/emails").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/emails/requests/00000000-0000-0000-0000-000000000000")).andExpect(status().isNotFound());
    }

    @Test
    @Order(4)
    void idempotencyKeyMakesRetriesSafe() throws Exception {
        Map<String, Object> body = Map.of("messages", List.of(message("idem@example.com", "Idem")));
        JsonNode first = send(body, "key-123", 202);
        JsonNode second = send(body, "key-123", 202);
        assertThat(second.get("duplicate").asBoolean()).isTrue();
        assertThat(second.get("requestId").asString()).isEqualTo(first.get("requestId").asString());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_queue WHERE to_addresses = ARRAY['idem@example.com']",
                Long.class)).isEqualTo(1);
    }

    @Test
    @Order(5)
    void transientSmtpFailureIsRetriedWithBackoffUntilDelivered() throws Exception {
        awaitCompleted(send(Map.of("messages", List.of(message("warmup@example.com", "warmup"))), null, 202)
                .get("requestId").asString());

        SMTP.stop(); // SMTP server is down: connect error = transient
        JsonNode accepted = send(Map.of("messages", List.of(message("retry@example.com", "Retry me"))), null, 202);
        long id = accepted.get("messages").get(0).get("id").asLong();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            JsonNode m = getJson("/api/v1/emails/" + id);
            assertThat(m.get("attempts").asInt()).isGreaterThanOrEqualTo(1);
            assertThat(m.get("status").asString()).isEqualTo("PENDING");
            assertThat(m.get("lastErrorCode").asString()).startsWith("SMTP_");
        });

        SMTP.start(); // back online: the retry succeeds
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(getJson("/api/v1/emails/" + id).get("status").asString()).isEqualTo("SENT"));
        assertThat(getJson("/api/v1/emails/" + id).get("attempts").asInt()).isGreaterThanOrEqualTo(2);
    }
}
