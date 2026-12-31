package com.minerva.core.personality;

import com.minerva.voice.VoiceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.io.IOException;


/**
 * Exposes bounded self-customization settings to Minerva's assistant.
 */
@Component
public class CustomizationTools {
    private final CustomizationStore store;
    private final VoiceService voiceService;

    /**
     * Creates the assistant customization tools.
     *
     * @param store persists supported preferences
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
     * @return confirmation of the settings applied
     * @throws IllegalArgumentException if any value is unsupported
     * @throws IOException if preferences cannot be persisted
     */
    @Tool(description = "Update Minerva's user-facing customisation when personality, interests, or the user's request support a change. "
            + "Use only palette forest/ocean/rose/midnight/gothic/cyberpunk/futuristic/occult/grimdark/dark, "
            + "layout compact/comfortable/wide, "
            + "typography system/serif/mono, and speakingStyle warm/direct/playful/formal. "
            + "Use voice to select a voice ID returned by Minerva's voice choices endpoint. "
            + "Every argument is optional: pass null or an empty string to keep the current value. "
            + "These settings are immediately visible and user-resettable.")
    public String customize(
            String palette, String layout, String typography, String speakingStyle, String voice
    ) throws IOException {
        var current = store.load();
        String selectedVoice = orCurrent(voice, current.voice());
        if (!selectedVoice.equals(current.voice()) && voiceService != null
                && !voiceService.supportsVoice(selectedVoice)) {
            throw new IllegalArgumentException("Choose a voice ID returned by SimpleVoice.");
        }
        var saved = store.saveSettings(
                orCurrent(palette, current.palette()),
                orCurrent(layout, current.layout()),
                orCurrent(typography, current.typography()),
                orCurrent(speakingStyle, current.speakingStyle()),
                selectedVoice);
        return "Updated Minerva's appearance, speaking style, and voice: "
                + saved.palette() + " palette, " + saved.layout() + " layout, "
                + saved.typography() + " typography, " + saved.speakingStyle() + " speaking style, "
                + saved.voice() + " voice.";
    }

    /**
     * Changes appearance and speaking style while retaining the current voice selection.
     *
     * @param palette supported colour palette
     * @param layout supported layout
     * @param typography supported typeface
     * @param speakingStyle supported conversation style
     * @return confirmation of the settings applied
     * @throws IOException if preferences cannot be persisted
     */
    public String customize(String palette, String layout, String typography, String speakingStyle)
            throws IOException {
        return customize(palette, layout, typography, speakingStyle, null);
    }

    private static String orCurrent(String value, String current) {
        return value == null || value.isBlank() ? current : value;
    }
}
