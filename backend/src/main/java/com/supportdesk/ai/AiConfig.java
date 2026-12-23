package com.supportdesk.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the Spring AI chat client used for ticket suggestions and reply drafts.
 * <p>
 * The underlying model is configured through the {@code spring.ai.openai.*} properties.
 * The API key is read from the {@code OPENAI_API_KEY} environment variable only.
 */
@Configuration
public class AiConfig {

    @Bean
    ChatClient aiChatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }
}
