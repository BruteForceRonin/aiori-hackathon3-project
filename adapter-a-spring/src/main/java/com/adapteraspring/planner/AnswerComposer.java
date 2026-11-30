package com.adapteraspring.planner;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
@Slf4j
public class AnswerComposer {

    private final ChatClient chatClient;
    private final String plannerMode;

    public AnswerComposer(
            ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
            @Value("${planner.mode:passthrough}") String plannerMode) {
        ChatClient.Builder chatClientBuilder = chatClientBuilderProvider.getIfAvailable();
        this.chatClient = chatClientBuilder == null ? null : chatClientBuilder.build();
        this.plannerMode = plannerMode;
    }

    public String compose(JsonNode bResult) {
        if (!"agentic".equalsIgnoreCase(plannerMode)) {
            return null;
        }
        if (chatClient == null) {
            log.warn("Agent answer ChatClient is unavailable; using fallback");
            return fallbackAnswer();
        }
        try {
            String resultText = bResult == null ? "{}" : bResult.toString();
            String answer = chatClient.prompt()
                    .system("You are a helpful assistant. Summarize the order result in one clear sentence for the user.")
                    .user("Order result: " + resultText + "\nCompose a one-sentence summary.")
                    .options(GoogleGenAiChatOptions.builder().temperature(0.0))
                    .call()
                    .content();
            if (answer == null || answer.isBlank()) {
                return fallbackAnswer();
            }
            String trimmed = answer.trim();
            return trimmed.length() <= 200 ? trimmed : trimmed.substring(0, 200).trim();
        } catch (Exception exception) {
            log.warn("Agent answer composition failed; using fallback: {}", exception.getMessage());
            return fallbackAnswer();
        }
    }

    private String fallbackAnswer() {
        return "Order processed successfully.";
    }
}

