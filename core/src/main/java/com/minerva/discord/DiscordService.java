package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import com.minerva.core.HeartbeatActivityContext;
import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import jakarta.annotation.PreDestroy;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.DoubleSupplier;

/**
 * Owns Resonant's optional Discord connection and its configured activity destination.
 */
@Component
public class DiscordService {
    private static final Logger logger = LoggerFactory.getLogger(DiscordService.class);
    private static final int DISCORD_MESSAGE_LIMIT = 2_000;
    private static final Duration MIN_PROACTIVE_COOLDOWN = Duration.ofDays(7);
    private static final Duration VOICE_NOTE_COOLDOWN = Duration.ofHours(24);
    private static final double PERSONAL_VOICE_PROBABILITY = 0.70;
    private static final double INFORMATIONAL_VOICE_PROBABILITY = 0.15;

    private final String token;
    private final String conversationChannelId;
    private final String activityChannelId;
    private final String userId;
    private final DiscordProactiveCooldowns proactiveCooldowns;
    private final AiActivityGate activityGate;
    private final ConversationContentWorkflow workflow;
    private final VoiceService voiceService;
    private final CustomizationStore customizationStore;
    private final VoiceMessageConverter voiceMessageConverter;
    private final DoubleSupplier modalityRandom;
    private final Clock clock;
    private final ExecutorService messageExecutor = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("discord-message-", 0).factory());
    private final Object proactiveLock = new Object();
    private String lastProactiveMessage;
    private boolean proactiveDeliveryPending;
    private volatile String latestConversationThreadId;
    private volatile JDA api;

    /**
     * Creates the optional Discord integration.
     *
     * @param token Discord bot token; blank disables the integration
     * @param conversationChannelId channel allowed to exchange messages and commands with the companion
     * @param activityChannelId channel for heartbeat activity reports and explicitly requested messages
     * @param userId numeric Discord ID of the recipient for proactive heartbeat messages
     * @param proactiveCooldown minimum interval between proactive heartbeat messages
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     * @param voiceService generates voice notes using the selected voice
     * @param customizationStore loads the persisted voice selection and proactive messaging opt-in
     * @param voiceMessageConverter converts TTS audio and derives Discord metadata
     */
    @Autowired
    public DiscordService(
            @Value("${minerva.discord.token:}") String token,
            @Value("${minerva.discord.conversation-channel-id:}") String conversationChannelId,
            @Value("${minerva.discord.activity-channel-id:}") String activityChannelId,
            @Value("${minerva.discord.user-id:}") String userId,
            @Value("${minerva.discord.proactive-cooldown:PT168H}") Duration proactiveCooldown,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow,
            VoiceService voiceService,
            CustomizationStore customizationStore,
            VoiceMessageConverter voiceMessageConverter
    ) {
        this(token, conversationChannelId, activityChannelId, userId, proactiveCooldown, activityGate, workflow,
                voiceService, customizationStore, voiceMessageConverter, Math::random, Clock.systemUTC());
    }

    /**
     * Creates the optional Discord integration with an injectable random source for modality selection.
     *
     * @param token Discord bot token; blank disables the integration
     * @param conversationChannelId channel allowed to exchange messages and commands with the companion
     * @param activityChannelId channel for heartbeat activity reports and explicitly requested messages
     * @param userId numeric Discord ID of the recipient for proactive heartbeat messages
     * @param proactiveCooldown minimum interval between proactive heartbeat messages
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     * @param voiceService generates voice notes using the selected voice
     * @param customizationStore loads the persisted voice selection and proactive messaging opt-in
     * @param voiceMessageConverter converts TTS audio and derives Discord metadata
     * @param modalityRandom supplies uniform samples from zero inclusive to one exclusive
     * @param clock supplies current time for proactive cooldown tracking
     */
    public DiscordService(
            String token,
            String conversationChannelId,
            String activityChannelId,
            String userId,
            Duration proactiveCooldown,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow,
            VoiceService voiceService,
            CustomizationStore customizationStore,
            VoiceMessageConverter voiceMessageConverter,
            DoubleSupplier modalityRandom,
            Clock clock
    ) {
        this.token = token == null ? "" : token;
        this.conversationChannelId = conversationChannelId == null ? "" : conversationChannelId;
        this.activityChannelId = activityChannelId == null ? "" : activityChannelId;
        this.userId = userId == null ? "" : userId.trim();
        if (proactiveCooldown == null || proactiveCooldown.isNegative() || proactiveCooldown.isZero()) {
            throw new IllegalArgumentException("Discord proactive cooldown must be a positive duration.");
        }
        Duration effectiveCooldown = proactiveCooldown.compareTo(MIN_PROACTIVE_COOLDOWN) < 0
                ? MIN_PROACTIVE_COOLDOWN : proactiveCooldown;
        this.proactiveCooldowns = new DiscordProactiveCooldowns(effectiveCooldown, VOICE_NOTE_COOLDOWN);
        this.activityGate = activityGate;
        this.workflow = workflow;
        this.voiceService = voiceService;
        this.customizationStore = customizationStore;
        this.voiceMessageConverter = voiceMessageConverter;
        this.modalityRandom = java.util.Objects.requireNonNull(modalityRandom, "modalityRandom");
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    /**
     * Creates the optional Discord integration with an injectable random source for modality selection.
     *
     * @param token Discord bot token; blank disables the integration
     * @param conversationChannelId channel allowed to exchange messages and commands with the companion
     * @param activityChannelId channel for heartbeat activity reports and explicitly requested messages
     * @param userId numeric Discord ID of the recipient for proactive heartbeat messages
     * @param proactiveCooldown configured minimum interval between proactive heartbeat messages
     * @param activityGate current AI activity state
     * @param workflow shared conversation content workflow
     * @param voiceService generates voice notes using the selected voice
     * @param customizationStore loads the persisted voice selection and proactive messaging opt-in
     * @param voiceMessageConverter converts TTS audio and derives Discord metadata
     * @param modalityRandom supplies uniform samples from zero inclusive to one exclusive
     */
    public DiscordService(
            String token,
            String conversationChannelId,
            String activityChannelId,
            String userId,
            Duration proactiveCooldown,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow,
            VoiceService voiceService,
            CustomizationStore customizationStore,
            VoiceMessageConverter voiceMessageConverter,
            DoubleSupplier modalityRandom
    ) {
        this(token, conversationChannelId, activityChannelId, userId, proactiveCooldown, activityGate, workflow,
                voiceService, customizationStore, voiceMessageConverter, modalityRandom, Clock.systemUTC());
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
        this(token, conversationChannelId, activityChannelId, "", Duration.ofDays(7),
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
                .addEventListeners(new DiscordListener(conversationChannelId, userId, activityGate, workflow,
                        messageExecutor, this::rememberConversationThread))
                .build();
        api = connection;
        logger.info("Discord connection started; waiting for Discord readiness.");
        if (activityChannelId.isBlank()) {
            logger.info("Discord heartbeat activity is disabled because no activity channel is configured.");
        } else if (conversationChannelId.isBlank() || !isValidDiscordUserId(userId)) {
            logger.info("Discord proactive heartbeat delivery is unavailable because its conversation channel or "
                    + "numeric recipient is not configured.");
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
     * Reports heartbeat activity separately and randomly selects a user-facing text or voice update by activity context.
     *
     * <p>Delivery is asynchronous so a Discord outage does not fail or delay heartbeat persistence. Text and voice
     * share a seven-day minimum cooldown; voice also has a separate 24-hour limit.</p>
     *
     * @param result successful heartbeat response, or {@code NO_PROACTIVE_MESSAGE} when no user-facing note is useful
     */
    public void postHeartbeatActivity(String result) {
        postHeartbeatActivity(result, HeartbeatActivityContext.INFORMATIONAL);
    }

    /**
     * Reports heartbeat activity and randomly selects text or voice for an opted-in user-facing update.
     *
     * @param result successful heartbeat response, or {@code NO_PROACTIVE_MESSAGE} when no user-facing note is useful
     * @param activityContext whether the heartbeat activity was personal or informational
     */
    public void postHeartbeatActivity(String result, HeartbeatActivityContext activityContext) {
        if (result == null || result.isBlank()) {
            return;
        }
        String stableMessage = result.trim();
        postActivityReport(stableMessage);
        if (stableMessage.equals("NO_PROACTIVE_MESSAGE") || !isProactiveMessagingEnabled()) {
            return;
        }
        Instant now = clock.instant();
        synchronized (proactiveLock) {
            if (proactiveDeliveryPending
                    || stableMessage.equals(lastProactiveMessage)
                    || !proactiveCooldowns.isProactiveAllowed(now)) {
                logger.debug("Skipping repeated or cooldown-limited Discord heartbeat activity.");
                return;
            }
            proactiveDeliveryPending = true;
        }
        String content = "<@" + userId + ">\n" + sanitiseUntrustedMentions(limitMessage(stableMessage, 1_750));
        boolean voiceSelected;
        try {
            voiceSelected = shouldSelectVoiceNote(activityContext);
        } catch (RuntimeException error) {
            logger.error("Could not select a proactive Discord message type.", error);
            finishProactiveDelivery(false, null, false);
            return;
        }
        boolean voiceAvailable = voiceService != null && voiceMessageConverter != null && customizationStore != null;
        boolean voiceCooldownElapsed = proactiveCooldowns.isVoiceNoteAllowed(now);
        boolean useVoice = voiceSelected && voiceAvailable && voiceCooldownElapsed;
        if (voiceSelected && voiceAvailable && !voiceCooldownElapsed) {
            logger.debug("Selected voice delivery is limited; sending this heartbeat as text.");
        } else if (voiceSelected && !voiceAvailable) {
            logger.debug("Selected voice delivery is unavailable; sending this heartbeat as text.");
        }
        try {
            MessageChannel channel = conversationChannel();
            if (channel == null) {
                logger.warn("Proactive Discord message could not be posted because the conversation channel is unavailable.");
                finishProactiveDelivery(false, null, false);
                return;
            }
            if (useVoice) {
                MessageCreateData voicePayload;
                try {
                    String selectedVoice = customizationStore.load().voice();
                    VoiceService.AudioPayload generated = voiceService.synthesize(
                            limitMessage(stableMessage, 1_750), selectedVoice);
                    VoiceMessageConverter.VoiceMessageAudio converted =
                            voiceMessageConverter.convert(generated.bytes());
                    voicePayload = voiceMessagePayload(content, converted);
                } catch (IOException | RuntimeException error) {
                    logger.warn("Discord voice delivery is unavailable; sending this heartbeat as text.", error);
                    sendProactiveText(channel, content, stableMessage);
                    return;
                }
                try {
                    channel.sendMessage(voicePayload).queue(
                            ignored -> finishProactiveDelivery(true, stableMessage, true),
                            error -> {
                                logger.error("Discord did not confirm the voice message; not retrying as text.", error);
                                finishProactiveDelivery(false, null, false);
                            });
                    return;
                } catch (RuntimeException error) {
                    logger.error("Could not queue the Discord voice message; not retrying as text.", error);
                    finishProactiveDelivery(false, null, false);
                    return;
                }
            }
            sendProactiveText(channel, content, stableMessage);
        } catch (RuntimeException error) {
            logger.error("Could not queue a proactive Discord message.", error);
            finishProactiveDelivery(false, null, false);
        }
    }

    private boolean shouldSelectVoiceNote(HeartbeatActivityContext activityContext) {
        double probability = activityContext == HeartbeatActivityContext.PERSONAL
                ? PERSONAL_VOICE_PROBABILITY : INFORMATIONAL_VOICE_PROBABILITY;
        double sample = modalityRandom.getAsDouble();
        if (!Double.isFinite(sample) || sample < 0 || sample >= 1) {
            throw new IllegalStateException("Discord modality random source must return a value in [0, 1).");
        }
        return sample < probability;
    }

    private void postActivityReport(String result) {
        try {
            TextChannel channel = activityChannel();
            if (channel == null) {
                return;
            }
            String report = result.equals("NO_PROACTIVE_MESSAGE")
                    ? "Heartbeat completed without a user-facing update."
                    : "Heartbeat activity: " + limitMessage(result, 1_950);
            channel.sendMessage(messagePayload(report)).queue(
                    ignored -> { },
                    error -> logger.warn("Could not post a Discord heartbeat activity report.", error));
        } catch (RuntimeException error) {
            logger.warn("Could not queue a Discord heartbeat activity report.", error);
        }
    }

    private void sendProactiveText(MessageChannel channel, String content, String result) {
        try {
            channel.sendMessage(proactiveTextPayload(content)).queue(
                    ignored -> finishProactiveDelivery(true, result, false),
                    error -> {
                        logger.error("Could not post a proactive Discord message.", error);
                        finishProactiveDelivery(false, null, false);
                    });
        } catch (RuntimeException error) {
            logger.error("Could not queue a proactive Discord message.", error);
            finishProactiveDelivery(false, null, false);
        }
    }

    private void finishProactiveDelivery(boolean accepted, String result, boolean voiceNote) {
        synchronized (proactiveLock) {
            if (accepted) {
                proactiveCooldowns.recordAcceptedAt(clock.instant(), voiceNote);
                lastProactiveMessage = result;
                logger.info("Discord proactive heartbeat message accepted by Discord.");
            }
            proactiveDeliveryPending = false;
        }
    }

    /**
     * Sends an explicitly requested message to Resonant's configured activity channel.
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
        return "Message sent to Resonant's configured Discord activity channel.";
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
     * Indicates whether user-facing heartbeat messages are fully configured and opted in.
     *
     * @return {@code true} when Discord, the conversation channel, a numeric user ID, and the saved opt-in are set
     */
    public boolean isProactiveMessagingEnabled() {
        if (token.isBlank() || conversationChannelId.isBlank() || !isValidDiscordUserId(userId)
                || customizationStore == null) {
            return false;
        }
        try {
            return customizationStore.load().proactiveMessagingEnabled();
        } catch (IOException error) {
            logger.error("Could not read the proactive Discord messaging preference; delivery is disabled.", error);
            return false;
        }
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

    private MessageChannel conversationChannel() {
        JDA connection = api;
        if (connection == null || conversationChannelId.isBlank()) {
            return null;
        }
        String threadId = latestConversationThreadId;
        if (threadId != null) {
            try {
                ThreadChannel thread = connection.getThreadChannelById(threadId);
                if (thread != null && !thread.isArchived()
                        && thread.getParentChannel() != null
                        && conversationChannelId.equals(thread.getParentChannel().getId())) {
                    return thread;
                }
                logger.info("The remembered Discord conversation thread is unavailable or archived; using its parent.");
            } catch (RuntimeException error) {
                logger.warn("Could not use the remembered Discord conversation thread; using its parent.", error);
            }
        }
        try {
            return connection.getTextChannelById(conversationChannelId);
        } catch (RuntimeException error) {
            logger.warn("Could not retrieve the configured Discord conversation channel.", error);
            return null;
        }
    }

    private void rememberConversationThread(String threadId) {
        latestConversationThreadId = threadId;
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
