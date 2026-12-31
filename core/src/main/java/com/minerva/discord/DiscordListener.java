package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Handles channel-scoped Discord messages and commands using the shared conversation workflow. */
public class DiscordListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(DiscordListener.class);
    private final ConversationContentWorkflow workflow;
    private final String conversationChannelId;
    private final String proactiveUserId;
    private final AiActivityGate activityGate;
    private final Executor messageExecutor;
    private final Consumer<String> activeThreadConsumer;

    /**
     * Creates a listener scoped to one conversation channel.
     *
     * @param conversationChannelId channel allowed to exchange messages and commands with the assistant
     * @param activityGate current AI activity state
     * @param workflow shared content workflow
     * @param messageExecutor worker for potentially long-running conversation processing
     */
    public DiscordListener(String conversationChannelId, AiActivityGate activityGate, ConversationContentWorkflow workflow,
            Executor messageExecutor) {
        this(conversationChannelId, "", activityGate, workflow, messageExecutor, ignored -> { });
    }

    /**
     * Creates a listener scoped to one conversation channel and its threads.
     *
     * @param conversationChannelId channel allowed to exchange messages and commands with the assistant
     * @param proactiveUserId configured user whose recent thread can receive proactive messages
     * @param activityGate current AI activity state
     * @param workflow shared content workflow
     * @param messageExecutor worker for potentially long-running conversation processing
     * @param activeThreadConsumer receives the configured user's latest active thread ID, or null for the parent
     */
    public DiscordListener(
            String conversationChannelId,
            String proactiveUserId,
            AiActivityGate activityGate,
            ConversationContentWorkflow workflow,
            Executor messageExecutor,
            Consumer<String> activeThreadConsumer
    ) {
        this.conversationChannelId = conversationChannelId == null ? "" : conversationChannelId;
        this.proactiveUserId = proactiveUserId == null ? "" : proactiveUserId;
        this.activityGate = activityGate;
        this.workflow = workflow;
        this.messageExecutor = messageExecutor;
        this.activeThreadConsumer = activeThreadConsumer;
    }

    /**
     * Registers global commands once Discord has supplied the bot's application identity.
     *
     * @param event Discord readiness event
     */
    @Override
    public void onReady(ReadyEvent event) {
        try {
            event.getJDA().updateCommands()
                    .addCommands(
                            Commands.slash("status", "Show Resonant and device status"),
                            Commands.slash("resources", "Show JVM resource usage"),
                            Commands.slash("doing", "Show what the assistant is doing")
                    )
                    .queue(
                            ignored -> logger.info("Discord slash commands registered."),
                            error -> logger.error("Could not register Discord slash commands.", error)
                    );
        } catch (RuntimeException error) {
            logger.error("Could not queue Discord slash command registration.", error);
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot()) return;
        if (!isConversationChannel(event.getChannel())) return;
        rememberConversationContext(event.getAuthor().getId(), event.getChannel());
        try {
            messageExecutor.execute(() -> {
                try {
                    processMessage(event);
                } catch (RuntimeException error) {
                    logger.error("Discord conversation processing failed", error);
                }
            });
        } catch (RejectedExecutionException error) {
            logger.warn("Discord conversation could not be queued", error);
        }
    }

    private void processMessage(MessageReceivedEvent event) {
        var images = new ArrayList<ConversationContentWorkflow.Image>();
        var failures = new ArrayList<String>();
        var temporaryFiles = new ArrayList<java.nio.file.Path>();
        try {
            int attemptedImages = 0;
            for (var attachment : event.getMessage().getAttachments()) {
                if (!attachment.isImage()) {
                    failures.add("A non-image attachment is not supported.");
                    continue;
                }
                if (attemptedImages++ >= ConversationContentWorkflow.MAX_IMAGES) {
                    failures.add("The image limit of " + ConversationContentWorkflow.MAX_IMAGES + " was exceeded.");
                    break;
                }
                if (attachment.getSize() > ConversationContentWorkflow.MAX_IMAGE_BYTES) {
                    failures.add("An image exceeds the 5 MB limit.");
                    continue;
                }
                try {
                    var temporary = Files.createTempFile("minerva-discord-", ".upload");
                    temporaryFiles.add(temporary);
                    byte[] bytes;
                    try (InputStream stream = attachment.getProxy().download().join()) {
                        bytes = stream.readNBytes(ConversationContentWorkflow.MAX_IMAGE_BYTES + 1);
                    }
                    if (bytes.length > ConversationContentWorkflow.MAX_IMAGE_BYTES) {
                        throw new IllegalArgumentException("Image exceeds the 5 MB limit.");
                    }
                    ConversationContentWorkflow.detectImage(bytes);
                    Files.write(temporary, bytes);
                    images.add(new ConversationContentWorkflow.Image(attachment.getFileName(), bytes));
                } catch (IOException | CompletionException | IllegalArgumentException e) {
                    logger.warn("Discord attachment could not be downloaded or validated", e);
                    failures.add("An image could not be downloaded or validated.");
                }
            }
            try {
                String response = workflow.respond(event.getMessage().getContentRaw(), images, failures).response();
                if (response == null || response.isBlank()) {
                    response = "I could not produce a response.";
                }
                for (String part : DiscordService.splitMessage(response)) {
                    event.getChannel().sendMessage(DiscordService.messagePayload(part)).queue();
                }
            } catch (RuntimeException e) {
                logger.warn("Discord conversation failed", e);
                event.getChannel().sendMessage(DiscordService.messagePayload("I could not process this message.")).queue();
            }
        } finally {
            for (var temporary : temporaryFiles) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException e) {
                    logger.warn("Could not remove temporary Discord attachment", e);
                }
            }
        }
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!isConversationChannel(event.getChannel())) {
            event.reply("Use Resonant's configured conversation channel for commands.")
                    .setEphemeral(true)
                    .queue();
            return;
        }
        if (!proactiveUserId.isBlank()) {
            rememberConversationContext(event.getUser().getId(), event.getChannel());
        }
        String response = commandResponse(event.getName());
        if (response == null) {
            return;
        }
        event.reply(response).setEphemeral(true).queue();
    }

    private boolean isConversationChannel(MessageChannelUnion channel) {
        if (conversationChannelId.isBlank()) {
            return false;
        }
        if (conversationChannelId.equals(channel.getId())) {
            return true;
        }
        if (channel.getType() == null || !channel.getType().isThread()) {
            return false;
        }
        ThreadChannel thread = channel.asThreadChannel();
        return thread.getParentChannel() != null
                && conversationChannelId.equals(thread.getParentChannel().getId());
    }

    private void rememberConversationContext(String userId, MessageChannelUnion channel) {
        if (!proactiveUserId.isBlank() && proactiveUserId.equals(userId)) {
            var channelType = channel.getType();
            activeThreadConsumer.accept(channelType != null && channelType.isThread() ? channel.getId() : null);
        }
    }

    /**
     * Builds the response for a supported Discord status command.
     *
     * @param command slash-command name
     * @return command response, or {@code null} for an unsupported command
     */
    public String commandResponse(String command) {
        return switch (command) {
            case "status" -> statusResponse();
            case "resources" -> resourcesResponse();
            case "doing" -> "The assistant is " + activityGate.currentActivity() + ".";
            default -> null;
        };
    }

    private static String statusResponse() {
        var runtime = ManagementFactory.getRuntimeMXBean();
        Duration uptime = Duration.ofMillis(runtime.getUptime());
        long days = uptime.toDays();
        long hours = uptime.toHoursPart();
        long minutes = uptime.toMinutesPart();
        String os = System.getProperty("os.name", "unknown") + " " + System.getProperty("os.version", "");
        return "Resonant is online on " + os.trim() + ". Uptime: "
                + (days > 0 ? days + "d " : "") + hours + "h " + minutes + "m.";
    }

    private static String resourcesResponse() {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long maximum = runtime.maxMemory();
        String response = String.format(Locale.ROOT,
                "JVM heap: %.1f MiB used of %.1f MiB maximum. Available processors: %d.",
                used / 1_048_576.0, maximum / 1_048_576.0, runtime.availableProcessors());
        var operatingSystem = ManagementFactory.getOperatingSystemMXBean();
        if (operatingSystem instanceof com.sun.management.OperatingSystemMXBean host) {
            double cpuLoad = host.getCpuLoad();
            if (cpuLoad >= 0) {
                response += String.format(Locale.ROOT, " Host CPU load: %.1f%%.", cpuLoad * 100);
            }
            long totalPhysicalMemory = host.getTotalMemorySize();
            if (totalPhysicalMemory > 0) {
                long freePhysicalMemory = host.getFreeMemorySize();
                response += String.format(Locale.ROOT, " Physical memory: %.1f MiB used of %.1f MiB.",
                        (totalPhysicalMemory - freePhysicalMemory) / 1_048_576.0,
                        totalPhysicalMemory / 1_048_576.0);
            }
        }
        return response;
    }
}
