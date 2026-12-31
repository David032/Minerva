package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import jakarta.annotation.PreDestroy;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import okhttp3.MediaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.time.Duration;
import java.time.Instant;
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
    private final String userId;
    private final long proactiveCooldownMillis;
    private final AiActivityGate activityGate;
    private final ConversationContentWorkflow workflow;
    private final VoiceService voiceService;
    private final CustomizationStore customizationStore;
    private final VoiceMessageConverter voiceMessageConverter;
    private final ExecutorService messageExecutor = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("discord-message-", 0).factory());
    private final Object proactiveLock = new Object();
    private Instant lastProactiveAt = Instant.MIN;
    private String lastProactiveMessage;
    private boolean proactiveDeliveryPending;
    private volatile JDA api;

    /**
     * Creates the optional Discord integration.
     *
     * @param token Discord bot token; blank disables the integration
     * @param conversationChannelId channel allowed to exchange messages and commands with Minerva
     * @param activityChannelId channel for heartbeat results and explicitly requested messages
     * @param userId numeric Discord ID of the recipient for proactive heartbeat messages
     * @param proactiveCooldown minimum interval between proactive heartbeat messages
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     * @param voiceService generates voice notes using the selected voice
     * @param customizationStore loads the persisted voice selection
     * @param voiceMessageConverter converts TTS audio and derives Discord metadata
     */
    @Autowired
    public DiscordService(
            @Value("${minerva.discord.token:}") String token,
            @Value("${minerva.discord.conversation-channel-id:}") String conversationChannelId,
            @Value("${minerva.discord.activity-channel-id:}") String activityChannelId,
            @Value("${minerva.discord.user-id:}") String userId,
            @Value("${minerva.discord.proactive-cooldown:PT6H}") Duration proactiveCooldown,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow,
            VoiceService voiceService,
            CustomizationStore customizationStore,
            VoiceMessageConverter voiceMessageConverter
    ) {
        this.token = token == null ? "" : token;
        this.conversationChannelId = conversationChannelId == null ? "" : conversationChannelId;
        this.activityChannelId = activityChannelId == null ? "" : activityChannelId;
        this.userId = userId == null ? "" : userId.trim();
        if (proactiveCooldown == null || proactiveCooldown.isNegative() || proactiveCooldown.isZero()) {
            throw new IllegalArgumentException("Discord proactive cooldown must be a positive duration.");
        }
        this.proactiveCooldownMillis = proactiveCooldown.toMillis();
        this.activityGate = activityGate;
        this.workflow = workflow;
        this.voiceService = voiceService;
        this.customizationStore = customizationStore;
        this.voiceMessageConverter = voiceMessageConverter;
    }

    /**
     * Creates a Discord service without optional voice delivery, primarily for isolated tests.
     *
     * @param token Discord bot token
     * @param conversationChannelId conversation channel ID
     * @param activityChannelId activity channel ID
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     */
    public DiscordService(
            String token,
            String conversationChannelId,
            String activityChannelId,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow
    ) {
        this(token, conversationChannelId, activityChannelId, "", Duration.ofHours(6),
                activityGate, workflow, null, null, null);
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
        } else if (!isValidDiscordUserId(userId)) {
            logger.info("Discord proactive heartbeat activity is disabled because DISCORD_USER_ID is not configured "
                    + "as a numeric Discord user ID.");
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
     * Sends a concise, recipient-mentioning heartbeat update to the configured activity channel.
     *
     * <p>Delivery is asynchronous so a Discord outage does not fail or delay heartbeat persistence.</p>
     *
     * @param result successful heartbeat response, or {@code NO_PROACTIVE_MESSAGE} when no user-facing note is useful
     */
    public void postHeartbeatActivity(String result) {
        if (result == null || result.isBlank() || result.trim().equals("NO_PROACTIVE_MESSAGE")
                || !isProactiveMessagingEnabled()) {
            return;
        }
        String stableMessage = result.trim();
        Instant now = Instant.now();
        synchronized (proactiveLock) {
            if (proactiveDeliveryPending
                    || stableMessage.equals(lastProactiveMessage)
                    || now.isBefore(lastProactiveAt.plusMillis(proactiveCooldownMillis))) {
                logger.debug("Skipping repeated or cooldown-limited Discord heartbeat activity.");
                return;
            }
            proactiveDeliveryPending = true;
        }
        String content = "<@" + userId + ">\n" + sanitiseUntrustedMentions(limitMessage(stableMessage, 1_750));
        try {
            TextChannel channel = activityChannel();
            if (channel == null) {
                logger.warn("Heartbeat activity could not be posted because the Discord activity channel is unavailable.");
                finishProactiveDelivery(false, null);
                return;
            }
            if (voiceService != null && voiceMessageConverter != null && customizationStore != null) {
                try {
                    String selectedVoice = customizationStore.load().voice();
                    VoiceService.AudioPayload generated = voiceService.synthesize(
                            limitMessage(stableMessage, 1_750), selectedVoice);
                    VoiceMessageConverter.VoiceMessageAudio converted =
                            voiceMessageConverter.convert(generated.bytes());
                    MessageCreateData voicePayload = voiceMessagePayload(content, converted);
                    channel.sendMessage(voicePayload).queue(
                            ignored -> finishProactiveDelivery(true, stableMessage),
                            error -> {
                                logger.error("Could not post a Discord voice message; trying text instead.", error);
                                sendProactiveText(channel, content, stableMessage);
                            });
                    return;
                } catch (IOException | RuntimeException error) {
                    logger.warn("Discord voice delivery is unavailable; falling back to text.", error);
                }
            }
            sendProactiveText(channel, content, stableMessage);
        } catch (RuntimeException error) {
            logger.error("Could not queue heartbeat activity to Discord.", error);
            finishProactiveDelivery(false, null);
        }
    }

    private void sendProactiveText(TextChannel channel, String content, String result) {
        try {
            channel.sendMessage(proactiveTextPayload(content)).queue(
                    ignored -> finishProactiveDelivery(true, result),
                    error -> {
                        logger.error("Could not post heartbeat activity to Discord.", error);
                        finishProactiveDelivery(false, null);
                    });
        } catch (RuntimeException error) {
            logger.error("Could not queue heartbeat activity to Discord.", error);
            finishProactiveDelivery(false, null);
        }
    }

    private void finishProactiveDelivery(boolean accepted, String result) {
        synchronized (proactiveLock) {
            if (accepted) {
                lastProactiveAt = Instant.now();
                lastProactiveMessage = result;
                logger.info("Discord proactive heartbeat activity accepted by Discord.");
            }
            proactiveDeliveryPending = false;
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

    /**
     * Indicates whether heartbeat messages can safely mention the configured user.
     *
     * @return {@code true} when Discord, the activity channel, and a numeric user ID are configured
     */
    public boolean isProactiveMessagingEnabled() {
        return isActivityMessagingEnabled() && isValidDiscordUserId(userId);
    }

    static boolean isValidDiscordUserId(String userId) {
        return userId != null && userId.matches("[0-9]{17,20}");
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

    static MessageCreateData proactiveTextPayload(String message) {
        return new MessageCreateBuilder()
                .addContent(message)
                .setAllowedMentions(List.of(Message.MentionType.USER))
                .build();
    }

    static MessageCreateData voiceMessagePayload(
            String message, VoiceMessageConverter.VoiceMessageAudio audio
    ) {
        FileUpload upload = FileUpload.fromData(audio.oggOpus(), "minerva.ogg")
                .asVoiceMessage(MediaType.get("audio/ogg"), audio.waveform(), audio.durationSeconds());
        return new MessageCreateBuilder()
                .addContent(message)
                .addFiles(List.of(upload))
                .setVoiceMessage(true)
                .setAllowedMentions(List.of(Message.MentionType.USER))
                .build();
    }

    private static String sanitiseUntrustedMentions(String message) {
        return message.replace("@", "@\u200B");
    }

    private static String limitMessage(String message, int maximumLength) {
        if (message.length() <= maximumLength) {
            return message;
        }
        int end = maximumLength;
        if (Character.isHighSurrogate(message.charAt(end - 1))) {
            end--;
        }
        return message.substring(0, end).trim();
    }
}
