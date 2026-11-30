package com.adapteraspring.planner;

import com.adapteraspring.config.ToolCatalog;
import com.adapteraspring.exception.PlanningException;
import com.adapteraspring.validation.PayloadValidator;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class DecisionGate {
    private final ToolCatalog toolCatalog;
    private final PayloadValidator payloadValidator;

    public DecisionGate(ToolCatalog toolCatalog, PayloadValidator payloadValidator) {
        this.toolCatalog = toolCatalog;
        this.payloadValidator = payloadValidator;
    }

    public JsonNode validate(String toolName, JsonNode arguments) {
        if (toolName == null || toolName.isBlank()) {
            throw new PlanningException("Planner returned no tool name");
        }
        if (!toolCatalog.hasTool(toolName)) {
            throw new PlanningException("Planner selected unknown tool: " + toolName);
        }
        if (!"execute_request".equals(toolName)) {
            throw new PlanningException("Tool is not allowed for a write task: " + toolName);
        }
        if (arguments == null || !arguments.isObject()) {
            throw new PlanningException("Planner returned invalid arguments");
        }

        payloadValidator.validate(arguments);
        return arguments;
    }
}
