package com.adapteraspring.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "transport", havingValue = "mcp")
public class ToolCatalogStartup implements ApplicationRunner {
    private final ToolCatalog toolCatalog;

    public ToolCatalogStartup(ToolCatalog toolCatalog) {
        this.toolCatalog = toolCatalog;
    }

    @Override
    public void run(ApplicationArguments args) {
        toolCatalog.getTools();
    }
}
