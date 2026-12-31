package com.minerva.api;

import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * Exposes the current validated appearance preferences to the chat page.
 */
@RestController
public class CustomizationController {
    private final CustomizationStore store;
    private final VoiceService voiceService;

    /**
     * Creates the customization endpoint.
     *
     * @param store loads persisted appearance and voice preferences
     * @param voiceService loads selectable voice choices
     */
    public CustomizationController(CustomizationStore store, VoiceService voiceService) {
        this.store = store;
        this.voiceService = voiceService;
    }

    /**
     * Returns the current settings used to style the chat.
     *
     * @return validated appearance preferences
     * @throws IOException if the saved preferences cannot be read
     */
    @GetMapping("/api/customization")
    public AppearanceSettings settings() throws IOException {
        var preferences = store.load();
        return new AppearanceSettings(
                preferences.palette(), preferences.layout(), preferences.typography(), preferences.voice(),
                preferences.proactiveMessagingEnabled());
    }

    /**
     * Persists the user's proactive Discord messaging preference immediately.
     *
     * @param request requested enabled state
     * @return the current validated settings
     * @throws ResponseStatusException if the enabled field is missing
     * @throws IOException if the preference cannot be read or written
     */
    @PostMapping("/api/customization/proactive-messaging")
    public AppearanceSettings saveProactiveMessaging(@RequestBody ProactiveMessagingRequest request)
            throws IOException {
        if (request == null || request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An enabled value is required.");
        }
        var preferences = store.saveProactiveMessagingEnabled(request.enabled());
        return new AppearanceSettings(
                preferences.palette(), preferences.layout(), preferences.typography(), preferences.voice(),
                preferences.proactiveMessagingEnabled());
    }

    /**
     * Returns voice choices advertised by the configured SimpleVoice service.
     *
     * @return present and downloadable English voices
     */
    @GetMapping("/api/voices")
    public VoiceService.VoiceChoices voices() {
        return voiceService.getVoiceChoices();
    }

    /**
     * The appearance and selected voice settings safe to expose to browser code.
     *
     * @param palette validated colour palette
     * @param layout validated content layout
     * @param typography validated typeface
     * @param voice selected voice identifier
     * @param proactiveMessagingEnabled whether heartbeat-initiated Discord messaging is enabled
     */
    public record AppearanceSettings(
            String palette, String layout, String typography, String voice, boolean proactiveMessagingEnabled
    ) {
    }

    /**
     * Requested enabled state for heartbeat-initiated Discord messages.
     *
     * @param enabled true to enable text and eligible voice messages
     */
    public record ProactiveMessagingRequest(Boolean enabled) {
    }
}
