package com.supportdesk.ticket;

import com.supportdesk.ai.TicketClassification;
import com.supportdesk.common.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Persists an already validated AI classification on an existing ticket in its own,
 * short transaction.
 * <p>
 * Kept separate from {@link TicketService#create} so the slow AI call never runs inside
 * a database transaction, and so the transactional proxy is actually applied (a
 * self-invocation on {@code TicketService} would bypass it).
 */
@Service
public class TicketSuggestionService {

    private final TicketRepository ticketRepository;

    public TicketSuggestionService(TicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Transactional
    public void apply(UUID ticketId, TicketClassification classification) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));
        ticket.applyClassification(
                classification.category(),
                classification.priority(),
                classification.sentiment());
    }
}
