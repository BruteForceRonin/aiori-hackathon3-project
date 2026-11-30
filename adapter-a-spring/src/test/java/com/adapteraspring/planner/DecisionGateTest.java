package com.adapteraspring.planner;

import com.adapteraspring.config.ToolCatalog;
import com.adapteraspring.exception.PlanningException;
import com.adapteraspring.validation.PayloadValidator;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DecisionGateTest {
    private final ToolCatalog toolCatalog = mock(ToolCatalog.class);
    private final PayloadValidator payloadValidator = new PayloadValidator();
    private final DecisionGate gate = new DecisionGate(toolCatalog, payloadValidator);
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void acceptsExecuteRequestPayload() {
        when(toolCatalog.hasTool("execute_request")).thenReturn(true);
        JsonNode arguments = mapper.readTree(
                "{\"action\":\"record_order\",\"parameters\":{\"item\":\"washer\",\"quantity\":3}}");

        assertSame(arguments, gate.validate("execute_request", arguments));
    }

    @Test
    void rejectsUnknownTool() {
        when(toolCatalog.hasTool("unknown")).thenReturn(false);

        assertThrows(PlanningException.class,
                () -> gate.validate("unknown", mapper.readTree("{}")));
    }
}
