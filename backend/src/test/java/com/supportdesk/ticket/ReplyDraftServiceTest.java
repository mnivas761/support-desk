package com.supportdesk.ticket;

import com.supportdesk.ai.AiReplyDraftService;
import com.supportdesk.common.AiUnavailableException;
import com.supportdesk.common.BadRequestException;
import com.supportdesk.common.ForbiddenException;
import com.supportdesk.common.InvalidReplyDraftStateException;
import com.supportdesk.common.ResourceNotFoundException;
import com.supportdesk.ticket.dto.CommentResponse;
import com.supportdesk.ticket.dto.ReplyDraftResponse;
import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import com.supportdesk.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReplyDraftServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TicketCommentRepository ticketCommentRepository;

    @Mock
    private ReplyDraftRepository replyDraftRepository;

    @Mock
    private AiReplyDraftService aiReplyDraftService;

    @InjectMocks
    private ReplyDraftService replyDraftService;

    private User userWithId(String email, String fullName, Role role) {
        User user = new User(email, "hash", fullName, role);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    private Ticket ticketWithId(User customer, UUID ticketId, String subject, String description) {
        Ticket ticket = new Ticket(customer, subject, description);
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        return ticket;
    }

    private ReplyDraft draftWithId(Ticket ticket, UUID draftId, String body) {
        ReplyDraft draft = new ReplyDraft(ticket, body);
        ReflectionTestUtils.setField(draft, "id", draftId);
        return draft;
    }

    // ---------- generate ----------

    @Test
    void generate_validAgent_savesPendingDraftAndReturnsResponse() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Cannot log in", "Error on login page");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)).thenReturn(List.of());
        when(aiReplyDraftService.draft("Cannot log in", "Error on login page", List.of()))
                .thenReturn(Optional.of("Hello, thanks for reaching out."));
        when(replyDraftRepository.save(any(ReplyDraft.class))).thenAnswer(invocation -> {
            ReplyDraft saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", draftId);
            ReflectionTestUtils.setField(saved, "createdAt", Instant.now());
            return saved;
        });

        ReplyDraftResponse response = replyDraftService.generate(ticketId, agent.getId());

        assertThat(response.id()).isEqualTo(draftId);
        assertThat(response.ticketId()).isEqualTo(ticketId);
        assertThat(response.body()).isEqualTo("Hello, thanks for reaching out.");
        assertThat(response.status()).isEqualTo(ReplyDraftStatus.PENDING);
        verify(replyDraftRepository).save(any(ReplyDraft.class));
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void generate_passesExistingConversationToAi() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Cannot log in", "Error on login page");
        UUID commentId = UUID.randomUUID();
        Instant commentCreatedAt = Instant.now();
        TicketComment existing = new TicketComment(ticket, customer, "Still broken");
        ReflectionTestUtils.setField(existing, "id", commentId);
        ReflectionTestUtils.setField(existing, "createdAt", commentCreatedAt);

        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId))
                .thenReturn(List.of(existing));
        when(aiReplyDraftService.draft(eq("Cannot log in"), eq("Error on login page"), anyList()))
                .thenReturn(Optional.of("Draft reply"));
        when(replyDraftRepository.save(any(ReplyDraft.class))).thenAnswer(invocation -> invocation.getArgument(0));

        replyDraftService.generate(ticketId, agent.getId());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CommentResponse>> conversationCaptor = ArgumentCaptor.forClass(List.class);
        verify(aiReplyDraftService).draft(eq("Cannot log in"), eq("Error on login page"),
                conversationCaptor.capture());
        assertThat(conversationCaptor.getValue()).containsExactly(new CommentResponse(
                commentId, customer.getId(), "Demo Customer", "Still broken", commentCreatedAt));
    }

    @Test
    void generate_aiUnavailable_throws503ExceptionAndDoesNotSaveDraft() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Subject", "Description");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)).thenReturn(List.of());
        when(aiReplyDraftService.draft(anyString(), anyString(), anyList())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> replyDraftService.generate(ticketId, agent.getId()))
                .isInstanceOf(AiUnavailableException.class)
                .hasMessageContaining("write the reply manually");
        verify(replyDraftRepository, never()).save(any());
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void generate_nonAgent_throwsForbidden() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> replyDraftService.generate(UUID.randomUUID(), customer.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only agents");
        verifyNoInteractions(aiReplyDraftService, replyDraftRepository, ticketRepository);
    }

    @Test
    void generate_unknownAgent_throwsNotFound() {
        UUID unknownAgentId = UUID.randomUUID();
        when(userRepository.findById(unknownAgentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> replyDraftService.generate(UUID.randomUUID(), unknownAgentId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(unknownAgentId.toString());
        verifyNoInteractions(aiReplyDraftService, replyDraftRepository);
    }

    @Test
    void generate_unknownTicket_throwsNotFound() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        UUID ticketId = UUID.randomUUID();
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.findWithCustomerById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> replyDraftService.generate(ticketId, agent.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
        verifyNoInteractions(aiReplyDraftService, replyDraftRepository);
    }

    // ---------- listPending ----------

    @Test
    void listPending_agent_returnsPendingDrafts() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Subject", "Description");
        ReplyDraft draft = draftWithId(ticket, UUID.randomUUID(), "AI draft text");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.existsById(ticketId)).thenReturn(true);
        when(replyDraftRepository.findByTicket_IdAndStatusOrderByCreatedAtDesc(ticketId, ReplyDraftStatus.PENDING))
                .thenReturn(List.of(draft));

        List<ReplyDraftResponse> result = replyDraftService.listPending(ticketId, agent.getId());

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().body()).isEqualTo("AI draft text");
        assertThat(result.getFirst().status()).isEqualTo(ReplyDraftStatus.PENDING);
    }

    @Test
    void listPending_unknownTicket_throwsNotFound() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        UUID ticketId = UUID.randomUUID();
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(ticketRepository.existsById(ticketId)).thenReturn(false);

        assertThatThrownBy(() -> replyDraftService.listPending(ticketId, agent.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
    }

    @Test
    void listPending_nonAgent_throwsForbidden() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> replyDraftService.listPending(UUID.randomUUID(), customer.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only agents");
        verifyNoInteractions(replyDraftRepository);
    }

    // ---------- approve ----------

    @Test
    void approve_pendingDraft_savesEditedReplyAsCommentAndMarksApproved() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Cannot log in", "Error on login page");
        ReplyDraft draft = draftWithId(ticket, draftId, "AI draft text");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.of(draft));
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.save(any(TicketComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CommentResponse response = replyDraftService.approve(
                ticketId, draftId, agent.getId(), "  Final edited reply  ");

        assertThat(response.body()).isEqualTo("Final edited reply");
        assertThat(response.authorId()).isEqualTo(agent.getId());
        assertThat(response.authorName()).isEqualTo("Demo Agent");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(draft.getStatus()).isEqualTo(ReplyDraftStatus.APPROVED);
        ArgumentCaptor<TicketComment> commentCaptor = ArgumentCaptor.forClass(TicketComment.class);
        verify(ticketCommentRepository).save(commentCaptor.capture());
        assertThat(commentCaptor.getValue().getBody()).isEqualTo("Final edited reply");
        assertThat(commentCaptor.getValue().getAuthor()).isSameAs(agent);
        assertThat(commentCaptor.getValue().getTicket()).isSameAs(ticket);
    }

    @Test
    void approve_resolvedTicket_keepsExistingStatus() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Subject", "Description");
        ticket.changeStatus(TicketStatus.RESOLVED);
        ReplyDraft draft = draftWithId(ticket, draftId, "AI draft text");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.of(draft));
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketCommentRepository.save(any(TicketComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        replyDraftService.approve(ticketId, draftId, agent.getId(), "Closing note");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(draft.getStatus()).isEqualTo(ReplyDraftStatus.APPROVED);
    }

    @Test
    void approve_alreadyApprovedDraft_throwsConflictAndDoesNotSaveComment() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Subject", "Description");
        ReplyDraft draft = draftWithId(ticket, draftId, "AI draft text");
        draft.approve();
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> replyDraftService.approve(ticketId, draftId, agent.getId(), "Another reply"))
                .isInstanceOf(InvalidReplyDraftStateException.class)
                .hasMessageContaining("already been approved");
        verify(ticketCommentRepository, never()).save(any());
        verify(ticketRepository, never()).findById(any());
    }

    @Test
    void approve_draftBelongingToAnotherTicket_throwsNotFound() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket otherTicket = ticketWithId(customer, UUID.randomUUID(), "Other ticket", "Description");
        ReplyDraft draft = draftWithId(otherTicket, draftId, "AI draft text");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> replyDraftService.approve(ticketId, draftId, agent.getId(), "Reply"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(draftId.toString());
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void approve_unknownDraft_throwsNotFound() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        UUID draftId = UUID.randomUUID();
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> replyDraftService.approve(UUID.randomUUID(), draftId, agent.getId(), "Reply"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(draftId.toString());
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void approve_unknownTicket_throwsNotFound() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        UUID ticketId = UUID.randomUUID();
        UUID draftId = UUID.randomUUID();
        Ticket ticket = ticketWithId(customer, ticketId, "Subject", "Description");
        ReplyDraft draft = draftWithId(ticket, draftId, "AI draft text");
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));
        when(replyDraftRepository.findById(draftId)).thenReturn(Optional.of(draft));
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> replyDraftService.approve(ticketId, draftId, agent.getId(), "Reply"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ticketId.toString());
        verify(ticketCommentRepository, never()).save(any());
    }

    @Test
    void approve_nonAgent_throwsForbidden() {
        User customer = userWithId("customer@example.com", "Demo Customer", Role.CUSTOMER);
        when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> replyDraftService.approve(
                UUID.randomUUID(), UUID.randomUUID(), customer.getId(), "Reply"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only agents");
        verifyNoInteractions(replyDraftRepository, ticketCommentRepository);
    }

    @Test
    void approve_blankBody_throwsBadRequest() {
        User agent = userWithId("agent@example.com", "Demo Agent", Role.AGENT);
        when(userRepository.findById(agent.getId())).thenReturn(Optional.of(agent));

        assertThatThrownBy(() -> replyDraftService.approve(
                UUID.randomUUID(), UUID.randomUUID(), agent.getId(), "   "))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("body is required");
        verifyNoInteractions(replyDraftRepository, ticketCommentRepository);
    }
}
