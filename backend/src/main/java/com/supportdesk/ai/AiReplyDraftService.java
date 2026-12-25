package com.supportdesk.ai;

import com.supportdesk.ticket.dto.CommentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Generates an AI reply draft for a support ticket.
 * <p>
 * The draft is a suggestion only: it is returned as plain text for an agent to review,
 * edit and approve (or discard). Any AI failure (disabled, no API key, timeout, empty or
 * oversized output) returns an empty result instead of throwing, so the caller can tell
 * the agent to write the reply manually.
 */
@Service
public class AiReplyDraftService {

    private static final Logger log = LoggerFactory.getLogger(AiReplyDraftService.class);

    /** Matches the maximum length of an agent reply. */
    static final int MAX_DRAFT_LENGTH = 5000;

    private final ChatClient aiChatClient;
    private final boolean enabled;
    private final String apiKey;

    public AiReplyDraftService(ChatClient aiChatClient,
                               @Value("${app.ai.enabled:true}") boolean enabled,
                               @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.aiChatClient = aiChatClient;
        this.enabled = enabled;
        this.apiKey = apiKey;
    }

    public Optional<String> draft(String subject, String description, List<CommentResponse> conversation) {
        if (!enabled) {
            log.debug("AI reply draft skipped: AI is disabled");
            return Optional.empty();
        }
        if (apiKey == null || apiKey.isBlank()) {
            // Skip the network call entirely so a missing key never turns into a slow timeout.
            log.warn("AI reply draft skipped: OPENAI_API_KEY is not configured");
            return Optional.empty();
        }
        try {
            String draft = aiChatClient.prompt()
                    .system(AiPrompts.REPLY_DRAFT_SYSTEM_PROMPT)
                    .user(AiPrompts.replyDraftUserPrompt(subject, description, conversation))
                    .call()
                    .content();
            if (draft == null || draft.isBlank()) {
                log.warn("AI reply draft skipped: model returned empty text");
                return Optional.empty();
            }
            String normalized = draft.trim();
            if (normalized.length() > MAX_DRAFT_LENGTH) {
                log.warn("AI reply draft skipped: response too long ({} characters)", normalized.length());
                return Optional.empty();
            }
            return Optional.of(normalized);
        } catch (RuntimeException ex) {
            // Deliberately log no stack trace: provider errors can include request details.
            log.warn("AI reply draft skipped: {} - {}", ex.getClass().getSimpleName(), ex.getMessage());
            return Optional.empty();
        }
    }
}
