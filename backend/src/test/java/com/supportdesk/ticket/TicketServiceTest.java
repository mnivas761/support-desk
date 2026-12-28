package com.supportdesk.ticket;

import com.supportdesk.ai.AiSuggestionService;
import com.supportdesk.ai.TicketClassification;
import com.supportdesk.common.BadRequestException;
import com.supportdesk.common.ForbiddenException;
import com.supportdesk.common.InvalidTicketStatusTransitionException;
import com.supportdesk.common.ResourceNotFoundException;
import com.supportdesk.ticket.dto.AddCommentRequest;
import com.supportdesk.ticket.dto.CommentResponse;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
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

    @Mock
    private AiSuggestionService aiSuggestionService;

    @Mock
    private TicketSuggestionService ticketSuggestionService;

    @InjectMocks
    private TicketService ticketService;

    private User userWithId(String email, String fullName, Role role) {
        User user = new User(email, "hash", fullName, role);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    // ---------- create ----------

    @Test
    void create_setsStatusOpenAndTrimsInput() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.create(customer.getId(),
                new CreateTicketRequest("  Cannot log in  ", "  I get an error on login  "));

        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.subject()).isEqualTo("Cannot log in");
        assertThat(response.description()).isEqualTo("I get an error on login");
        assertThat(response.customerName()).isEqualTo("Demo Customer");
        verify(ticketRepository).save(any(Ticket.class));
    }

    @Test
    void create_validAiSuggestion_savesAndAppliesClassification() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", ticketId);
            return saved;
        });
        TicketClassification classification = new TicketClassification(
                TicketCategory.BILLING, TicketPriority.HIGH, Sentiment.NEGATIVE);
        when(aiSuggestionService.suggest("Invoice charged twice", "Charged twice in March."))
                .thenReturn(Optional.of(classification));

        TicketResponse response = ticketService.create(customer.getId(),
                new CreateTicketRequest("Invoice charged twice", "Charged twice in March."));

        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.category()).isEqualTo(TicketCategory.BILLING);
        assertThat(response.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(response.sentiment()).isEqualTo(Sentiment.NEGATIVE);
        verify(ticketSuggestionService).apply(ticketId, classification);
    }

    @Test
    void create_noAiSuggestion_stillCreatesUnclassifiedTicket() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiSuggestionService.suggest("Cannot log in", "I get an error on login"))
                .thenReturn(Optional.empty());

        TicketResponse response = ticketService.create(customer.getId(),
                new CreateTicketRequest("Cannot log in", "I get an error on login"));

        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.category()).isNull();
        assertThat(response.priority()).isNull();
        assertThat(response.sentiment()).isNull();
        verify(ticketRepository).save(any(Ticket.class));
        verify(ticketSuggestionService, never()).apply(any(), any());
    }

    @Test
    void create_storingAiSuggestionFails_ticketStillCreatedWithoutClassification() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", ticketId);
            return saved;
        });
        TicketClassification classification = new TicketClassification(
                TicketCategory.TECHNICAL, TicketPriority.MEDIUM, Sentiment.NEUTRAL);
        when(aiSuggestionService.suggest("App crashes", "Crash on startup"))
                .thenReturn(Optional.of(classification));
        doThrow(new RuntimeException("Database unavailable"))
                .when(ticketSuggestionService).apply(eq(ticketId), eq(classification));

        TicketResponse response = ticketService.create(customer.getId(),
                new CreateTicketRequest("App crashes", "Crash on startup"));

        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.subject()).isEqualTo("App crashes");
        assertThat(response.category()).isNull();
        assertThat(response.priority()).isNull();
        assertThat(response.sentiment()).isNull();
    }

    @Test
    void create_unknownCustomer_throwsNotFound() {
        UUID customerId = UUID.randomUUID();
        when(userRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.create(customerId,
                new CreateTicketRequest("Subject", "Description")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(customerId.toString());
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void create_agentAsCustomer_throwsBadRequest() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));

        assertThatThrownBy(() -> ticketService.create(agent.getId(),
                new CreateTicketRequest("Subject", "Description")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("CUSTOMER");
        verify(ticketRepository, never()).save(any());
    }

    // ---------- list (role-based visibility) ----------

    @Test
    void list_customer_seesOnlyOwnTickets() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "My ticket", "Description");
        when(ticketRepository.findByCustomer_IdOrderByCreatedAtDesc(customer.getId()))
                .thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(null, customer.getId(), Role.CUSTOMER);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().subject()).isEqualTo("My ticket");
        verify(ticketRepository, never()).findAllByOrderByCreatedAtDesc();
        verify(ticketRepository, never()).findByStatusOrderByCreatedAtDesc(any());
    }

    @Test
    void list_customer_withStatusFilter() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Resolved one", "Description");
        ticket.changeStatus(TicketStatus.RESOLVED);
        when(ticketRepository.findByCustomer_IdAndStatusOrderByCreatedAtDesc(
                customer.getId(), TicketStatus.RESOLVED)).thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(TicketStatus.RESOLVED, customer.getId(), Role.CUSTOMER);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().status()).isEqualTo(TicketStatus.RESOLVED);
    }

    @Test
    void list_agent_seesWholeQueue() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        Ticket ticket = new Ticket(customer, "Someone's ticket", "Description");
        when(ticketRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(null, agent.getId(), Role.AGENT);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().subject()).isEqualTo("Someone's ticket");
        verify(ticketRepository, never()).findByCustomer_IdOrderByCreatedAtDesc(any());
    }

    @Test
    void list_agent_withStatusFilter() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        Ticket ticket = new Ticket(customer, "Resolved one", "Description");
        ticket.changeStatus(TicketStatus.RESOLVED);
        when(ticketRepository.findByStatusOrderByCreatedAtDesc(TicketStatus.RESOLVED))
                .thenReturn(List.of(ticket));

        List<TicketSummaryResponse> result = ticketService.list(TicketStatus.RESOLVED, agent.getId(), Role.AGENT);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().status()).isEqualTo(TicketStatus.RESOLVED);
    }

    // ---------- get (ownership check) ----------

    @Test
    void get_customerOwner_canViewOwnTicket() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)).thenReturn(List.of());

        TicketDetailResponse result = ticketService.get(ticketId, customer.getId(), Role.CUSTOMER);

        assertThat(result.subject()).isEqualTo("Subject");
        assertThat(result.comments()).isEmpty();
    }

    @Test
    void get_customerViewingAnotherCustomersTicket_throwsForbidden() {
        User owner = userWithId("owner@example.com", "Owner", Role.CUSTOMER);
        User otherCustomer = userWithId("other@example.com", "Other", Role.CUSTOMER);
        Ticket ticket = new Ticket(owner, "Private ticket", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.get(ticketId, otherCustomer.getId(), Role.CUSTOMER))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("own tickets");
        verify(ticketCommentRepository, never()).findByTicket_IdOrderByCreatedAtAscIdAsc(any());
    }

    @Test
    void get_agentCanViewAnyCustomersTicket() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)).thenReturn(List.of());

        TicketDetailResponse result = ticketService.get(ticketId, agent.getId(), Role.AGENT);

        assertThat(result.customerName()).isEqualTo("Demo Customer");
    }

    @Test
    void get_unknownTicket_throwsNotFound() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.get(ticketId, UUID.randomUUID(), Role.AGENT))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
    }

    // ---------- updateStatus ----------

    @Test
    void updateStatus_validTransition_changesStatus() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        TicketResponse result = ticketService.updateStatus(ticketId, TicketStatus.IN_PROGRESS);

        assertThat(result.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void updateStatus_sameStatus_isNoOp() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        TicketResponse result = ticketService.updateStatus(ticketId, TicketStatus.OPEN);

        assertThat(result.status()).isEqualTo(TicketStatus.OPEN);
    }

    @Test
    void updateStatus_invalidTransition_throwsConflict() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        ticket.changeStatus(TicketStatus.CLOSED);
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.updateStatus(ticketId, TicketStatus.OPEN))
                .isInstanceOf(InvalidTicketStatusTransitionException.class)
                .hasMessageContaining("CLOSED")
                .hasMessageContaining("OPEN");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    }

    // ---------- addAgentReply ----------

    @Test
    void addAgentReply_savesTrimmedReplyAndMovesOpenTicketToInProgress() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketCommentRepository.save(any(TicketComment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CommentResponse response = ticketService.addAgentReply(ticketId, agent.getId(),
                new AddCommentRequest("  We are checking this for you.  "));

        assertThat(response.body()).isEqualTo("We are checking this for you.");
        assertThat(response.authorName()).isEqualTo("Demo Agent");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(ticketCommentRepository).save(any(TicketComment.class));
    }

    @Test
    void addAgentReply_keepsExistingStatusWhenAlreadyInProgress() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        ticket.changeStatus(TicketStatus.RESOLVED);
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketCommentRepository.save(any(TicketComment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ticketService.addAgentReply(ticketId, agent.getId(), new AddCommentRequest("Closing note"));

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.RESOLVED);
    }

    @Test
    void addAgentReply_nonAgent_throwsForbidden() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        Ticket ticket = new Ticket(customer, "Subject", "Description");
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> ticketService.addAgentReply(ticketId, customer.getId(),
                new AddCommentRequest("Trying to reply")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("agents");
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void addAgentReply_unknownTicket_throwsNotFound() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.addAgentReply(ticketId, UUID.randomUUID(),
                new AddCommentRequest("Reply")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
        verify(ticketCommentRepository, never()).save(any());
    }
}
