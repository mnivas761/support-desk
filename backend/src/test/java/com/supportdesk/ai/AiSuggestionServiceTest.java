package com.supportdesk.ai;

import com.supportdesk.ticket.Sentiment;
import com.supportdesk.ticket.TicketCategory;
import com.supportdesk.ticket.TicketPriority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiSuggestionServiceTest {

    private static final String API_KEY = "test-key";

    @Mock
    private ChatClient chatClient;

    @Mock
    private ChatClient.ChatClientRequestSpec requestSpec;

    @Mock
    private ChatClient.CallResponseSpec callResponseSpec;

    private void stubPromptChain() {
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(AiPrompts.SUGGESTION_SYSTEM_PROMPT)).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callResponseSpec);
    }

    @Test
    void suggest_validResponse_returnsValidatedClassification() {
        stubPromptChain();
        when(callResponseSpec.entity(AiSuggestion.class))
                .thenReturn(new AiSuggestion("TECHNICAL", "high", " negative "));
        AiSuggestionService service = new AiSuggestionService(chatClient, true, API_KEY);

        Optional<TicketClassification> result =
                service.suggest("Cannot reset password", "Reset email never arrives.");

        assertThat(result).contains(new TicketClassification(
                TicketCategory.TECHNICAL, TicketPriority.HIGH, Sentiment.NEGATIVE));
        verify(requestSpec).user(AiPrompts.suggestionUserPrompt(
                "Cannot reset password", "Reset email never arrives."));
    }

    @Test
    void suggest_invalidEnumValue_returnsEmpty() {
        stubPromptChain();
        when(callResponseSpec.entity(AiSuggestion.class))
                .thenReturn(new AiSuggestion("SALES", "HIGH", "NEGATIVE"));
        AiSuggestionService service = new AiSuggestionService(chatClient, true, API_KEY);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
    }

    @Test
    void suggest_nullEntity_returnsEmpty() {
        stubPromptChain();
        when(callResponseSpec.entity(AiSuggestion.class)).thenReturn(null);
        AiSuggestionService service = new AiSuggestionService(chatClient, true, API_KEY);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
    }

    @Test
    void suggest_apiErrorOrTimeout_returnsEmptyInsteadOfThrowing() {
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenThrow(new RuntimeException("Request timed out"));
        AiSuggestionService service = new AiSuggestionService(chatClient, true, API_KEY);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
    }

    @Test
    void suggest_malformedModelOutput_returnsEmptyInsteadOfThrowing() {
        stubPromptChain();
        when(callResponseSpec.entity(AiSuggestion.class))
                .thenThrow(new RuntimeException("Failed to convert response to AiSuggestion"));
        AiSuggestionService service = new AiSuggestionService(chatClient, true, API_KEY);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
    }

    @Test
    void suggest_disabled_skipsModelCall() {
        AiSuggestionService service = new AiSuggestionService(chatClient, false, API_KEY);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
        verifyNoInteractions(chatClient);
    }

    @Test
    void suggest_blankApiKey_skipsModelCall() {
        AiSuggestionService service = new AiSuggestionService(chatClient, true, "   ");

        assertThat(service.suggest("Subject", "Description")).isEmpty();
        verifyNoInteractions(chatClient);
    }

    @Test
    void suggest_nullApiKey_skipsModelCall() {
        AiSuggestionService service = new AiSuggestionService(chatClient, true, null);

        assertThat(service.suggest("Subject", "Description")).isEmpty();
        verifyNoInteractions(chatClient);
    }
}
