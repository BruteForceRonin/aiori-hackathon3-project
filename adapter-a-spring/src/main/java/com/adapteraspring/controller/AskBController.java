package com.adapteraspring.controller;

import com.adapteraspring.dto.AskRequest;
import com.adapteraspring.dto.AskResponse;
import com.adapteraspring.service.AskBService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/dialogs")
public class AskBController {

    private final AskBService askBService;

    public AskBController(AskBService askBService) {
        this.askBService = askBService;
    }

    @PostMapping("/{dialogId}/ask")
    public AskResponse ask(
            @PathVariable String dialogId,
            @RequestBody AskRequest request) {
        try {
            java.util.UUID.fromString(dialogId);
        } catch (Exception exception) {
            return AskResponse.error("INVALID_QUESTION", "Dialog ID must be a UUID");
        }
        return askBService.ask(dialogId, request == null ? null : request.question());
    }
}
