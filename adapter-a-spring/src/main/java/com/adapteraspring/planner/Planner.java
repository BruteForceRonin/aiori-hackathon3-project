package com.adapteraspring.planner;

import tools.jackson.databind.JsonNode;

public interface Planner {
    JsonNode plan(JsonNode payload);

    default PlannedTask planTask(JsonNode payload) {
        return new PlannedTask(plan(payload), null);
    }

    record PlannedTask(JsonNode payload, String selectedTool) {}
}
