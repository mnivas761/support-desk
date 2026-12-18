package com.supportdesk.ticket;

import com.supportdesk.common.BadRequestException;
import com.supportdesk.common.InvalidTicketStatusTransitionException;
import com.supportdesk.common.ResourceNotFoundException;
import com.supportdesk.ticket.dto.CommentResponse;
import com.supportdesk.ticket.dto.CreateTicketRequest;
import com.supportdesk.ticket.dto.TicketDetailResponse;
import com.supportdesk.ticket.dto.TicketResponse;
import com.supportdesk.ticket.dto.TicketSummaryResponse;
import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import com.supportdesk.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class TicketService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCommentRepository ticketCommentRepository;

    public TicketService(TicketRepository ticketRepository,
                         UserRepository userRepository,
                         TicketCommentRepository ticketCommentRepository) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.ticketCommentRepository = ticketCommentRepository;
    }

    @Transactional
    public TicketResponse create(CreateTicketRequest request) {
        User customer = userRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.customerId()));
        if (customer.getRole() != Role.CUSTOMER) {
            throw new BadRequestException("customerId must belong to a CUSTOMER user");
        }

        Ticket ticket = new Ticket(customer, request.subject().trim(), request.description().trim());
        Ticket saved = ticketRepository.save(ticket);
        return TicketMapper.toResponse(saved);
    }

    public List<TicketSummaryResponse> list(TicketStatus status) {
        List<Ticket> tickets = (status == null)
                ? ticketRepository.findAllByOrderByCreatedAtDesc()
                : ticketRepository.findByStatusOrderByCreatedAtDesc(status);
        return tickets.stream().map(TicketMapper::toSummary).toList();
    }

    public TicketDetailResponse get(UUID id) {
        Ticket ticket = ticketRepository.findWithCustomerById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id));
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
}
