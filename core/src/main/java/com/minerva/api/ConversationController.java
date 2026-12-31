package com.minerva.api;

import com.minerva.core.ConversationManager;
import com.minerva.core.ConversationContentWorkflow;
import com.minerva.core.AiActivityGate;
import com.minerva.discord.DiscordMessageTools;
import com.minerva.core.reminders.ReminderTools;
import com.minerva.core.routines.RoutineTools;
import com.minerva.core.journiv.JournivService;
import com.minerva.core.journiv.JournivTools;
import com.minerva.core.personality.CustomizationTools;
import com.minerva.core.personality.IdentityTools;
import com.minerva.core.generation.GenerationSettingsStore;
import com.minerva.core.generation.GenerationSettingsTools;
import com.minerva.api.personality.MediaPersonalityService;
import com.minerva.api.library.MediaLibraryTools;
import com.minerva.tools.DateTimeTools;
import com.minerva.tools.RssTools;
import com.minerva.tools.gpio.Bme280Tools;
import com.minerva.devices.BraincraftHat;
import com.minerva.devices.IdentityService;
import com.minerva.advisors.BraincraftHatAdvisor;
import com.minerva.skills.SkillImportService;
import com.minerva.utils.FileManager;
import com.minerva.voice.VoiceService;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.ai.session.SessionService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@Controller
@ResponseBody
public class ConversationController {
    private final ConversationOperations conversation;
    private final FileManager fileManager;
    private final ConversationContentWorkflow contentWorkflow;
    private static final int MAX_CHAT_IMAGE_BYTES = 5 * 1024 * 1024;

    @Autowired
    ConversationController(
            ChatClient.Builder ai,
            SessionService sessionService,
            SkillImportService skillImportService,
            DateTimeTools dateTimeTools,
            Bme280Tools bme280Tools,
            BraincraftHat braincraftHat,
            IdentityService identityService,
            @Value("${minerva.braincraft.dotstar.led-count:3}") int dotstarLedCount,
            ReminderTools reminderTools,
            RoutineTools routineTools,
            RssTools rssTools,
            MediaLibraryTools mediaLibraryTools,
            MediaPersonalityService personalityService,
            AiActivityGate activityGate,
            JournivService journivService,
            JournivTools journivTools,
            CustomizationTools customizationTools,
            IdentityTools identityTools,
            GenerationSettingsStore generationSettingsStore,
            GenerationSettingsTools generationSettingsTools,
            DiscordMessageTools discordMessageTools,
            VoiceService voiceService,
            ConversationContentWorkflow contentWorkflow,
            @Value("${minerva.tool-search.enabled:false}") boolean toolSearchEnabled
    ) throws IOException {
        ConversationManager.Initialize(
                ai, sessionService, skillImportService, dateTimeTools, bme280Tools,
                new BraincraftHatAdvisor(braincraftHat, identityService, dotstarLedCount), reminderTools, routineTools,
                rssTools, mediaLibraryTools, personalityService, activityGate, journivService, journivTools,
                customizationTools, identityTools, generationSettingsStore, generationSettingsTools,
                discordMessageTools, voiceService,
                toolSearchEnabled
        );
        fileManager = FileManager.getInstance();
        this.contentWorkflow = contentWorkflow;
        conversation = new ConversationOperations() {
            @Override
            public VoiceService.AudioPayload audioProcessing(String pathToFile) throws IOException {
                return ConversationManager.audioProcessing(pathToFile);
            }
        };
    }

    ConversationController(ConversationOperations conversation, FileManager fileManager,
            ConversationContentWorkflow contentWorkflow) {
        this.conversation = conversation;
        this.fileManager = fileManager;
        this.contentWorkflow = contentWorkflow;
    }

    @PostMapping("/message")
    String message(@RequestParam String message) {
        return contentWorkflow.respond(message, List.of(), List.of()).response();
    }

    /**
     * Analyses a supported image and optional message from the web-chat composer.
     *
     * @param message optional question or context for the image
     * @param image image attachment, limited to 5 MB
     * @return the model's response
     * @throws IOException if the image cannot be read
     */
    @PostMapping("/image")
    String image(
            @RequestParam(required = false) String message,
            @RequestParam MultipartFile image
    ) throws IOException {
        if (image.getSize() > MAX_CHAT_IMAGE_BYTES) {
            throw new IllegalArgumentException("Chat images must be 5 MB or smaller.");
        }
        byte[] imageBytes = image.getBytes();
        if (imageBytes.length == 0) {
            throw new IllegalArgumentException("Choose a non-empty image.");
        }
        if (imageBytes.length > MAX_CHAT_IMAGE_BYTES) {
            throw new IllegalArgumentException("Chat images must be 5 MB or smaller.");
        }
        ConversationContentWorkflow.detectImage(imageBytes);
        return contentWorkflow.respond(message, List.of(new ConversationContentWorkflow.Image(
                image.getOriginalFilename() == null ? "image" : image.getOriginalFilename(), imageBytes)),
                List.of()).response();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String invalidChatRequest(IllegalArgumentException exception) {
        return exception.getMessage();
    }

    /**
     * Processes uploaded speech and returns the selected voice's audio as an audio response.
     *
     * @param audio input audio to transcribe and answer
     * @return generated audio bytes with the media type returned by SimpleVoice
     * @throws IOException if the upload cannot be stored or the response cannot be read
     */
    @PostMapping("/audio")
    ResponseEntity<byte[]> audio(@RequestParam MultipartFile audio) throws IOException {
        var uploadPath = fileManager.UploadFile(audio.getOriginalFilename(), audio);
        VoiceService.AudioPayload response = conversation.audioProcessing(uploadPath.toString());
        return ResponseEntity.ok()
                .contentType(response.contentType())
                .body(response.bytes());
    }

    interface ConversationOperations {
        VoiceService.AudioPayload audioProcessing(String pathToFile) throws IOException;
    }

}
