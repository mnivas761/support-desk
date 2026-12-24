package com.supportdesk.ticket;

import com.supportdesk.ai.TicketClassification;
import com.supportdesk.common.ResourceNotFoundException;
import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketSuggestionServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @InjectMocks
    private TicketSuggestionService ticketSuggestionService;

    @Test
    void apply_setsClassificationOnExistingTicket() {
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        TicketClassification classification = new TicketClassification(
                TicketCategory.BILLING, TicketPriority.HIGH, Sentiment.NEGATIVE);

        ticketSuggestionService.apply(ticketId, classification);

        assertThat(ticket.getCategory()).isEqualTo(TicketCategory.BILLING);
        assertThat(ticket.getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(ticket.getSentiment()).isEqualTo(Sentiment.NEGATIVE);
    }

    @Test
    void apply_unknownTicket_throwsNotFound() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketSuggestionService.apply(ticketId,
                new TicketClassification(TicketCategory.TECHNICAL, TicketPriority.LOW, Sentiment.NEUTRAL)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
    }
}
