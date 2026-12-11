package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationManager;
import com.minerva.utils.Directory;
import com.minerva.utils.FileManager;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.net.MalformedURLException;
import java.time.Duration;
import java.util.Locale;

import static java.lang.IO.print;

/**
 * Handles Discord messages and status commands restricted to the configured conversation channel.
 */
public class DiscordListener extends ListenerAdapter {
    private final String conversationChannelId;
    private final AiActivityGate activityGate;

    /**
     * Creates a listener scoped to one conversation channel.
     *
     * @param conversationChannelId channel allowed to exchange messages and commands with Minerva
     * @param activityGate current AI activity state
     */
    public DiscordListener(String conversationChannelId, AiActivityGate activityGate) {
        this.conversationChannelId = conversationChannelId == null ? "" : conversationChannelId;
        this.activityGate = activityGate;
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event)
    {
        if (event.getAuthor().isBot()) return;
        if (!isConversationChannel(event.getChannel().getId())) return;
        // We don't want to respond to other bot accounts, including ourselves
        Message message = event.getMessage();
        String content = message.getContentRaw();
        String response = null;

        print("Received Message!");
        if (message.getAttachments().isEmpty()){
            print("No attachments! Responding via text");
            response = ConversationManager.sendMessage(content);
        } else {
            print("Got a picture!");
            var attachment = message.getAttachments().getFirst();
            if (attachment.isImage()) {
                File output = new File(FileManager.getInstance().getDirectoryPath(Directory.UPLOADS) + "/" + attachment.getFileName());
                attachment.getProxy().downloadToFile(output)
                        .thenAccept(file -> System.out.println("Saved image to: " + file.getAbsolutePath()))
                        .exceptionally(error -> {
                            error.printStackTrace();
                            return null;
                        });

                try {
                    response = ConversationManager.seekImageOpinion(attachment.getFileName(), content);
                } catch (MalformedURLException e) {
                    throw new RuntimeException(e);
                }
            }
        }
        MessageChannel channel = event.getChannel();
        if (response != null) {
            for (String part : DiscordService.splitMessage(response)) {
                channel.sendMessage(DiscordService.messagePayload(part)).queue();
            }
        }
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!isConversationChannel(event.getChannel().getId())) {
            event.reply("Use Minerva's configured conversation channel for commands.")
                    .setEphemeral(true)
                    .queue();
            return;
        }
        String response = commandResponse(event.getName());
        if (response == null) {
            return;
        }
        event.reply(response).setEphemeral(true).queue();
    }

    private boolean isConversationChannel(String channelId) {
        return !conversationChannelId.isBlank() && conversationChannelId.equals(channelId);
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
            case "doing" -> "Minerva is " + activityGate.currentActivity() + ".";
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
        return "Minerva is online on " + os.trim() + ". Uptime: "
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
