package com.minerva.core.personality;

import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("Unit")
class CustomizationToolsTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesSupportedAssistantSettings() throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var tools = new CustomizationTools(store);

        String result = tools.customize("rose", "compact", "mono", "playful", "voice_en_uk");

        assertEquals("Saved appearance settings available to the UI: rose palette, compact layout, mono typography. "
                + "Saved speaking style: playful. Saved voice: voice_en_uk.", result);
        assertEquals("rose", store.load().palette());
        assertEquals("voice_en_uk", store.load().voice());
    }

    @Test
    void keepsCurrentValuesForOmittedSettings() throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var tools = new CustomizationTools(store);
        tools.customize("rose", "compact", "mono", "playful");

        tools.customize("gothic", null, "", null);

        var saved = store.load();
        assertEquals("gothic", saved.palette());
        assertEquals("compact", saved.layout());
        assertEquals("mono", saved.typography());
        assertEquals("playful", saved.speakingStyle());
    }

    @Test
    void doesNotClaimAnUpdateWhenSettingsAlreadyMatch() throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var tools = new CustomizationTools(store);
        tools.customize("rose", "compact", "mono", "playful");

        String result = tools.customize(" ROSE ", "compact", "mono", "playful");

        assertEquals("No customization changes were made; the requested settings already match the saved values.",
                result);
        assertEquals("rose", store.load().palette());
    }

    @Test
    void rejectsUnsupportedAssistantSettings() {
        var tools = new CustomizationTools(new CustomizationStore(temporaryDirectory.resolve("customization.json")));

        assertThrows(IllegalArgumentException.class,
                () -> tools.customize("custom-css", "wide", "system", "warm"));
    }

    @Test
    void rejectsVoiceIdsNotAdvertisedBySimpleVoice() throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var voiceService = mock(VoiceService.class);
        when(voiceService.supportsVoice("unknown_voice")).thenReturn(false);
        var tools = new CustomizationTools(store, voiceService);

        assertThrows(IllegalArgumentException.class,
                () -> tools.customize(null, null, null, null, "unknown_voice"));
        assertEquals(CustomizationStore.DEFAULT_VOICE, store.load().voice());
    }

    @Test
    void doesNotReportChangesWhenSavedSettingsCannotBeRead() throws IOException {
        Path settingsPath = temporaryDirectory.resolve("customization.json");
        Files.createDirectory(settingsPath);
        var tools = new CustomizationTools(new CustomizationStore(settingsPath));

        assertThrows(IOException.class, () -> tools.customize("rose", null, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"gothic", "cyberpunk", "futuristic", "occult", "grimdark", "dark"})
    void allowsAssistantToApplyNewColourPalettes(String palette) throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var tools = new CustomizationTools(store);

        tools.customize(palette, "comfortable", "system", "warm");

        assertEquals(palette, store.load().palette());
    }
}
