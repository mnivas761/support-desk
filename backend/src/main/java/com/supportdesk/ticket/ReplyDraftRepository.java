package com.supportdesk.ticket;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReplyDraftRepository extends JpaRepository<ReplyDraft, UUID> {

    @EntityGraph(attributePaths = "ticket")
    List<ReplyDraft> findByTicket_IdAndStatusOrderByCreatedAtDesc(UUID ticketId, ReplyDraftStatus status);
}
