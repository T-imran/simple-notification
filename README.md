# global-notificaiton-service

Open, generic, **asynchronous** e-mail API. Callers POST one or many messages (to / cc / bcc / subject / body / attachments);
the service answers `202 Accepted` immediately, stores the messages in a queue table and a **Spring Batch** job delivers them over SMTP.

* No authentication (yet) - anyone who can reach the service can call it. Keep it on an internal network.
* SMTP defaults to **Mailpit** (docker compose). Switch to a real relay with environment variables only.
* Stack: Java 25, Spring Boot 4.2, PostgreSQL, Flyway, Spring Batch, Spring Mail (same stack as `global-notification`).

## Run it

```bash
docker compose up --build
```

| What | URL |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Mailpit (inbox of everything sent) | http://localhost:8025 |
| Health / metrics | http://localhost:8080/actuator/health , `/actuator/prometheus` |

Local without Docker for the service: start `postgres` + `mailpit` from the compose file, then `./mvnw spring-boot:run`.

## API

### `POST /api/v1/emails`  -> `202 Accepted`
```json
{
  "messages": [
    {
      "reference": "order-1001",
      "to": ["alice@example.com"],
      "cc": [], "bcc": [],
      "subject": "Your invoice",
      "body": "<h1>Hi</h1>",
      "html": true,
      "attachments": [
        { "filename": "invoice.pdf", "contentType": "application/pdf", "contentBase64": "JVBERi0x..." }
      ]
    }
  ]
}
```
`messages` has 1..N entries: that is how you send in **bulk** (default max 1000 per request). Optional header
`Idempotency-Key: <string>` makes client retries safe: the same key returns the original request (`"duplicate": true`) instead of queueing again.

Response:
```json
{ "requestId": "6f1c...", "accepted": 1, "duplicate": false,
  "messages": [ { "index": 0, "id": 17, "reference": "order-1001" } ] }
```
Validation problems (bad e-mail, empty `to`, invalid Base64, limits exceeded) are rejected synchronously with `400` and nothing is queued.

### Status
| Call | Returns |
|---|---|
| `GET /api/v1/emails/requests/{requestId}` | counts per status (`PENDING`, `PROCESSING`, `SENT`, `FAILED`) and `completed` |
| `GET /api/v1/emails/requests/{requestId}/messages?page=0&size=100` | per-message status, attempts, last error |
| `GET /api/v1/emails/{id}` | one message |

Samples: [docs/samples.http](docs/samples.http).

## How delivery works

```
POST /api/v1/emails --> email_request / email_queue / email_attachment (one DB transaction) --> 202
                                          |
        EmailJobLauncher (every app.batch.interval-ms, only if PENDING rows exist)
                                          v
   emailMasterStep --EmailPartitioner--> N partitions (contiguous id ranges, balanced by row count)
        each partition (own thread):  ClaimingItemReader --> EmailItemProcessor --> EmailItemWriter
                                      pull chunk-size rows   build MIME + SMTP send   save SENT / retry / FAILED
```

* **The table is the queue.** A row is claimed with `UPDATE ... WHERE id IN (SELECT ... FOR UPDATE SKIP LOCKED) RETURNING`, committed at once as `PROCESSING`.
  Partitions and multiple service instances therefore never process the same row, and no leader election is needed - scale out by adding instances.
* **Grid + chunk** are the two tuning knobs:
  * `BATCH_GRID_SIZE` (`app.batch.grid-size`) - parallel partitions = parallel SMTP senders per instance.
  * `BATCH_CHUNK_SIZE` (`app.batch.chunk-size`) - how many rows are pulled from the table per claim and committed per chunk.
  * `BATCH_MAX_ROWS_PER_RUN` bounds one job run; `BATCH_INTERVAL_MS` is the pause between runs.
* **Retries:** transient SMTP errors (connection, timeout, auth, 4xx) go back to `PENDING` with exponential back-off
  (`DISPATCH_RETRY_BASE_DELAY` x 2^n, capped by `DISPATCH_RETRY_MAX_DELAY`) up to `DISPATCH_MAX_ATTEMPTS`, then `FAILED`.
  Invalid/rejected recipients (5xx) fail immediately. The `last_error_code` / `last_error` columns say why.
* **Crash safety:** rows left in `PROCESSING` longer than `DISPATCH_LOCK_TIMEOUT` are re-queued by the maintenance job (delivery is at-least-once).
* **Housekeeping:** attachments are deleted once a mail is sent; `SENT`/`FAILED` rows and old Spring Batch metadata are purged after `RETENTION_DAYS`.

## Configuration

All settings live in [application.yaml](src/main/resources/application.yaml) and can be overridden by environment variables
(see [.env.example](.env.example)). Most important:

| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | local postgres | database |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` (Mailpit) | SMTP server |
| `MAIL_USERNAME` / `MAIL_PASSWORD` / `MAIL_SMTP_AUTH` / `MAIL_STARTTLS` | empty / `false` | real SMTP credentials later |
| `MAIL_FROM` / `MAIL_FROM_NAME` | `no-reply@example.com` | sender |
| `BATCH_GRID_SIZE` / `BATCH_CHUNK_SIZE` | `4` / `50` | see above |
| `LIMIT_MAX_MESSAGES`, `LIMIT_MAX_RECIPIENTS`, `LIMIT_MAX_ATTACHMENTS`, `LIMIT_MAX_ATTACHMENT_BYTES`, `LIMIT_MAX_TOTAL_ATTACHMENT_BYTES` | 1000 / 50 / 10 / 10 MB / 20 MB | request limits |

DB pool: each partition can hold two connections (claim transaction + chunk transaction), so keep `DB_POOL_SIZE` >= `2 x grid-size + web threads`.

### Going live with a real SMTP server
Set `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH=true`, `MAIL_STARTTLS=true`, `MAIL_FROM`. No code change.

## Build and test
```bash
./mvnw verify      # integration tests use embedded PostgreSQL + GreenMail: no Docker needed
```

## CI/CD
Azure DevOps: [azure-pipelines.yml](azure-pipelines.yml), setup notes in [docs/CICD.md](docs/CICD.md).

## Not included (on purpose, for now)
Authentication / authorization and rate limiting (the service is open), templates, SMS/push channels.
