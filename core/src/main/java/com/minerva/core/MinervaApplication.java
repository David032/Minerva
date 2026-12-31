package com.minerva.core;

import com.minerva.utils.FileManager;
import com.minerva.utils.OllamaConnector;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.util.Objects;

import static java.lang.IO.*;

@SpringBootApplication(scanBasePackages = {
        "com.minerva.core", "com.minerva.api", "com.minerva.skills",
        "com.minerva.tools", "com.minerva.discord", "com.minerva.devices", "com.minerva.voice"
})
@EnableScheduling
public class MinervaApplication {

    static void main(String[] args) {
        var app = SpringApplication.run(MinervaApplication.class, args);
        var env = Objects.requireNonNull(app).getEnvironment();

        OllamaConnector.getInstance(env.getProperty("spring.ai.ollama.base-url"))
                .connectToOllama(env.getProperty("spring.ai.ollama.base-url"), env.getProperty("ollama.required-model"));

        if (Objects.equals(System.getenv("TERMINAL_INPUT"), "true")){
            while (true) {
                print("> ");
                var line = readln();
                println();
                print(ConversationManager.sendMessage(line));
                println();
            }
        }

    }

    @Bean
    FileManager fileManager() {
        return FileManager.getInstance();
    }

    @Bean
    Clock reminderClock() {
        return Clock.systemUTC();
    }

    @Bean
    HeartbeatAssistant heartbeatAssistant() {
        return ConversationManager::sendHeartbeat;
    }
}
