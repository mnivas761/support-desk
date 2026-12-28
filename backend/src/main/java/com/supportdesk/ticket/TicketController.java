package com.supportdesk.ticket;

import com.supportdesk.auth.AppUserPrincipal;
import com.supportdesk.ticket.dto.AddCommentRequest;
import com.supportdesk.ticket.dto.ApproveReplyDraftRequest;
import com.supportdesk.ticket.dto.CommentResponse;
import com.supportdesk.ticket.dto.CreateTicketRequest;
import com.supportdesk.ticket.dto.ReplyDraftResponse;
import com.supportdesk.ticket.dto.TicketDetailResponse;
import com.supportdesk.ticket.dto.TicketResponse;
import com.supportdesk.ticket.dto.TicketSummaryResponse;
import com.supportdesk.ticket.dto.UpdateTicketStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;
    private final ReplyDraftService replyDraftService;

    public TicketController(TicketService ticketService, ReplyDraftService replyDraftService) {
        this.ticketService = ticketService;
        this.replyDraftService = replyDraftService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResponse create(@AuthenticationPrincipal AppUserPrincipal principal,
                                 @Valid @RequestBody CreateTicketRequest request) {
        return ticketService.create(principal.getId(), request);
    }

    @GetMapping
    public List<TicketSummaryResponse> list(@AuthenticationPrincipal AppUserPrincipal principal,
                                            @RequestParam(required = false) TicketStatus status) {
        return ticketService.list(status, principal.getId(), principal.getRole());
    }

    @GetMapping("/{id}")
    public TicketDetailResponse get(@AuthenticationPrincipal AppUserPrincipal principal,
                                    @PathVariable UUID id) {
        return ticketService.get(id, principal.getId(), principal.getRole());
    }

    @PatchMapping("/{id}/status")
    public TicketResponse updateStatus(@PathVariable UUID id,
                                       @Valid @RequestBody UpdateTicketStatusRequest request) {
        return ticketService.updateStatus(id, request.status());
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse addReply(@AuthenticationPrincipal AppUserPrincipal principal,
                                    @PathVariable UUID id,
                                    @Valid @RequestBody AddCommentRequest request) {
        return ticketService.addAgentReply(id, principal.getId(), request);
    }

    @PostMapping("/{id}/reply-drafts")
    @ResponseStatus(HttpStatus.CREATED)
    public ReplyDraftResponse generateReplyDraft(@AuthenticationPrincipal AppUserPrincipal principal,
                                                 @PathVariable UUID id) {
        return replyDraftService.generate(id, principal.getId());
    }

    @GetMapping("/{id}/reply-drafts")
    public List<ReplyDraftResponse> listPendingReplyDrafts(@AuthenticationPrincipal AppUserPrincipal principal,
                                                           @PathVariable UUID id) {
        return replyDraftService.listPending(id, principal.getId());
    }

    @PostMapping("/{id}/reply-drafts/{draftId}/approve")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse approveReplyDraft(@AuthenticationPrincipal AppUserPrincipal principal,
                                             @PathVariable UUID id,
                                             @PathVariable UUID draftId,
                                             @Valid @RequestBody ApproveReplyDraftRequest request) {
        return replyDraftService.approve(id, draftId, principal.getId(), request.body());
    }
}
