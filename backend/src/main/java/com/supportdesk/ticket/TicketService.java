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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TicketService {

    private static final Logger log = LoggerFactory.getLogger(TicketService.class);

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCommentRepository ticketCommentRepository;
    private final AiSuggestionService aiSuggestionService;
    private final TicketSuggestionService ticketSuggestionService;

    public TicketService(TicketRepository ticketRepository,
                         UserRepository userRepository,
                         TicketCommentRepository ticketCommentRepository,
                         AiSuggestionService aiSuggestionService,
                         TicketSuggestionService ticketSuggestionService) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.ticketCommentRepository = ticketCommentRepository;
        this.aiSuggestionService = aiSuggestionService;
        this.ticketSuggestionService = ticketSuggestionService;
    }

    /**
     * Saves the ticket first, then asks AI for a triage suggestion.
     * <p>
     * No database transaction is held here: a slow model (up to the configured timeout) must
     * never keep a database connection open or block ticket creation. The ticket is committed
     * by the repository call; a valid suggestion is applied afterwards in its own short
     * transaction. Any AI or suggestion-persistence problem simply leaves the ticket
     * unclassified and the ticket is still created.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TicketResponse create(UUID customerId, CreateTicketRequest request) {
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("User", customerId));
        if (customer.getRole() != Role.CUSTOMER) {
            throw new BadRequestException("Only CUSTOMER users can create tickets");
        }

        Ticket ticket = new Ticket(customer, request.subject().trim(), request.description().trim());
        Ticket saved = ticketRepository.save(ticket);

        Optional<TicketClassification> suggestion =
                aiSuggestionService.suggest(saved.getSubject(), saved.getDescription());
        if (suggestion.isPresent()) {
            try {
                ticketSuggestionService.apply(saved.getId(), suggestion.get());
                saved.applyClassification(
                        suggestion.get().category(),
                        suggestion.get().priority(),
                        suggestion.get().sentiment());
            } catch (RuntimeException ex) {
                // The ticket row is already saved; only storing the suggestion failed.
                log.warn("AI suggestion could not be saved: {}", ex.getClass().getSimpleName());
            }
        }
        return TicketMapper.toResponse(saved);
    }

    /**
     * Agents see the whole queue; customers see only their own tickets.
     */
    public List<TicketSummaryResponse> list(TicketStatus status, UUID userId, Role role) {
        List<Ticket> tickets;
        if (role == Role.AGENT) {
            tickets = (status == null)
                    ? ticketRepository.findAllByOrderByCreatedAtDesc()
                    : ticketRepository.findByStatusOrderByCreatedAtDesc(status);
        } else {
            tickets = (status == null)
                    ? ticketRepository.findByCustomer_IdOrderByCreatedAtDesc(userId)
                    : ticketRepository.findByCustomer_IdAndStatusOrderByCreatedAtDesc(userId, status);
        }
        return tickets.stream().map(TicketMapper::toSummary).toList();
    }

    /**
     * Agents can view any ticket; a customer can view only their own ticket.
     */
    public TicketDetailResponse get(UUID id, UUID userId, Role role) {
        Ticket ticket = ticketRepository.findWithCustomerById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id));
        if (role == Role.CUSTOMER && !ticket.getCustomer().getId().equals(userId)) {
            throw new ForbiddenException("You can only view your own tickets");
        }
        List<CommentResponse> comments = ticketCommentRepository
                .findByTicket_IdOrderByCreatedAtAscIdAsc(id)
                .stream()
                .map(TicketMapper::toComment)
                .toList();
        return TicketMapper.toDetail(ticket, comments);
    }

    @Transactional
    public TicketResponse updateStatus(UUID id, TicketStatus nextStatus) {
        Ticket ticket = ticketRepository.findWithCustomerById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id));

        TicketStatus currentStatus = ticket.getStatus();
        if (currentStatus == nextStatus) {
            return TicketMapper.toResponse(ticket);
        }
        if (!currentStatus.canTransitionTo(nextStatus)) {
            throw new InvalidTicketStatusTransitionException(currentStatus, nextStatus);
        }

        ticket.changeStatus(nextStatus);
        return TicketMapper.toResponse(ticket);
    }

    /**
     * Saves an agent's reply on the ticket. Replying to an OPEN ticket moves it to IN_PROGRESS.
     */
    @Transactional
    public CommentResponse addAgentReply(UUID ticketId, UUID agentId, AddCommentRequest request) {
        Ticket ticket = ticketRepository.findWithCustomerById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));
        User agent = userRepository.findById(agentId)
                .orElseThrow(() -> new ResourceNotFoundException("User", agentId));
        if (agent.getRole() != Role.AGENT) {
            throw new ForbiddenException("Only agents can reply to tickets");
        }

        TicketComment comment = new TicketComment(ticket, agent, request.body().trim());
        TicketComment saved = ticketCommentRepository.save(comment);

        if (ticket.getStatus() == TicketStatus.OPEN) {
            ticket.changeStatus(TicketStatus.IN_PROGRESS);
        }
        return TicketMapper.toComment(saved);
    }
}
