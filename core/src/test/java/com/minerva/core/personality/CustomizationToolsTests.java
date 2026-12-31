package com.minerva.core.personality;

import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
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

        assertEquals("Updated Minerva's appearance, speaking style, and voice: rose palette, compact layout, "
                + "mono typography, playful speaking style, voice_en_uk voice.", result);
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

    @ParameterizedTest
    @ValueSource(strings = {"gothic", "cyberpunk", "futuristic", "occult", "grimdark", "dark"})
    void allowsAssistantToApplyNewColourPalettes(String palette) throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var tools = new CustomizationTools(store);

        tools.customize(palette, "comfortable", "system", "warm");

        assertEquals(palette, store.load().palette());
    }
}
