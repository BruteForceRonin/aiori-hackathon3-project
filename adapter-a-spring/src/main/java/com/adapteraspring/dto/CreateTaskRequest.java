package com.adapteraspring.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

public record CreateTaskRequest(
        @JsonProperty("payload") JsonNode payload,
        @JsonProperty("instruction") String instruction
) {
    public JsonNode input() {
        if (payload != null) {
            return payload;
        }
        if (instruction != null && !instruction.isBlank()) {
            JsonMapper mapper = JsonMapper.builder().build();
            ObjectNode input = mapper.createObjectNode();
            input.put("instruction", instruction);
            return input;
        }
        throw new com.adapteraspring.exception.InvalidPayloadException(
                "request payload is required");
    }
}
