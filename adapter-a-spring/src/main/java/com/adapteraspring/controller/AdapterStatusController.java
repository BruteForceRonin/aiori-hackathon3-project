package com.adapteraspring.controller;

import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdapterStatusController {
    private final Map<String, Object> settings;

    public AdapterStatusController(
            @Value("${planner.mode:passthrough}") String plannerMode,
            @Value("${transport:rest}") String transport,
            @Value("${fault-injection:false}") boolean faultInjection) {
        settings = Map.of("planner_mode", plannerMode.toLowerCase(Locale.ROOT),
                "transport", transport.toLowerCase(Locale.ROOT),
                "fault_injection", faultInjection);
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return settings;
    }
}
