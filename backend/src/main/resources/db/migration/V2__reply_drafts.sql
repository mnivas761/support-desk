-- AI reply drafts live in their own table so they are never visible to customers
-- until an agent reviews/edits and approves them (human-in-the-loop).
CREATE TABLE reply_drafts (
    id         UUID PRIMARY KEY,
    ticket_id  UUID        NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    body       TEXT        NOT NULL,
    status     VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_reply_drafts_ticket_id ON reply_drafts (ticket_id);
