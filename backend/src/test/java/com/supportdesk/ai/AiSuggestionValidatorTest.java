package com.supportdesk.ai;

import com.supportdesk.ticket.Sentiment;
import com.supportdesk.ticket.TicketCategory;
import com.supportdesk.ticket.TicketPriority;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AiSuggestionValidatorTest {

    @Test
    void acceptsKnownValues() {
        Optional<TicketClassification> result = AiSuggestionValidator.validate(
                new AiSuggestion("TECHNICAL", "HIGH", "NEGATIVE"));

        assertThat(result).contains(new TicketClassification(
                TicketCategory.TECHNICAL, TicketPriority.HIGH, Sentiment.NEGATIVE));
    }

    @Test
    void normalizesCaseAndSurroundingWhitespace() {
        Optional<TicketClassification> result = AiSuggestionValidator.validate(
                new AiSuggestion(" billing ", "low", "Neutral"));

        assertThat(result).contains(new TicketClassification(
                TicketCategory.BILLING, TicketPriority.LOW, Sentiment.NEUTRAL));
    }

    @Test
    void rejectsUnknownCategory() {
        assertThat(AiSuggestionValidator.validate(
                new AiSuggestion("SALES", "HIGH", "NEGATIVE"))).isEmpty();
    }

    @Test
    void rejectsUnknownPriority() {
        assertThat(AiSuggestionValidator.validate(
                new AiSuggestion("TECHNICAL", "CRITICAL", "NEGATIVE"))).isEmpty();
    }

    @Test
    void rejectsUnknownSentiment() {
        assertThat(AiSuggestionValidator.validate(
                new AiSuggestion("TECHNICAL", "HIGH", "ANGRY"))).isEmpty();
    }

    @Test
    void rejectsBlankValues() {
        assertThat(AiSuggestionValidator.validate(
                new AiSuggestion("TECHNICAL", "   ", "NEGATIVE"))).isEmpty();
    }

    @Test
    void rejectsNullSuggestion() {
        assertThat(AiSuggestionValidator.validate(null)).isEmpty();
    }

    @Test
    void rejectsMissingField() {
        assertThat(AiSuggestionValidator.validate(
                new AiSuggestion("TECHNICAL", null, "NEGATIVE"))).isEmpty();
    }
}
