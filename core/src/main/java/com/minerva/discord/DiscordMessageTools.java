package com.minerva.discord;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

/**
 * Gives the companion a bounded tool for sending user-requested messages to Discord.
 */
@Component
public class DiscordMessageTools {
    private final DiscordService discordService;

    /**
     * Creates the Discord messaging tools.
     *
     * @param discordService configured Discord connection
     */
    public DiscordMessageTools(DiscordService discordService) {
        this.discordService = discordService;
    }

    /**
     * Sends a message to the configured Discord activity channel.
     *
     * @param message message text to deliver
     * @return delivery confirmation
     */
    @Tool(description = "Send a message to the configured Discord activity channel only when the user explicitly "
            + "asks the companion to notify or message them. This is visible to that channel's members; do not use it "
            + "for ordinary conversation replies.")
    public String sendDiscordMessage(String message) {
        return discordService.sendMessageToActivityChannel(message);
    }

    /**
     * Indicates whether the user-facing messaging tool has a configured destination.
     *
     * @return {@code true} when Discord messaging is configured
     */
    public boolean isEnabled() {
        return discordService.isActivityMessagingEnabled();
    }
}
