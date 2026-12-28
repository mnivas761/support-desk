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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Human-in-the-loop AI reply drafts.
 * <p>
 * Generating a draft only stores a {@link ReplyDraft} with status {@code PENDING}; it is
 * never added to {@code ticket_comments}, so customers cannot see it. Only when an agent
 * approves the draft does the agent's final (possibly edited) text become an ordinary
 * agent comment on the ticket.
 */
@Service
public class ReplyDraftService {

    static final String AI_UNAVAILABLE_MESSAGE =
            "AI reply draft is unavailable right now. Please write the reply manually.";

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCommentRepository ticketCommentRepository;
    private final ReplyDraftRepository replyDraftRepository;
    private final AiReplyDraftService aiReplyDraftService;

    public ReplyDraftService(TicketRepository ticketRepository,
                             UserRepository userRepository,
                             TicketCommentRepository ticketCommentRepository,
                             ReplyDraftRepository replyDraftRepository,
                             AiReplyDraftService aiReplyDraftService) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.ticketCommentRepository = ticketCommentRepository;
        this.replyDraftRepository = replyDraftRepository;
        this.aiReplyDraftService = aiReplyDraftService;
    }

    /**
     * Generates an AI reply draft and saves it as {@code PENDING}.
     * <p>
     * No database transaction is held while the model runs (same reasoning as ticket
     * creation): a slow AI call must not keep a database connection open.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ReplyDraftResponse generate(UUID ticketId, UUID agentId) {
        requireAgent(agentId, "generate reply drafts");
        Ticket ticket = ticketRepository.findWithCustomerById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));
        List<CommentResponse> conversation = ticketCommentRepository
                .findByTicket_IdOrderByCreatedAtAscIdAsc(ticketId)
                .stream()
                .map(TicketMapper::toComment)
                .toList();

        String draftBody = aiReplyDraftService.draft(ticket.getSubject(), ticket.getDescription(), conversation)
                .orElseThrow(() -> new AiUnavailableException(AI_UNAVAILABLE_MESSAGE));

        ReplyDraft saved = replyDraftRepository.save(new ReplyDraft(ticket, draftBody));
        return toResponse(saved);
    }

    /**
     * Pending drafts for an agent to review (for example after reloading the ticket page).
     */
    @Transactional(readOnly = true)
    public List<ReplyDraftResponse> listPending(UUID ticketId, UUID agentId) {
        requireAgent(agentId, "view reply drafts");
        if (!ticketRepository.existsById(ticketId)) {
            throw new ResourceNotFoundException("Ticket", ticketId);
        }
        return replyDraftRepository
                .findByTicket_IdAndStatusOrderByCreatedAtDesc(ticketId, ReplyDraftStatus.PENDING)
                .stream()
                .map(ReplyDraftService::toResponse)
                .toList();
    }

    /**
     * Approves a pending draft using the agent's final (possibly edited) text.
     * <p>
     * The final text is saved as a normal agent comment; replying as an agent moves an
     * OPEN ticket to IN_PROGRESS (same rule as {@link TicketService#addAgentReply}).
     */
    @Transactional
    public CommentResponse approve(UUID ticketId, UUID draftId, UUID agentId, String finalBody) {
        User agent = requireAgent(agentId, "approve reply drafts");
        if (finalBody == null || finalBody.isBlank()) {
            throw new BadRequestException("body is required");
        }
        ReplyDraft draft = replyDraftRepository.findById(draftId)
                .orElseThrow(() -> new ResourceNotFoundException("ReplyDraft", draftId));
        if (!draft.getTicket().getId().equals(ticketId)) {
            throw new ResourceNotFoundException("ReplyDraft", draftId);
        }
        if (draft.getStatus() != ReplyDraftStatus.PENDING) {
            throw new InvalidReplyDraftStateException("Reply draft has already been approved");
        }
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));

        TicketComment savedComment = ticketCommentRepository.save(
                new TicketComment(ticket, agent, finalBody.trim()));
        if (ticket.getStatus() == TicketStatus.OPEN) {
            ticket.changeStatus(TicketStatus.IN_PROGRESS);
        }
        draft.approve();
        return TicketMapper.toComment(savedComment);
    }

    private User requireAgent(UUID agentId, String action) {
        User agent = userRepository.findById(agentId)
                .orElseThrow(() -> new ResourceNotFoundException("User", agentId));
        if (agent.getRole() != Role.AGENT) {
            throw new ForbiddenException("Only agents can " + action);
        }
        return agent;
    }

    private static ReplyDraftResponse toResponse(ReplyDraft draft) {
        return new ReplyDraftResponse(
                draft.getId(),
                draft.getTicket().getId(),
                draft.getBody(),
                draft.getStatus(),
                draft.getCreatedAt());
    }
}
