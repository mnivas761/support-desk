package com.supportdesk.ticket;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * An AI-suggested reply draft for a ticket.
 * <p>
 * Kept separate from {@link TicketComment}: a pending draft is only visible to agents and
 * never reaches the customer. On approval the agent's final (possibly edited) text is saved
 * as a normal ticket comment and this draft is marked {@link ReplyDraftStatus#APPROVED}.
 */
@Entity
@Table(name = "reply_drafts")
public class ReplyDraft {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;

    @Column(nullable = false, columnDefinition = "text")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReplyDraftStatus status = ReplyDraftStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReplyDraft() {
        // JPA
    }

    public ReplyDraft(Ticket ticket, String body) {
        this.ticket = ticket;
        this.body = body;
        this.status = ReplyDraftStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        Instant now = now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (status == null) {
            status = ReplyDraftStatus.PENDING;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = now();
    }

    public void approve() {
        this.status = ReplyDraftStatus.APPROVED;
        this.updatedAt = now();
    }

    /** PostgreSQL timestamptz stores microseconds; truncate so responses match what is read back. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public Ticket getTicket() {
        return ticket;
    }

    public String getBody() {
        return body;
    }

    public ReplyDraftStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
