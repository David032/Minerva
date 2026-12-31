package com.minerva.api;

import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("Unit")
class CustomizationControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exposesSavedVoiceAndSimpleVoiceChoices() throws IOException {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        store.saveSettings("ocean", "wide", "serif", "formal", "english_voice");
        var voiceService = mock(VoiceService.class);
        var choices = new VoiceService.VoiceChoices(List.of("english_voice"), List.of("downloadable_voice"));
        when(voiceService.getVoiceChoices()).thenReturn(choices);
        var controller = new CustomizationController(store, voiceService);

        assertEquals("english_voice", controller.settings().voice());
        assertEquals(choices, controller.voices());
    }
}
