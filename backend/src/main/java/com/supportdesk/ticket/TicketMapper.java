package com.supportdesk.ticket;

import com.supportdesk.ticket.dto.CommentResponse;
import com.supportdesk.ticket.dto.TicketDetailResponse;
import com.supportdesk.ticket.dto.TicketResponse;
import com.supportdesk.ticket.dto.TicketSummaryResponse;

import java.util.List;

public final class TicketMapper {

    private TicketMapper() {
    }

    public static TicketResponse toResponse(Ticket ticket) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getCustomer().getId(),
                ticket.getCustomer().getFullName(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getSentiment(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt()
        );
    }

    public static TicketSummaryResponse toSummary(Ticket ticket) {
        return new TicketSummaryResponse(
                ticket.getId(),
                ticket.getCustomer().getId(),
                ticket.getCustomer().getFullName(),
                ticket.getSubject(),
                ticket.getStatus(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt()
        );
    }

    public static TicketDetailResponse toDetail(Ticket ticket, List<CommentResponse> comments) {
        return new TicketDetailResponse(
                ticket.getId(),
                ticket.getCustomer().getId(),
                ticket.getCustomer().getFullName(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getStatus(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getSentiment(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                comments
        );
    }

    public static CommentResponse toComment(TicketComment comment) {
        return new CommentResponse(
                comment.getId(),
                comment.getAuthor().getId(),
                comment.getAuthor().getFullName(),
                comment.getBody(),
                comment.getCreatedAt()
        );
    }
}
