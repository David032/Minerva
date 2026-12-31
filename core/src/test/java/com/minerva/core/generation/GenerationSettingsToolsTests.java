package com.minerva.core.generation;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.tool.annotation.Tool;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class GenerationSettingsToolsTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void companionCanAdjustOneValueAndPreserveTheOther() throws IOException {
        GenerationSettingsStore store = new GenerationSettingsStore(temporaryDirectory.resolve("settings.json"));
        GenerationSettingsTools tools = new GenerationSettingsTools(store);

        String result = tools.adjustGenerationSettings(null, 0.61);

        assertEquals(new GenerationSettingsStore.Settings(80, 0.61), store.load());
        assertTrue(result.contains("top-k 80"));
        assertTrue(result.contains("top-p 0.61"));
        assertTrue(result.contains("foreground and heartbeat"));
    }

    @Test
    void rejectsInvalidAssistantAdjustments() throws IOException {
        GenerationSettingsTools tools = new GenerationSettingsTools(
                new GenerationSettingsStore(temporaryDirectory.resolve("settings.json")));

        assertThrows(IllegalArgumentException.class, () -> tools.adjustGenerationSettings(0, null));
    }

    @Test
    void toolDescriptionExplainsEffectsScopeAndReversion() throws NoSuchMethodException {
        Tool tool = GenerationSettingsTools.class
                .getMethod("adjustGenerationSettings", Integer.class, Double.class)
                .getAnnotation(Tool.class);
        String description = tool.description();

        assertTrue(description.contains("Lower values narrow token choices"));
        assertTrue(description.contains("higher values permit more variety and unpredictability"));
        assertTrue(description.contains("tendencies, not guarantees"));
        assertTrue(description.contains("future foreground and heartbeat responses"));
        assertTrue(description.contains("generation settings UI"));
    }
}
