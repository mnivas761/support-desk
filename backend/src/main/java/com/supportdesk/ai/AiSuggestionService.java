package com.supportdesk.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Asks the language model for a ticket triage suggestion (category, priority, sentiment)
 * and validates it against the domain enums.
 * <p>
 * Suggestions are best-effort. When AI is disabled, not configured, times out, fails or
 * returns an invalid payload, this service returns an empty result instead of throwing,
 * so ticket creation is never blocked by an AI problem.
 */
@Service
public class AiSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(AiSuggestionService.class);

    private final ChatClient aiChatClient;
    private final boolean enabled;
    private final String apiKey;

    public AiSuggestionService(ChatClient aiChatClient,
                               @Value("${app.ai.enabled:true}") boolean enabled,
                               @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.aiChatClient = aiChatClient;
        this.enabled = enabled;
        this.apiKey = apiKey;
    }

    public Optional<TicketClassification> suggest(String subject, String description) {
        if (!enabled) {
            log.debug("AI suggestion skipped: AI is disabled");
            return Optional.empty();
        }
        if (apiKey == null || apiKey.isBlank()) {
            // Skip the network call entirely so a missing key never turns into a slow timeout.
            log.warn("AI suggestion skipped: OPENAI_API_KEY is not configured");
            return Optional.empty();
        }
        try {
            AiSuggestion raw = aiChatClient.prompt()
                    .system(AiPrompts.SUGGESTION_SYSTEM_PROMPT)
                    .user(AiPrompts.suggestionUserPrompt(subject, description))
                    .call()
                    .entity(AiSuggestion.class);
            Optional<TicketClassification> valid = AiSuggestionValidator.validate(raw);
            if (valid.isEmpty()) {
                log.warn("AI suggestion skipped: model returned no usable classification");
            }
            return valid;
        } catch (RuntimeException ex) {
            // Deliberately log no stack trace: provider errors can include request details.
            log.warn("AI suggestion skipped: {} - {}", ex.getClass().getSimpleName(), ex.getMessage());
            return Optional.empty();
        }
    }
}
