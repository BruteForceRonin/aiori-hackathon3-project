package com.adapteraspring.planner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;



@Component
@ConditionalOnProperty(name = "gemini.spike.enabled", havingValue = "true")
public class GeminiSpikeRunner implements ApplicationRunner{

    private static final Logger log = LoggerFactory.getLogger(GeminiSpikeRunner.class);
    private final ChatClient chatClient;

    public GeminiSpikeRunner(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("Starting Gemini latency spike test");

        // TODO:
        // 1. Write a for-loop from 1 to 5.
        // 2. Before each call, capture start time.
        // 3. Call: chatClient.prompt().user("Ping " + i).call().content();
        // 4. Calculate duration in ms: (System.currentTimeMillis() - start).
        // 5. Log the attempt number, latency in ms, and reply text using log.info(...).
        for (int i = 0; i < 5; i++) {
            long Start = System.currentTimeMillis();
            String reply = chatClient.prompt().user("Ping" +i).call().content();
            long durationMs = System.currentTimeMillis() - Start;
            log.info("Call #{}: duration={}ms, reply={}", (i + 1), durationMs, reply);


        }
        log.info("Gemini latency spike complete.");




    }
}
