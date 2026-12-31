package com.minerva.api;

import com.minerva.core.generation.GenerationSettingsStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.IOException;

/**
 * Displays and exposes Resonant's persisted Ollama generation settings.
 */
@Controller
public class GenerationSettingsController {
    private final GenerationSettingsStore store;

    /**
     * Creates generation settings page and API endpoints.
     *
     * @param store loads and persists validated generation settings
     */
    public GenerationSettingsController(GenerationSettingsStore store) {
        this.store = store;
    }

    /**
     * Displays the current top-k and top-p values.
     *
     * @param model view model for saved generation settings
     * @return the generation settings page
     * @throws IOException if saved settings cannot be read
     */
    @GetMapping("/generation-settings")
    public String page(Model model) throws IOException {
        model.addAttribute("settings", store.load());
        model.addAttribute("defaultTopK", GenerationSettingsStore.DEFAULT_TOP_K);
        model.addAttribute("defaultTopP", GenerationSettingsStore.DEFAULT_TOP_P);
        return "generation-settings";
    }

    /**
     * Returns the saved sampling settings.
     *
     * @return current validated settings
     * @throws IOException if saved settings cannot be read
     */
    @GetMapping("/api/generation-settings")
    @ResponseBody
    public GenerationSettingsStore.Settings settings() throws IOException {
        return store.load();
    }

    /**
     * Partially updates and immediately persists top-k and/or top-p.
     *
     * @param update requested values; null fields retain their current values
     * @return the saved settings
     * @throws IOException if settings cannot be read or saved
     */
    @PatchMapping("/api/generation-settings")
    @ResponseBody
    public GenerationSettingsStore.Settings update(@RequestBody SettingsUpdate update) throws IOException {
        if (update == null) {
            throw new IllegalArgumentException("Provide a top-k or top-p value to update.");
        }
        return store.update(update.topK(), update.topP());
    }

    /**
     * Returns a clear client error for an invalid settings update.
     *
     * @param exception validation failure
     * @return a bad-request response containing the reason
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public ResponseEntity<ErrorResponse> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(exception.getMessage()));
    }

    /**
     * Optional top-k and top-p values to persist.
     *
     * @param topK new top-k value, or null to retain the current value
     * @param topP new top-p value, or null to retain the current value
     */
    public record SettingsUpdate(Integer topK, Double topP) {
    }

    /**
     * Error response for rejected settings updates.
     *
     * @param error explanation of the validation failure
     */
    public record ErrorResponse(String error) {
    }
}
