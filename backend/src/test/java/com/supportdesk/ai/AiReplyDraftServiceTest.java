package com.supportdesk.ai;

import com.supportdesk.ticket.dto.CommentResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiReplyDraftServiceTest {

    private static final String API_KEY = "test-key";

    @Mock
    private ChatClient chatClient;

    @Mock
    private ChatClient.ChatClientRequestSpec requestSpec;

    @Mock
    private ChatClient.CallResponseSpec callResponseSpec;

    private void stubPromptChain() {
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(AiPrompts.REPLY_DRAFT_SYSTEM_PROMPT)).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callResponseSpec);
    }

    @Test
    void draft_validResponse_returnsTrimmedPlainText() {
        stubPromptChain();
        when(callResponseSpec.content()).thenReturn("  Hello, we are checking this for you.  ");
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);
        List<CommentResponse> conversation = List.of(new CommentResponse(
                UUID.randomUUID(), UUID.randomUUID(), "Demo Customer", "Still broken", Instant.now()));

        Optional<String> result = service.draft("Cannot log in", "Error on login page", conversation);

        assertThat(result).contains("Hello, we are checking this for you.");
        verify(requestSpec).user(AiPrompts.replyDraftUserPrompt(
                "Cannot log in", "Error on login page", conversation));
    }

    @Test
    void draft_nullResponse_returnsEmpty() {
        stubPromptChain();
        when(callResponseSpec.content()).thenReturn(null);
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
    }

    @Test
    void draft_blankResponse_returnsEmpty() {
        stubPromptChain();
        when(callResponseSpec.content()).thenReturn("   \n  ");
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
    }

    @Test
    void draft_tooLongResponse_returnsEmpty() {
        stubPromptChain();
        when(callResponseSpec.content())
                .thenReturn("x".repeat(AiReplyDraftService.MAX_DRAFT_LENGTH + 1));
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
    }

    @Test
    void draft_maxLengthResponse_isAccepted() {
        stubPromptChain();
        String maxLength = "x".repeat(AiReplyDraftService.MAX_DRAFT_LENGTH);
        when(callResponseSpec.content()).thenReturn(maxLength);
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).contains(maxLength);
    }

    @Test
    void draft_apiErrorOrTimeout_returnsEmptyInsteadOfThrowing() {
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.call()).thenThrow(new RuntimeException("Request timed out"));
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
    }

    @Test
    void draft_disabled_skipsModelCall() {
        AiReplyDraftService service = new AiReplyDraftService(chatClient, false, API_KEY);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
        verifyNoInteractions(chatClient);
    }

    @Test
    void draft_blankApiKey_skipsModelCall() {
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, "   ");

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
        verifyNoInteractions(chatClient);
    }

    @Test
    void draft_nullApiKey_skipsModelCall() {
        AiReplyDraftService service = new AiReplyDraftService(chatClient, true, null);

        assertThat(service.draft("Subject", "Description", List.of())).isEmpty();
        verifyNoInteractions(chatClient);
    }
}
