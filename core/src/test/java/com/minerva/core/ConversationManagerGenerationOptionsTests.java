package com.minerva.core;

import com.minerva.core.generation.GenerationSettingsStore;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.api.OllamaChatOptions;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class ConversationManagerGenerationOptionsTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesLatestValuesToForegroundAndHeartbeatPromptSpecs() throws IOException {
        var store = new GenerationSettingsStore(temporaryDirectory.resolve("settings.json"));
        store.update(32, 0.4);
        var foregroundClient = mock(ChatClient.class);
        var heartbeatClient = mock(ChatClient.class);
        var foregroundPrompt = mock(ChatClient.ChatClientRequestSpec.class);
        var heartbeatPrompt = mock(ChatClient.ChatClientRequestSpec.class);
        when(foregroundClient.prompt()).thenReturn(foregroundPrompt);
        when(heartbeatClient.prompt()).thenReturn(heartbeatPrompt);
        when(foregroundPrompt.options(any(OllamaChatOptions.Builder.class))).thenReturn(foregroundPrompt);
        when(heartbeatPrompt.options(any(OllamaChatOptions.Builder.class))).thenReturn(heartbeatPrompt);

        assertEquals(foregroundPrompt, ConversationManager.generationPrompt(foregroundClient, store));
        assertEquals(heartbeatPrompt, ConversationManager.generationPrompt(heartbeatClient, store));

        var foregroundOptions = capturedOptions(foregroundPrompt);
        var heartbeatOptions = capturedOptions(heartbeatPrompt);
        assertEquals(32, foregroundOptions.getTopK());
        assertEquals(0.4, foregroundOptions.getTopP());
        assertEquals(32, heartbeatOptions.getTopK());
        assertEquals(0.4, heartbeatOptions.getTopP());
    }

    private static OllamaChatOptions capturedOptions(ChatClient.ChatClientRequestSpec prompt) {
        var captor = org.mockito.ArgumentCaptor.forClass(OllamaChatOptions.Builder.class);
        verify(prompt).options(captor.capture());
        return captor.getValue().build();
    }
}
