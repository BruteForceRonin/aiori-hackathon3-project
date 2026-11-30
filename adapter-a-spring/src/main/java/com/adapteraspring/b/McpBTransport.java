package com.adapteraspring.b;

import com.adapteraspring.config.BProperties;
import com.adapteraspring.config.ToolCatalog;
import com.adapteraspring.config.ToolCatalog.ToolCatalogException;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Map;



@Component
@ConditionalOnProperty(name = "transport", havingValue = "mcp")
public class McpBTransport implements BTransport{
    private final BProperties properties;
    private final ToolCatalog toolCatalog;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public McpBTransport(BProperties properties, ToolCatalog toolCatalog) {
        this.properties = properties;
        this.toolCatalog = toolCatalog;
    }

    @Override
    public BResponse send(BRequest request, String faultHeader) throws BTransientException, BRejectedException {
        try {
            if (!toolCatalog.hasTool("execute_request")) {
                throw new BTransientException("MCP server does not expose execute_request");
            }
        } catch (ToolCatalogException exception) {
            throw new BTransientException("Failed to discover MCP tools", exception);
        }

        McpSyncClient client = null;
        try{
            McpClientTransport transport = HttpClientStreamableHttpTransport.builder(properties.getBaseUrl()).endpoint("/mcp/").build();
            client = McpClient.sync(transport).requestTimeout(Duration.ofMillis(properties.getReadTimeoutMs())).build();
            client.initialize();

            Map<String, Object> payload = mapper.convertValue(request.payload(), Map.class);
            McpSchema.CallToolResult result = client.callTool(McpSchema.CallToolRequest.builder("execute_request").arguments(Map.of
                    ("dialog_id", request.dialogId(),
                            "task_id", request.taskId(),
                            "request_id", request.requestId(),
                            "payload", request.payload())).build());
            String text = firstText(result);
            if(Boolean.TRUE.equals(result.isError())){
                int code = text.contains("payload_mismatch") ? 409 : 422;
                throw new BRejectedException(code, excerpt(text));
            }
            JsonNode json = result.structuredContent() != null
                    ?mapper.valueToTree(result.structuredContent())
                    :mapper.readTree(text);
            if(!json.isObject() || !json.hasNonNull("status"))
            {
                throw new BTransientException("B returned an unparseable MCP result");
            }
            return new BResponse(json.path("dialog_id").textValue(), json.path("task_id").textValue(),
                    json.path("request_id").textValue(), json.path("status").textValue(),
                    json.get("result"), json.path("duplicate").asBoolean(false),
                    json.path("message").isNull() ? null : json.path("message").textValue());
            }catch (BRejectedException | BTransientException exception)
        {
            throw exception;
        }catch (Exception exception)
        {
            throw new BTransientException("B MCP transport failure", exception);

        }
        finally {
            if (client != null)
            {
                try {
                    client.closeGracefully();

                }
                catch (Exception ignored)
                {

                }
            }
        }
    }

    private String firstText(McpSchema.CallToolResult result) {
       if (result.content() != null && !result.content().isEmpty() && result.content().get(0) instanceof McpSchema.TextContent t){
           return t.text();
       }
          return "";
    }
    private static String excerpt(String body) {
        return body.length() <= 300 ? body : body.substring(0, 300);
    }
    }

