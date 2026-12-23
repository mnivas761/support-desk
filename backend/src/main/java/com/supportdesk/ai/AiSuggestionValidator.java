package com.supportdesk.ai;

import com.supportdesk.ticket.Sentiment;
import com.supportdesk.ticket.TicketCategory;
import com.supportdesk.ticket.TicketPriority;

import java.util.Locale;
import java.util.Optional;

/**
 * Validates raw AI suggestions against the domain enums.
 * <p>
 * Any value that is not a known enum constant (after trimming and upper-casing) is rejected.
 * Invalid suggestions are treated as "no suggestion" rather than failing ticket creation.
 */
public final class AiSuggestionValidator {

    private AiSuggestionValidator() {
    }

    public static Optional<TicketClassification> validate(AiSuggestion suggestion) {
        if (suggestion == null) {
            return Optional.empty();
        }
        Optional<TicketCategory> category = parseEnum(TicketCategory.class, suggestion.category());
        Optional<TicketPriority> priority = parseEnum(TicketPriority.class, suggestion.priority());
        Optional<Sentiment> sentiment = parseEnum(Sentiment.class, suggestion.sentiment());
        if (category.isEmpty() || priority.isEmpty() || sentiment.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new TicketClassification(category.get(), priority.get(), sentiment.get()));
    }

    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> enumType, String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return Optional.empty();
        }
        String normalized = rawValue.trim().toUpperCase(Locale.ROOT);
        try {
            return Optional.of(Enum.valueOf(enumType, normalized));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
