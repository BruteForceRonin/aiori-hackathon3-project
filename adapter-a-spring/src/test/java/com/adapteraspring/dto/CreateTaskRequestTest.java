package com.adapteraspring.dto;

import com.adapteraspring.exception.InvalidPayloadException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CreateTaskRequestTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void acceptsExistingPayloadForm() {
        JsonNode payload = mapper.readTree(
                "{\"action\":\"record_order\",\"parameters\":{\"item\":\"washer\",\"quantity\":3}}");

        CreateTaskRequest request = new CreateTaskRequest(payload, null);

        assertEquals(payload, request.input());
    }

    @Test
    void convertsInstructionFormToPlannerInput() {
        CreateTaskRequest request = new CreateTaskRequest(null, "order 3 washers");

        assertEquals("order 3 washers", request.input().path("instruction").textValue());
    }

    @Test
    void rejectsMissingPayloadAndInstruction() {
        CreateTaskRequest request = new CreateTaskRequest(null, null);

        assertThrows(InvalidPayloadException.class, request::input);
    }
}
