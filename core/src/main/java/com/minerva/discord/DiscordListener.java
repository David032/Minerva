package com.minerva.discord;

import com.minerva.core.ConversationContentWorkflow;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.concurrent.CompletionException;

/** Adapts Discord messages and attachments to the shared conversation workflow. */
@Component
public class DiscordListener extends ListenerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(DiscordListener.class);
    private final ConversationContentWorkflow workflow;

    /**
     * Creates a Discord adapter.
     *
     * @param workflow shared content workflow
     */
    public DiscordListener(ConversationContentWorkflow workflow) {
        this.workflow = workflow;
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot()) return;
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
                for (int start = 0; start < response.length();) {
                    int end = Math.min(start + 2000, response.length());
                    if (end < response.length() && Character.isHighSurrogate(response.charAt(end - 1))) {
                        end--;
                    }
                    event.getChannel().sendMessage(response.substring(start, end)).queue();
                    start = end;
                }
            } catch (RuntimeException e) {
                logger.warn("Discord conversation failed", e);
                event.getChannel().sendMessage("I could not process this message.").queue();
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
}
