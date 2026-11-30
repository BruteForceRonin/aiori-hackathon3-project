package com.adapteraspring.service;

import com.adapteraspring.config.BProperties;
import com.adapteraspring.config.ToolCatalog;
import com.adapteraspring.dto.AskResponse;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Service
public class AskBService {
    private static final Logger log = LoggerFactory.getLogger(AskBService.class);

    private final BProperties properties;
    private final ToolCatalog toolCatalog;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public AskBService(BProperties properties, ToolCatalog toolCatalog) {
        this.properties = properties;
        this.toolCatalog = toolCatalog;
    }

    public AskResponse ask(String dialogId, String question) {
        if (question == null || question.isBlank()) {
            return AskResponse.error("INVALID_QUESTION", "Question is required");
        }
        if (question.length() > 300) {
            return AskResponse.error("INVALID_QUESTION", "Question exceeds 300 characters");
        }
        if (dialogId == null || dialogId.isBlank()) {
            return AskResponse.error("INVALID_QUESTION", "Dialog ID is required");
        }
        McpSyncClient client = null;
        try {
            if (!toolCatalog.hasTool("ask_b")) {
                return AskResponse.error("MODEL_FAILURE", "B does not expose ask_b");
            }
            McpClientTransport transport = HttpClientStreamableHttpTransport
                    .builder(properties.getBaseUrl())
                    .endpoint("/mcp/")
                    .build();
            client = McpClient.sync(transport)
                    .requestTimeout(Duration.ofMillis(properties.getAskTimeoutMs()))
                    .build();
            client.initialize();

            String requestId = UUID.randomUUID().toString();
            McpSchema.CallToolResult result = client.callTool(
                    McpSchema.CallToolRequest.builder("ask_b")
                            .arguments(Map.of(
                                    "dialog_id", dialogId,
                                    "question", question,
                                    "request_id", requestId))
                            .build());

            if (Boolean.TRUE.equals(result.isError())) {
                return AskResponse.error("MODEL_FAILURE", firstText(result));
            }

            JsonNode response = result.structuredContent() != null
                    ? mapper.valueToTree(result.structuredContent())
                    : mapper.readTree(firstText(result));
            if (!response.isObject() || !response.has("status")) {
                return AskResponse.error("MODEL_FAILURE", "B returned an invalid ask_b response");
            }

            String status = nullableText(response, "status");
            String answer = nullableText(response, "answer");
            JsonNode factsNode = response.get("facts");
            JsonNode facts = factsNode == null || factsNode.isMissingNode()
                    || factsNode.isNull() ? null : factsNode;
            String code = nullableText(response, "code");
            String message = nullableText(response, "message");
            return new AskResponse(status, answer, facts, code, message);
        } catch (Exception exception) {
            log.warn("ask_b transport failure for dialog {}", dialogId, exception);
            String detail = exception.getMessage();
            if (detail == null || detail.isBlank()) {
                detail = exception.getClass().getSimpleName();
            }
            return AskResponse.error("MODEL_FAILURE", "ask_b transport failure: " + detail);
        } finally {
            if (client != null) {
                try {
                    client.closeGracefully();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private String firstText(McpSchema.CallToolResult result) {
        if (result.content() != null && !result.content().isEmpty()
                && result.content().get(0) instanceof McpSchema.TextContent text) {
            return text.text();
        }
        return "";
    }

    private String nullableText(JsonNode response, String fieldName) {
        if (!response.has(fieldName)) {
            return null;
        }
        JsonNode field = response.get(fieldName);
        if (field == null || field.isMissingNode() || field.isNull() || !field.isTextual()) {
            return null;
        }
        return field.textValue();
    }
}
