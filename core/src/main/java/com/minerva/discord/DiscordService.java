package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import jakarta.annotation.PreDestroy;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Owns Minerva's optional Discord connection and its configured activity destination.
 */
@Component
public class DiscordService {
    private static final Logger logger = LoggerFactory.getLogger(DiscordService.class);
    private static final int DISCORD_MESSAGE_LIMIT = 2_000;

    private final String token;
    private final String conversationChannelId;
    private final String activityChannelId;
    private final AiActivityGate activityGate;
    private final ConversationContentWorkflow workflow;
    private final ExecutorService messageExecutor = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("discord-message-", 0).factory());
    private volatile JDA api;

    /**
     * Creates the optional Discord integration.
     *
     * @param token Discord bot token; blank disables the integration
     * @param conversationChannelId channel allowed to exchange messages and commands with Minerva
     * @param activityChannelId channel for heartbeat results and explicitly requested messages
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     */
    public DiscordService(
            @Value("${minerva.discord.token:}") String token,
            @Value("${minerva.discord.conversation-channel-id:}") String conversationChannelId,
            @Value("${minerva.discord.activity-channel-id:}") String activityChannelId,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow
    ) {
        this.token = token == null ? "" : token;
        this.conversationChannelId = conversationChannelId == null ? "" : conversationChannelId;
        this.activityChannelId = activityChannelId == null ? "" : activityChannelId;
        this.activityGate = activityGate;
        this.workflow = workflow;
    }

    /**
     * Starts Discord after the application context is ready when a bot token is configured.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (token.isBlank()) {
            logger.info("Discord integration is disabled because no bot token is configured.");
            return;
        }

        JDA connection = JDABuilder.createDefault(token)
                .enableIntents(GatewayIntent.MESSAGE_CONTENT)
                .addEventListeners(new DiscordListener(conversationChannelId, activityGate, workflow, messageExecutor))
                .build();
        api = connection;
        logger.info("Discord connection started; waiting for Discord readiness.");
        if (activityChannelId.isBlank()) {
            logger.info("Discord heartbeat activity is disabled because no activity channel is configured.");
        }
    }

    /** Stops the Discord connection and its message worker when the application shuts down. */
    @PreDestroy
    public void stop() {
        JDA connection = api;
        if (connection != null) {
            connection.shutdown();
        }
        messageExecutor.shutdownNow();
    }

    /**
     * Posts a completed heartbeat result to the configured activity channel.
     *
     * <p>Delivery is asynchronous so a Discord outage does not fail or delay heartbeat persistence.</p>
     *
     * @param result successful heartbeat response
     */
    public void postHeartbeatActivity(String result) {
        if (result == null || result.isBlank() || !isActivityMessagingEnabled()) {
            return;
        }
        try {
            TextChannel channel = activityChannel();
            if (channel == null) {
                logger.warn("Heartbeat activity could not be posted because the Discord activity channel is unavailable.");
                return;
            }
            for (String part : splitMessage("Heartbeat activity:\n" + result)) {
                channel.sendMessage(messagePayload(part)).queue(
                        ignored -> { },
                        error -> logger.error("Could not post heartbeat activity to Discord.", error)
                );
            }
        } catch (RuntimeException error) {
            logger.error("Could not queue heartbeat activity to Discord.", error);
        }
    }

    /**
     * Sends an explicitly requested message to Minerva's configured activity channel.
     *
     * @param message message text, split into Discord-sized messages when necessary
     * @return confirmation that Discord accepted the message
     * @throws IllegalArgumentException if the message is blank
     * @throws IllegalStateException if Discord or the activity channel is unavailable
     */
    public String sendMessageToActivityChannel(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Discord message must not be blank.");
        }
        TextChannel channel = activityChannel();
        if (channel == null) {
            throw new IllegalStateException("Discord activity channel is not available.");
        }
        for (String part : splitMessage(message)) {
            channel.sendMessage(messagePayload(part)).complete();
        }
        return "Message sent to Minerva's configured Discord activity channel.";
    }

    /**
     * Indicates whether a message tool can send to the configured activity channel.
     *
     * @return {@code true} when a bot token and activity channel are configured
     */
    public boolean isActivityMessagingEnabled() {
        return !token.isBlank() && !activityChannelId.isBlank();
    }

    private TextChannel activityChannel() {
        JDA connection = api;
        if (!isActivityMessagingEnabled() || connection == null) {
            return null;
        }
        return connection.getTextChannelById(activityChannelId);
    }

    static List<String> splitMessage(String message) {
        List<String> parts = new ArrayList<>();
        String remaining = message;
        while (remaining.length() > DISCORD_MESSAGE_LIMIT) {
            int splitAt = remaining.lastIndexOf('\n', DISCORD_MESSAGE_LIMIT);
            if (splitAt <= 0) {
                splitAt = remaining.lastIndexOf(' ', DISCORD_MESSAGE_LIMIT);
            }
            if (splitAt <= 0) {
                splitAt = DISCORD_MESSAGE_LIMIT;
            }
            if (splitAt < remaining.length() && Character.isHighSurrogate(remaining.charAt(splitAt - 1))) {
                splitAt--;
            }
            parts.add(remaining.substring(0, splitAt));
            remaining = remaining.substring(splitAt);
        }
        if (!remaining.isEmpty()) {
            parts.add(remaining);
        }
        return List.copyOf(parts);
    }

    static MessageCreateData messagePayload(String message) {
        return new MessageCreateBuilder()
                .addContent(message)
                .setAllowedMentions(List.of())
                .build();
    }
}
