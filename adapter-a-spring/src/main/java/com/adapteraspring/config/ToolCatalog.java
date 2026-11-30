package com.adapteraspring.config;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Component
public class ToolCatalog {
    private static final Logger log = LoggerFactory.getLogger(ToolCatalog.class);

    private final BProperties properties;

    private volatile List<ToolInfo> cachedTools;
    private final Object lock = new Object();

    public ToolCatalog(BProperties properties) {
        this.properties = properties;
    }

    public List<ToolInfo> getTools() {
        List<ToolInfo> tools = cachedTools;
        if (tools != null) {
            return tools;
        }

        synchronized (lock) {
            if (cachedTools != null) {
                return cachedTools;
            }
            cachedTools = loadTools();
            return cachedTools;
        }
    }

    private List<ToolInfo> loadTools() {
        McpSyncClient client = null;
        try {
            McpClientTransport transport = HttpClientStreamableHttpTransport
                    .builder(properties.getBaseUrl())
                    .endpoint("/mcp/")
                    .build();
            client = McpClient.sync(transport)
                    .requestTimeout(Duration.ofMillis(properties.getReadTimeoutMs()))
                    .build();
            client.initialize();

            List<ToolInfo> loaded = new ArrayList<>();
            McpSchema.ListToolsResult result = client.listTools();
            for (McpSchema.Tool tool : result.tools()) {
                loaded.add(new ToolInfo(tool.name()));
            }

            List<ToolInfo> immutableTools = List.copyOf(loaded);
            List<String> toolNames = immutableTools.stream()
                    .map(ToolInfo::name)
                    .toList();
            log.info("Loaded MCP tools: {}", toolNames);

            return immutableTools;
        } catch (ToolCatalogException e) {
            throw e;
        } catch (Exception e) {
            throw new ToolCatalogException(
                    "Failed to load tools from MCP server at " + properties.getBaseUrl(), e);
        } finally {
            if (client != null) {
                try {
                    client.closeGracefully();
                } catch (Exception e) {
                    log.warn("Failed to close McpClient cleanly", e);
                }
            }
        }
    }

    public boolean hasTool(String name) {
        if (name == null) {
            return false;
        }
        return getTools().stream().anyMatch(t -> t.name().equals(name));
    }

    public record ToolInfo(String name) {}

    public static class ToolCatalogException extends RuntimeException {
        public ToolCatalogException(String message) {
            super(message);
        }

        public ToolCatalogException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
