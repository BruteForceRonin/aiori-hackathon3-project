package com.adapteraspring.service;

import com.adapteraspring.planner.AnswerComposer;

import com.adapteraspring.b.BRequest;
import com.adapteraspring.b.BResponse;
import com.adapteraspring.b.BTransport;
import com.adapteraspring.b.BTransientException;
import com.adapteraspring.config.RetryProperties;
import com.adapteraspring.dto.TaskResponse;
import com.adapteraspring.entity.DialogEvents;
import com.adapteraspring.entity.Tasks;
import com.adapteraspring.planner.Planner;
import com.adapteraspring.planner.Planner.PlannedTask;
import com.adapteraspring.repository.DialogEventRepository;
import com.adapteraspring.repository.TaskRepository;
import com.adapteraspring.validation.PayloadValidator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentDecisionPersistenceTest {
    private final JsonNode order = JsonMapper.builder().build().readTree("""
            {"action":"record_order","parameters":{"item":"washer","quantity":3}}
            """);
    private final TaskRepository tasks = mock(TaskRepository.class);
    private final DialogEventRepository events = mock(DialogEventRepository.class);
    private final TaskWriter writer = new TaskWriter(tasks, events);

    @Test
    void retriesStoredDecisionAndRecordsOneAuditEvent() throws Exception {
        Planner planner = mock(Planner.class);
        JsonNode instruction = JsonMapper.builder().build().readTree("""
                {"instruction":"Order three washers"}
                """);
        when(planner.planTask(instruction)).thenReturn(new PlannedTask(order, "execute_request"));
        when(tasks.save(any(Tasks.class))).thenAnswer(call -> call.getArgument(0));
        TaskService service = new TaskService(planner, new PayloadValidator(), writer, false);

        TaskResponse created = service.create(instruction, null);
        ArgumentCaptor<Tasks> saved = ArgumentCaptor.forClass(Tasks.class);
        verify(tasks).save(saved.capture());
        assertEquals(order, saved.getValue().getPayload());
        when(tasks.findById(created.taskId())).thenReturn(Optional.of(saved.getValue()));

        BTransport transport = mock(BTransport.class);
        BRequest expected = BRequest.of(created.dialogId(), created.taskId(), created.requestId(), order);
        when(transport.send(expected, null))
                .thenThrow(new BTransientException("response lost"))
                .thenReturn(new BResponse(expected.dialogId(), expected.taskId(), expected.requestId(),
                        "COMPLETED", order, true, null));
        AnswerComposer composer = mock(AnswerComposer.class);
        when(composer.compose(order)).thenReturn("Recorded three washers.");
        TaskDispatcher dispatcher = new TaskDispatcher(writer, service, transport, new RetryProperties(), composer);

        dispatcher.attempt(created.taskId());
        dispatcher.attempt(created.taskId());

        verify(transport, times(2)).send(expected, null);
        verify(planner).planTask(instruction);
        verify(composer).compose(order);
        assertEquals(List.of("task_created", "AGENT_DECISION", "sending",
                "transport_error", "sending", "AGENT_ANSWER", "completed"), eventTypes(7));
    }

    @Test
    void regularPayloadOnlyRecordsTaskCreation() {
        when(tasks.save(any(Tasks.class))).thenAnswer(call -> call.getArgument(0));
        TaskService service = new TaskService(payload -> payload, new PayloadValidator(), writer, false);

        service.create(order, null);

        assertEquals(List.of("task_created"), eventTypes(1));
    }

    private List<String> eventTypes(int count) {
        ArgumentCaptor<DialogEvents> saved = ArgumentCaptor.forClass(DialogEvents.class);
        verify(events, times(count)).save(saved.capture());
        return saved.getAllValues().stream()
                .map(event -> (String) ReflectionTestUtils.getField(event, "eventType"))
                .toList();
    }
}
