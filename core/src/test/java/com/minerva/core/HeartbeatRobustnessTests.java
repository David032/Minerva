package com.minerva.core;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
