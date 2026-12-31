package com.minerva.api;

import com.minerva.core.personality.CustomizationStore;
import com.minerva.core.personality.CustomizationTools;
import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("Unit")
class CustomizationControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void servesSavedAppearanceSettingsToTheUi() throws Exception {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        new CustomizationTools(store).customize("rose", "wide", "serif", "formal");
        var mockMvc = MockMvcBuilders.standaloneSetup(new CustomizationController(store, mock(VoiceService.class)))
                .build();

        mockMvc.perform(get("/api/customization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.palette").value("rose"))
                .andExpect(jsonPath("$.layout").value("wide"))
                .andExpect(jsonPath("$.typography").value("serif"))
                .andExpect(jsonPath("$.proactiveMessagingEnabled").value(false));
    }

    @Test
    void savesProactiveMessagingPreferenceImmediately() throws Exception {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        var mockMvc = MockMvcBuilders.standaloneSetup(new CustomizationController(store, mock(VoiceService.class)))
                .build();

        mockMvc.perform(post("/api/customization/proactive-messaging")
                        .contentType("application/json")
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proactiveMessagingEnabled").value(true));
        mockMvc.perform(get("/api/customization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proactiveMessagingEnabled").value(true));
    }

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
