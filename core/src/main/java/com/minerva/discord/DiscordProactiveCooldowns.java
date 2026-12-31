package com.minerva.discord;

import java.time.Duration;
import java.time.Instant;

/** Tracks the shared proactive-message cooldown and the additional voice-note cooldown. */
final class DiscordProactiveCooldowns {
    private final Duration proactiveCooldown;
    private final Duration voiceNoteCooldown;
    private Instant lastProactiveAt = Instant.MIN;
    private Instant lastVoiceNoteAt = Instant.MIN;

    /**
     * Creates cooldown tracking for proactive deliveries.
     *
     * @param proactiveCooldown shared cooldown for accepted text and voice messages
     * @param voiceNoteCooldown additional cooldown for accepted voice messages
     */
    DiscordProactiveCooldowns(Duration proactiveCooldown, Duration voiceNoteCooldown) {
        this.proactiveCooldown = proactiveCooldown;
        this.voiceNoteCooldown = voiceNoteCooldown;
    }

    /**
     * Checks whether a proactive message may be sent at the given time.
     *
     * @param now current time
     * @return whether the shared text-and-voice cooldown has elapsed
     */
    boolean isProactiveAllowed(Instant now) {
        return !now.isBefore(lastProactiveAt.plus(proactiveCooldown));
    }

    /**
     * Checks whether a voice note may be sent at the given time.
     *
     * @param now current time
     * @return whether the voice-only cooldown has elapsed
     */
    boolean isVoiceNoteAllowed(Instant now) {
        return !now.isBefore(lastVoiceNoteAt.plus(voiceNoteCooldown));
    }

    /**
     * Records a Discord-accepted proactive message.
     *
     * @param acceptedAt acceptance time
     * @param voiceNote whether the accepted message was a voice note
     */
    void recordAcceptedAt(Instant acceptedAt, boolean voiceNote) {
        lastProactiveAt = acceptedAt;
        if (voiceNote) {
            lastVoiceNoteAt = acceptedAt;
        }
    }
}
