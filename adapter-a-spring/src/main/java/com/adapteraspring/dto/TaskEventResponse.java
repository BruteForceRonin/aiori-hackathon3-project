package com.adapteraspring.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TaskEventResponse(
        @JsonProperty("event_type") String eventType,
        int attempt,
        String message
) { }
