package com.adapteraspring.planner;

import org.springframework.beans.factory.annotation.Value;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "mcp.spike.enabled", havingValue ="true")
public class McpSpikeRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(McpSpikeRunner.class);
    @Value("${b.mcp-url:http://localhost:8000}")
    private String bMcpUrl;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        log.info("Starting MCP Client handshake spike to: {} ", bMcpUrl);

        McpClientTransport transport = HttpClientStreamableHttpTransport.builder(bMcpUrl).endpoint("/mcp/").build();
        McpSyncClient syncClient = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build();
        try{
            McpSchema.InitializeResult result = syncClient.initialize();
            log.info("Handshake ok: {} ", result);
            McpSchema.ListToolsResult toolsResult = syncClient.listTools();
            McpSchema.CallToolResult callToolResult = syncClient.callTool(McpSchema.CallToolRequest.builder("ping").arguments(Map.of("message", "Hello")).build());
            log.info("PingResult: {} ",callToolResult);

            for(McpSchema.Tool tool : toolsResult.tools())
            {
                log.info("Tool: {} - {}" , tool.name(), tool.description());


            }

        } catch (Exception e) {
            log.error("Mcp spike failed for {} ", bMcpUrl, e);
            throw new RuntimeException(e);

        }
        finally {
            syncClient.closeGracefully();
        }

    }

}
