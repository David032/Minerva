package com.minerva.core.generation;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.ollama.api.OllamaChatOptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class GenerationSettingsStoreTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void returnsOllamaDefaultsWhenSettingsAreMissingOrFieldsAreMissing() throws IOException {
        Path path = temporaryDirectory.resolve("generation-settings.json");
        GenerationSettingsStore store = new GenerationSettingsStore(path);

        assertEquals(GenerationSettingsStore.Settings.defaults(), store.load());

        Files.writeString(path, "{\"topK\":42}");
        assertEquals(new GenerationSettingsStore.Settings(42, GenerationSettingsStore.DEFAULT_TOP_P), store.load());
    }

    @Test
    void persistsPartialUpdatesAndLoadsThemAfterRestart() throws IOException {
        Path path = temporaryDirectory.resolve("generation-settings.json");
        GenerationSettingsStore store = new GenerationSettingsStore(path);

        assertEquals(new GenerationSettingsStore.Settings(64, 0.95), store.update(64, null));
        assertEquals(new GenerationSettingsStore.Settings(64, 0.72), store.update(null, 0.72));
        assertEquals(new GenerationSettingsStore.Settings(64, 0.72), new GenerationSettingsStore(path).load());
    }

    @Test
    void validatesBothRangesWithoutChangingSavedSettings() throws IOException {
        GenerationSettingsStore store = new GenerationSettingsStore(temporaryDirectory.resolve("generation-settings.json"));
        store.update(80, 0.95);

        assertThrows(IllegalArgumentException.class, () -> store.update(0, null));
        assertThrows(IllegalArgumentException.class, () -> store.update(1_001, null));
        assertThrows(IllegalArgumentException.class, () -> store.update(null, -0.01));
        assertThrows(IllegalArgumentException.class, () -> store.update(null, 1.01));
        assertThrows(IllegalArgumentException.class, () -> store.update(null, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> store.update(null, null));
        assertEquals(GenerationSettingsStore.Settings.defaults(), store.load());
    }

    @Test
    void acceptsInclusiveSamplingBoundaries() throws IOException {
        GenerationSettingsStore store = new GenerationSettingsStore(temporaryDirectory.resolve("generation-settings.json"));

        assertEquals(new GenerationSettingsStore.Settings(1, 0), store.update(1, 0.0));
        assertEquals(new GenerationSettingsStore.Settings(1_000, 1), store.update(1_000, 1.0));
    }

    @Test
    void rejectsInvalidPersistedValuesInsteadOfApplyingThem() throws IOException {
        Path path = temporaryDirectory.resolve("generation-settings.json");
        Files.writeString(path, "{\"topK\":80,\"topP\":2}");

        assertThrows(IOException.class, () -> new GenerationSettingsStore(path).load());
    }

    @Test
    void buildsFreshRequestOptionsFromTheLatestSavedValues() throws IOException {
        GenerationSettingsStore store = new GenerationSettingsStore(temporaryDirectory.resolve("generation-settings.json"));
        OllamaChatOptions base = OllamaChatOptions.builder()
                .model("gemma4:e2b")
                .temperature(0.4)
                .topK(80)
                .topP(0.95)
                .build();
        OllamaChatOptions defaults = base.mutate().combineWith(store.optionsForNextRequest()).build();

        store.update(24, 0.4);
        OllamaChatOptions updated = base.mutate().combineWith(store.optionsForNextRequest()).build();

        assertEquals("gemma4:e2b", updated.getModel());
        assertEquals(0.4, updated.getTemperature());
        assertEquals(80, defaults.getTopK());
        assertEquals(0.95, defaults.getTopP());
        assertEquals(24, updated.getTopK());
        assertEquals(0.4, updated.getTopP());
    }
}
