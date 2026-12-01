-- Queue tables. The email_queue table IS the queue: the API inserts PENDING rows, the Spring Batch job claims them.

CREATE TABLE email_request (
    id              UUID PRIMARY KEY,
    idempotency_key VARCHAR(200),
    message_count   INT         NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_email_request_idem ON email_request (idempotency_key) WHERE idempotency_key IS NOT NULL;

CREATE TABLE email_queue (
    id                  BIGSERIAL PRIMARY KEY,
    request_id          UUID         NOT NULL REFERENCES email_request (id) ON DELETE CASCADE,
    reference           VARCHAR(200),
    to_addresses        TEXT[]       NOT NULL,
    cc_addresses        TEXT[]       NOT NULL DEFAULT '{}',
    bcc_addresses       TEXT[]       NOT NULL DEFAULT '{}',
    subject             TEXT         NOT NULL,
    body                TEXT         NOT NULL,
    html                BOOLEAN      NOT NULL DEFAULT FALSE,
    status              VARCHAR(16)  NOT NULL DEFAULT 'PENDING',  -- PENDING | PROCESSING | SENT | FAILED
    attempts            INT          NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_by           VARCHAR(100),
    locked_at           TIMESTAMPTZ,
    last_error_code     VARCHAR(64),
    last_error          TEXT,
    provider_message_id TEXT,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at             TIMESTAMPTZ,
    CONSTRAINT ck_email_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED'))
);

-- The hot query of the batch job: "next claimable rows in id order".
CREATE INDEX ix_email_queue_claim ON email_queue (next_attempt_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_email_queue_processing ON email_queue (locked_at) WHERE status = 'PROCESSING';
CREATE INDEX ix_email_queue_request ON email_queue (request_id, id);
CREATE INDEX ix_email_queue_done ON email_queue (updated_at) WHERE status IN ('SENT', 'FAILED');

CREATE TABLE email_attachment (
    id           BIGSERIAL PRIMARY KEY,
    email_id     BIGINT       NOT NULL REFERENCES email_queue (id) ON DELETE CASCADE,
    filename     VARCHAR(255) NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    content      BYTEA        NOT NULL
);
CREATE INDEX ix_email_attachment_email ON email_attachment (email_id);
