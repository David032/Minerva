package com.minerva.core;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import java.io.IOException;
import java.util.List;
import java.util.Properties;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for heartbeat request diagnostics and missing-tool handling.
 */
@Tag("Unit")
class HeartbeatRobustnessTests {
    @Test
    void missingToolReturnsExplanatoryResultInsteadOfThrowing() {
        ToolCallbackResolver resolver = MissingToolFallbackResolver.withFallback(name -> null);

        ToolCallback callback = resolver.resolve("WebSearch");

        assertEquals("WebSearch", callback.getToolDefinition().name());
        assertTrue(callback.call("{}").contains("not available"));
    }

    @Test
    void toolCallingManagerReturnsExplanatoryResultForMissingToolWhenFallbackEnabled() {
        var manager = DefaultToolCallingManager.builder()
                .toolCallbackResolver(MissingToolFallbackResolver.withFallback(name -> null))
                .resolutionFallbackEnabled(true)
                .build();
        var companion = AssistantMessage.builder()
                .toolCalls(List.of(new AssistantMessage.ToolCall("1", "function", "MemoryView", "{}")))
                .build();
        var response = new ChatResponse(List.of(new Generation(companion)));

        var result = manager.executeToolCalls(new Prompt("hello", ToolCallingChatOptions.builder().build()), response);

        var toolResponse = (ToolResponseMessage) result.conversationHistory().getLast();
        String responseData = toolResponse.getResponses().getFirst().responseData();
        assertTrue(responseData.startsWith("Error:"));
        assertTrue(responseData.contains("not available"));
        assertFalse(responseData.contains("completed"));
    }

    @Test
    void applicationEnablesToolResolutionFallback() throws IOException {
        var properties = new Properties();
        try (var in = getClass().getResourceAsStream("/application.properties")) {
            properties.load(in);
        }

        assertEquals("true", properties.getProperty("spring.ai.tools.resolution.fallback.enabled"));
    }

    @Test
    void knownToolIsStillResolvedByDelegate() {
        ToolCallback known = MissingToolFallbackResolver.unavailable("Known");

        assertSame(known, MissingToolFallbackResolver.withFallback(name -> known).resolve("Known"));
    }

    @Test
    void requestSizeSummaryReportsBreakdown() {
        String summary = ConversationManager.requestSizeSummary("abcd", "efgh", 3, 8);

        assertEquals("systemChars=4 userChars=4 historyMessages=0 tools=3 toolSchemaChars=8 approxTokens=4", summary);
    }

    @Test
    void loggingCallbacksAreOrderedByName() {
        ToolCallback[] callbacks = ConversationManager.loggingCallbacks(new Object[] {
                MissingToolFallbackResolver.unavailable("b"), MissingToolFallbackResolver.unavailable("a")});

        assertEquals("a", callbacks[0].getToolDefinition().name());
        assertEquals("b", callbacks[1].getToolDefinition().name());
    }
}
