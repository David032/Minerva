package com.minerva.core;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class HeartbeatInstructionsTests {
    @Test
    void forbidsInventedUrlsAndFallsBackWhenNoVerifiedSourceExists() throws IOException {
        String instructions = readInstructions();
        int imageStart = instructions.indexOf("1. **Interest image refresh:**");
        int nextActivityStart = instructions.indexOf("\n2. **RSS review:**", imageStart);
        int safetyStart = instructions.indexOf("Safety and noise rules:");
        assertTrue(imageStart >= 0);
        assertTrue(nextActivityStart > imageStart);
        assertTrue(safetyStart > nextActivityStart);
        String imageActivity = instructions.substring(imageStart, nextActivityStart);
        String safetyRules = instructions.substring(safetyStart);

        assertTrue(imageActivity.contains("searchImages"));
        assertTrue(imageActivity.contains("public HTTP(S) image URL exactly as returned by that tool"));
        assertFalse(imageActivity.contains("example.com"));
        assertFalse(imageActivity.contains("placeholder"));
        assertFalse(imageActivity.contains("invent"));
        assertFalse(imageActivity.contains("unverified"));
        assertTrue(safetyRules.contains("Never invent, guess, modify, or use placeholder URLs, example.com URLs"));
        assertTrue(safetyRules.contains("other unverified or non-real URLs"));
        assertTrue(safetyRules.contains("exactly as provided by successful tool results or saved sources"));
        assertTrue(safetyRules.contains("skip it and choose a different activity"));
    }

    @Test
    void doesNotClaimUnchangedAppearanceSettingsWereUpdated() throws IOException {
        String instructions = readInstructions();

        assertTrue(instructions.contains("Do not describe the current settings as updated"));
        assertTrue(instructions.contains("If no change is justified or the tool is unavailable, choose a different activity"));
    }

    private static String readInstructions() throws IOException {
        try (var stream = HeartbeatInstructionsTests.class.getResourceAsStream(
                "/heartbeat/default-heartbeat.md")) {
            if (stream == null) {
                throw new IOException("Heartbeat instructions resource is missing.");
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
