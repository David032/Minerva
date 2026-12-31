package com.minerva.core.memory;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class MemoryRecordPromptTests {
    @Test
    void explainsTheThreeKindsAndSeparatesTheWorkedFilmExample() throws IOException {
        String prompt = readResource("/prompts/AUTO_MEMORY_TOOLS_SYSTEM_PROMPT.md");

        assertTrue(prompt.contains("recordKnowledge"));
        assertTrue(prompt.contains("recordUserMemory"));
        assertTrue(prompt.contains("recordMinervaOpinion"));
        assertTrue(prompt.contains("knowledge"));
        assertTrue(prompt.contains("user_memory"));
        assertTrue(prompt.contains("minerva_opinion"));
        assertTrue(prompt.contains("Never combine the user's experience, the user's opinion, sourced facts, and Minerva's assessment into one memory."));
        assertFalse(prompt.contains("Rewatching the TV show Legion"));
    }

    @Test
    void heartbeatReviewsMinervaOpinionsAsRevisableAssessments() throws IOException {
        String heartbeat = readResource("/heartbeat/default-heartbeat.md");

        assertTrue(heartbeat.contains("current Minerva opinions"));
        assertTrue(heartbeat.contains("Treat prior opinions as revisable assessments, not facts."));
    }

    private String readResource(String path) throws IOException {
        try (InputStream input = getClass().getResourceAsStream(path)) {
            assertTrue(input != null);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            input.transferTo(bytes);
            return bytes.toString(StandardCharsets.UTF_8);
        }
    }
}
