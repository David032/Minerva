package com.minerva.core;

import com.minerva.core.memory.MemoryRecordStore;
import com.minerva.core.memory.MemoryRecordTools;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("ContinuousIntegration")
class MemoryRecordToolsIntegrationTests {
    @TempDir
    Path memoriesRoot;

    @Test
    void springToolDispatcherPersistsAUserMemoryWithItsProvenance() throws Exception {
        MemoryRecordStore store = new MemoryRecordStore(memoriesRoot);
        MemoryRecordTools tools = new MemoryRecordTools(store);
        var callbacks = ConversationManager.loggingCallbacks(new Object[]{tools});
        var prompt = new Prompt("Remember what the user said.",
                ToolCallingChatOptions.builder().toolCallbacks(callbacks).build());
        var response = new ChatResponse(List.of(new Generation(AssistantMessage.builder().toolCalls(List.of(
                new AssistantMessage.ToolCall("memory-1", "function", "recordUserMemory",
                        "{\"subject\":\"Arrival\",\"claim\":\"The user watched Arrival.\","
                                + "\"origin\":\"explicit\",\"eventAt\":\"\"}"))).build())));

        ToolCallingManager.builder().build().executeToolCalls(prompt, response);

        var saved = store.search("Arrival");
        assertEquals(1, saved.size());
        assertEquals("user", saved.getFirst().attribution());
        assertEquals("The user watched Arrival.", saved.getFirst().claim());
    }
}
