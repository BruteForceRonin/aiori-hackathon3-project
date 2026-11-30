package com.adapteraspring.planner;

import com.adapteraspring.config.ToolCatalog;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PlannerConfiguration {
    @Bean
    Planner planner(@Value("${planner.mode:passthrough}") String mode,
                    ObjectProvider<ChatClient.Builder> chatClientBuilderProvider,
                    ObjectProvider<ToolCatalog> toolCatalogProvider,
                    ObjectProvider<DecisionGate> decisionGateProvider) {


        if (mode.equalsIgnoreCase("llm")) {
            ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
            if (builder == null){
                throw new IllegalStateException("planner.mode = llm requested, but ChatClient.Builder is not available");
            }
            return new LlmPlanner(builder);
        } else if (mode.equalsIgnoreCase("passthrough")) {
            return new PassthroughPlanner();
        } else if (mode.equalsIgnoreCase("agentic")) {
            ChatClient.Builder builder = chatClientBuilderProvider.getIfAvailable();
            ToolCatalog toolCatalog = toolCatalogProvider.getIfAvailable();
            DecisionGate decisionGate = decisionGateProvider.getIfAvailable();
            if (builder == null) {
                throw new IllegalStateException("planner.mode = agentic requested, but ChatClient.Builder is not available");
            }
            if (toolCatalog == null || decisionGate == null) {
                throw new IllegalStateException("planner.mode = agentic requested, but MCP ToolCatalog is not available");
            }
            return new AgentPlanner(builder, toolCatalog, decisionGate);
        } else {
            throw new IllegalStateException("Unsupported planner.mode: " + mode
                    + ". Only passthrough is supported.");
        }
    }
}
