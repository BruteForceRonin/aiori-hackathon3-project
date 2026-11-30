package com.adapteraspring.planner;

import com.adapteraspring.config.ToolCatalog;
import com.adapteraspring.exception.PlanningException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class AgentPlanner implements Planner {
    private static final Logger log = LoggerFactory.getLogger(AgentPlanner.class);
    private static final String SYSTEM_PROMPT = """
            Choose exactly one tool to satisfy the instruction.
            Return ONLY valid JSON with this structure:
            {"tool":"execute_request","arguments":{"action":"record_order","parameters":{"item":"<item>","quantity":<1-1000>}}}
            Do not include markdown, explanations, or extra keys.
            """;

    private final ChatClient chatClient;
    private final ToolCatalog toolCatalog;
    private final DecisionGate decisionGate;
    private final JsonMapper jsonMapper;

    public AgentPlanner(ChatClient.Builder chatClientBuilder,
                        ToolCatalog toolCatalog,
                        DecisionGate decisionGate) {
        this.chatClient = chatClientBuilder.build();
        this.toolCatalog = toolCatalog;
        this.decisionGate = decisionGate;
        this.jsonMapper = JsonMapper.builder().build();
    }

    @Override
    public JsonNode plan(JsonNode payload) {
        return planTask(payload).payload();
    }

    @Override
    public PlannedTask planTask(JsonNode payload) {
        if (payload != null && payload.has("action")) {
            return new PlannedTask(payload, null);
        }
        if (payload == null || !payload.has("instruction")
                || !payload.get("instruction").isTextual()
                || payload.get("instruction").textValue().isBlank()) {
            throw new PlanningException("payload must contain an instruction");
        }

        String instruction = payload.get("instruction").textValue();
        String toolNames = toolCatalog.getTools().stream()
                .map(ToolCatalog.ToolInfo::name)
                .toList()
                .toString();
        log.info("AgentPlanner planning instruction with tools {}", toolNames);

        try {
            String reply = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user("Available tools: " + toolNames + "\nInstruction: " + instruction)
                    .options(GoogleGenAiChatOptions.builder()
                            .temperature(0.0)
                            .responseMimeType("application/json")
                    )
                    .call()
                    .content();

            JsonNode decision = jsonMapper.readTree(cleanJson(reply));
            if (!decision.isObject()) {
                throw new PlanningException("Planner returned a non-object response");
            }
            String tool = decision.path("tool").textValue();
            JsonNode arguments = decisionGate.validate(tool, decision.get("arguments"));
            return new PlannedTask(arguments, tool);
        } catch (PlanningException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new PlanningException("Agent planner failed: " + exception.getMessage(), exception);
        }
    }

    private String cleanJson(String text) {
        if (text == null) {
            throw new PlanningException("Planner returned an empty response");
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.substring("```json".length());
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.substring(3);
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        return trimmed.trim();
    }
}
