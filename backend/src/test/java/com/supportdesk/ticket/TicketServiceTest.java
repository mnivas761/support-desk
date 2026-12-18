package com.supportdesk.ticket;

import com.supportdesk.common.BadRequestException;
import com.supportdesk.common.InvalidTicketStatusTransitionException;
import com.supportdesk.common.ResourceNotFoundException;
import com.supportdesk.ticket.dto.CreateTicketRequest;
import com.supportdesk.ticket.dto.TicketDetailResponse;
import com.supportdesk.ticket.dto.TicketResponse;
import com.supportdesk.ticket.dto.TicketSummaryResponse;
import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import com.supportdesk.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TicketCommentRepository ticketCommentRepository;

    @InjectMocks
    private TicketService ticketService;

    @Test
    void create_setsStatusOpenAndTrimsInput() {
        UUID customerId = UUID.randomUUID();
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.create(
                new CreateTicketRequest(customerId, "  Cannot log in  ", "  I get an error on login  "));

        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.subject()).isEqualTo("Cannot log in");
        assertThat(response.description()).isEqualTo("I get an error on login");
        assertThat(response.customerName()).isEqualTo("Demo Customer");
        verify(ticketRepository).save(any(Ticket.class));
    }

    @Test
    void create_unknownCustomer_throwsNotFound() {
        UUID customerId = UUID.randomUUID();
        when(userRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.create(
                new CreateTicketRequest(customerId, "Subject", "Description")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(customerId.toString());
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void create_agentAsCustomer_throwsBadRequest() {
        UUID userId = UUID.randomUUID();
        User agent = new User("agent@example.com", "hash", "Demo Agent", Role.AGENT);
        when(userRepository.findById(userId)).thenReturn(Optional.of(agent));

        assertThatThrownBy(() -> ticketService.create(
                new CreateTicketRequest(userId, "Subject", "Description")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("CUSTOMER");
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void list_returnsAllTicketsWhenStatusNotGiven() {
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        when(ticketRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(null);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().subject()).isEqualTo("Subject");
        assertThat(result.getFirst().status()).isEqualTo(TicketStatus.OPEN);
        verify(ticketRepository, never()).findByStatusOrderByCreatedAtDesc(any());
    }

    @Test
    void list_filtersByStatusWhenGiven() {
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Resolved one", "Description");
        ticket.changeStatus(TicketStatus.RESOLVED);
        when(ticketRepository.findByStatusOrderByCreatedAtDesc(TicketStatus.RESOLVED))
                .thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(TicketStatus.RESOLVED);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().status()).isEqualTo(TicketStatus.RESOLVED);
    }

    @Test
    void get_returnsTicketWithComments() {
        UUID ticketId = UUID.randomUUID();
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)).thenReturn(List.of());

        TicketDetailResponse result = ticketService.get(ticketId);

        assertThat(result.subject()).isEqualTo("Subject");
        assertThat(result.customerName()).isEqualTo("Demo Customer");
        assertThat(result.comments()).isEmpty();
    }

    @Test
    void get_unknownTicket_throwsNotFound() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.get(ticketId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
    }

    @Test
    void updateStatus_validTransition_changesStatus() {
        UUID ticketId = UUID.randomUUID();
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        TicketResponse result = ticketService.updateStatus(ticketId, TicketStatus.IN_PROGRESS);

        assertThat(result.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void updateStatus_sameStatus_isNoOp() {
        UUID ticketId = UUID.randomUUID();
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        TicketResponse result = ticketService.updateStatus(ticketId, TicketStatus.OPEN);

        assertThat(result.status()).isEqualTo(TicketStatus.OPEN);
    }

    @Test
    void updateStatus_invalidTransition_throwsConflict() {
        UUID ticketId = UUID.randomUUID();
        User customer = new User("customer@example.com", "hash", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        ticket.changeStatus(TicketStatus.CLOSED);
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.updateStatus(ticketId, TicketStatus.OPEN))
                .isInstanceOf(InvalidTicketStatusTransitionException.class)
                .hasMessageContaining("CLOSED")
                .hasMessageContaining("OPEN");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    }
}
