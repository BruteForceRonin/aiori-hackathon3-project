package com.adapteraspring.planner;


import com.adapteraspring.exception.InvalidPayloadException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;




public class LlmPlanner implements Planner{
    private static final Logger logger = LoggerFactory.getLogger(LlmPlanner.class);
    private static final String System_Prompt = """
            You are an order extraction agent.
            Extract the order details from the user's instruction.
            You must output ONLY a valid JSON object in this exact structure:
            {"action":"record_order","parameters":{"item":"<name>","quantity":<integer between 1 and 1000>}}
            Do not include markdown code blocks, backticks, or any extra text.
            """;

    private final ChatClient chatClient;
    private final JsonMapper jsonMapper;

    public LlmPlanner(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
        this.jsonMapper = JsonMapper.builder().build();
    }
    @Override
    public JsonNode plan(JsonNode payload) {
        if (payload != null && payload.has("action")) {
            return payload;
        }
        String instruction = extractInstruction(payload);
        logger.info("Llmplanner invoked with instructions '{}' ", instruction);

        try{
            String reply = chatClient.prompt().system(System_Prompt).user(instruction).call().content();

            String cleaned = cleanJson(reply);

            return jsonMapper.readTree(cleaned);
        } catch (Exception e) {
            logger.error("Llm failed to plan instruction: '{}' ", e.getMessage());
            throw new InvalidPayloadException("Planner failed: " + e.getMessage());
        }



    }
        private String extractInstruction (JsonNode payload){
            if (payload == null) {
                throw new InvalidPayloadException("payload cannot be null");
            }
            if (payload.has("instruction")) {
                return payload.get("instruction").asText();
            }
            if (payload.isTextual()) {
                return payload.asText();
            }
            throw new InvalidPayloadException("payload must contain 'action' or 'instruction'");
        }

        private String cleanJson (String text)
        {
            if (text == null) return "";
            String trimmed = text.trim();
            if (trimmed.startsWith("```json")) {
                trimmed = trimmed.substring(7);
            } else if (trimmed.startsWith("```")) {
                trimmed = trimmed.substring(3);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
            return trimmed.trim();
        }
    
}
