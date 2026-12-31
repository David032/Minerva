package com.minerva.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class DiscordProactiveCooldownsTests {
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void sharedCooldownCoversAcceptedTextAndVoiceMessages() {
        var cooldowns = new DiscordProactiveCooldowns(Duration.ofDays(7), Duration.ofHours(24));
        cooldowns.recordAcceptedAt(START, true);

        assertFalse(cooldowns.isProactiveAllowed(START.plus(Duration.ofDays(6))));
        assertTrue(cooldowns.isProactiveAllowed(START.plus(Duration.ofDays(7))));
    }

    @Test
    void voiceCooldownStartsOnlyAfterAcceptedVoiceAndExpiresAfterTwentyFourHours() {
        var cooldowns = new DiscordProactiveCooldowns(Duration.ofDays(7), Duration.ofHours(24));
        cooldowns.recordAcceptedAt(START, true);

        assertFalse(cooldowns.isVoiceNoteAllowed(START.plus(Duration.ofHours(23))));
        assertTrue(cooldowns.isVoiceNoteAllowed(START.plus(Duration.ofHours(24))));
        assertFalse(cooldowns.isProactiveAllowed(START.plus(Duration.ofHours(24))));
    }

    @Test
    void acceptedTextDoesNotStartTheVoiceCooldown() {
        var cooldowns = new DiscordProactiveCooldowns(Duration.ofDays(7), Duration.ofHours(24));
        cooldowns.recordAcceptedAt(START, false);

        assertTrue(cooldowns.isVoiceNoteAllowed(START.plus(Duration.ofHours(1))));
        assertFalse(cooldowns.isProactiveAllowed(START.plus(Duration.ofDays(6))));
        assertTrue(cooldowns.isProactiveAllowed(START.plus(Duration.ofDays(7))));
    }
}
