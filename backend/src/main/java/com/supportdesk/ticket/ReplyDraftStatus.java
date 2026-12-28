package com.supportdesk.ticket;

/**
 * Lifecycle of an AI reply draft. A draft is a suggestion only; the approved reply text
 * is stored as an ordinary agent comment on the ticket.
 */
public enum ReplyDraftStatus {
    PENDING,
    APPROVED
}
