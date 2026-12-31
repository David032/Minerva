package com.minerva.core.generation;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Exposes bounded top-k and top-p self-adjustment to Minerva's assistant.
 */
@Component
public class GenerationSettingsTools {
    private final GenerationSettingsStore store;

    /**
     * Creates the assistant generation-settings tool.
     *
     * @param store persists validated Ollama sampling settings
     */
    public GenerationSettingsTools(GenerationSettingsStore store) {
        this.store = store;
    }

    /**
     * Changes the requested sampling settings and returns the saved values.
     *
     * @param topK top-k from 1 to 1,000, or null to keep its current value
     * @param topP top-p from 0 to 1, or null to keep its current value
     * @return the saved settings and their effect on future requests
     * @throws IllegalArgumentException if neither value is supplied or a value is out of range
     * @throws IOException if settings cannot be read or persisted
     */
    @Tool(description = "Adjust Minerva's Ollama generation settings when the user's preference or the task warrants it. "
            + "topK is an integer from 1 to 1,000 and topP is a number from 0 to 1; each argument is optional, "
            + "but provide at least one. Lower values narrow token choices and may make responses more focused; "
            + "higher values permit more variety and unpredictability. These are tendencies, not guarantees. "
            + "Changes affect future foreground and heartbeat responses. The user can revert values in the "
            + "generation settings UI.")
    public String adjustGenerationSettings(
            @ToolParam(required = false, description = "Top-k from 1 to 1,000, or omit to keep the current value.")
            Integer topK,
            @ToolParam(required = false, description = "Top-p from 0 to 1, or omit to keep the current value.")
            Double topP
    ) throws IOException {
        GenerationSettingsStore.Settings saved = store.update(topK, topP);
        return "Saved generation settings: top-k " + saved.topK() + ", top-p " + saved.topP()
                + ". These values apply to future foreground and heartbeat responses.";
    }
}
