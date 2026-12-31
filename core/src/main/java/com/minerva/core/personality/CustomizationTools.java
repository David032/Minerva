package com.minerva.core.personality;

import com.minerva.voice.VoiceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;


/**
 * Exposes bounded self-customisation settings to Minerva's assistant.
 */
@Component
public class CustomizationTools {
    private final CustomizationStore store;
    private final VoiceService voiceService;

    /**
     * Creates the assistant customisation tool.
     *
     * @param store persists supported preferences
     * @param voiceService validates selected voice identifiers
     */
    @Autowired
    public CustomizationTools(CustomizationStore store, VoiceService voiceService) {
        this.store = store;
        this.voiceService = voiceService;
    }

    /**
     * Creates the assistant customisation tool without remote voice validation, for isolated tests.
     *
     * @param store persists supported preferences
     */
    public CustomizationTools(CustomizationStore store) {
        this(store, null);
    }

    /**
     * Changes Minerva's supported appearance, speaking-style, and voice settings.
     *
     * @param palette one of forest, ocean, rose, midnight, gothic, cyberpunk, futuristic, occult, grimdark, or dark; null or blank keeps the current value
     * @param layout one of compact, comfortable, or wide; null or blank keeps the current value
     * @param typography one of system, serif, or mono; null or blank keeps the current value
     * @param speakingStyle one of warm, direct, playful, or formal; null or blank keeps the current value
     * @param voice voice service identifier; null or blank keeps the current value
     * @return an accurate summary of saved changes, or that no change was needed
     * @throws IllegalArgumentException if any value is unsupported
     * @throws IOException if preferences cannot be persisted
     */
    @Tool(description = "Update Minerva's user-facing customisation when personality, interests, or the user's request support a change. "
            + "Use only palette forest/ocean/rose/midnight/gothic/cyberpunk/futuristic/occult/grimdark/dark, "
            + "layout compact/comfortable/wide, "
            + "typography system/serif/mono, and speakingStyle warm/direct/playful/formal. "
            + "Use voice to select a voice ID returned by Minerva's voice choices endpoint. "
            + "Every argument is optional: pass null or an empty string to keep the current value. "
            + "Saved appearance settings are served to the UI and can be reset by the user.")
    public String customize(
            String palette, String layout, String typography, String speakingStyle, String voice
    ) throws IOException {
        var current = store.load();
        String requestedPalette = normalisedOrCurrent(palette, current.palette());
        String requestedLayout = normalisedOrCurrent(layout, current.layout());
        String requestedTypography = normalisedOrCurrent(typography, current.typography());
        String requestedSpeakingStyle = normalisedOrCurrent(speakingStyle, current.speakingStyle());
        String requestedVoice = voice == null || voice.isBlank() ? current.voice() : voice.trim();
        if (!requestedVoice.equals(current.voice()) && voiceService != null
                && !voiceService.supportsVoice(requestedVoice)) {
            throw new IllegalArgumentException("Choose a voice ID returned by SimpleVoice.");
        }
        if (requestedPalette.equals(current.palette())
                && requestedLayout.equals(current.layout())
                && requestedTypography.equals(current.typography())
                && requestedSpeakingStyle.equals(current.speakingStyle())
                && requestedVoice.equals(current.voice())) {
            return "No customization changes were made; the requested settings already match the saved values.";
        }

        var saved = store.saveSettings(
                requestedPalette, requestedLayout, requestedTypography, requestedSpeakingStyle, requestedVoice);
        var appearanceChanges = new ArrayList<String>();
        var speakingStyleChanges = new ArrayList<String>();
        if (!saved.palette().equals(current.palette())) {
            appearanceChanges.add(saved.palette() + " palette");
        }
        if (!saved.layout().equals(current.layout())) {
            appearanceChanges.add(saved.layout() + " layout");
        }
        if (!saved.typography().equals(current.typography())) {
            appearanceChanges.add(saved.typography() + " typography");
        }
        if (!saved.speakingStyle().equals(current.speakingStyle())) {
            speakingStyleChanges.add(saved.speakingStyle());
        }
        var result = new ArrayList<String>();
        if (!appearanceChanges.isEmpty()) {
            result.add("Saved appearance settings available to the UI: "
                    + String.join(", ", appearanceChanges) + ".");
        }
        if (!speakingStyleChanges.isEmpty()) {
            result.add("Saved speaking style: " + speakingStyleChanges.getFirst() + ".");
        }
        if (!saved.voice().equals(current.voice())) {
            result.add("Saved voice: " + saved.voice() + ".");
        }
        return String.join(" ", result);
    }

    /**
     * Changes appearance and speaking style while retaining the current voice selection.
     *
     * @param palette supported colour palette
     * @param layout supported layout
     * @param typography supported typeface
     * @param speakingStyle supported conversation style
     * @return an accurate summary of saved changes, or that no change was needed
     * @throws IOException if preferences cannot be persisted
     */
    public String customize(String palette, String layout, String typography, String speakingStyle)
            throws IOException {
        return customize(palette, layout, typography, speakingStyle, null);
    }

    private static String normalisedOrCurrent(String value, String current) {
        return value == null || value.isBlank()
                ? current
                : value.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
