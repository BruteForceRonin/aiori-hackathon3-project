package com.adapteraspring.dto;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

public record AskResponse(
        @JsonProperty("status") String status,
        @JsonProperty("answer") String answer,
        @JsonProperty("facts") JsonNode facts,
        @JsonProperty("code") String code,
        @JsonProperty("message") String message
) {
    public static AskResponse error(String code, String message) {
        return new AskResponse("ERROR", null, null, code, message);
    }
}
