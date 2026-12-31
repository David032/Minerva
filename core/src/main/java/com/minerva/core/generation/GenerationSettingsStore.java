package com.minerva.core.generation;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.minerva.utils.FileManager;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Persists validated Ollama sampling settings used by future companion requests.
 */
@Component
public class GenerationSettingsStore {
    public static final int DEFAULT_TOP_K = 80;
    public static final double DEFAULT_TOP_P = 0.95;
    public static final int MIN_TOP_K = 1;
    public static final int MAX_TOP_K = 1_000;

    private static final Gson GSON = new Gson();
    private final Path path;

    /**
     * Creates the store at Resonant's local generation settings path.
     *
     * @param fileManager resolves the local settings path
     */
    @Autowired
    public GenerationSettingsStore(FileManager fileManager) {
        this(fileManager.getGenerationSettingsPath());
    }

    /**
     * Creates a store at an explicit path for isolated tests.
     *
     * @param path file used to persist generation settings
     */
    public GenerationSettingsStore(Path path) {
        this.path = path;
    }

    /**
     * Loads saved settings, supplying defaults for missing files and fields.
     *
     * @return the current validated settings
     * @throws IOException if saved settings cannot be read or are invalid
     */
    public synchronized Settings load() throws IOException {
        if (Files.notExists(path)) {
            return Settings.defaults();
        }
        try {
            StoredSettings stored = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8),
                    StoredSettings.class);
            if (stored == null) {
                throw new IOException("Generation settings are empty or invalid.");
            }
            return validate(
                    stored.topK() == null ? DEFAULT_TOP_K : stored.topK(),
                    stored.topP() == null ? DEFAULT_TOP_P : stored.topP());
        } catch (JsonParseException exception) {
            throw new IOException("Could not read generation settings.", exception);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Saved generation settings are invalid.", exception);
        }
    }

    /**
     * Updates either or both sampling settings and persists the validated result.
     *
     * @param topK new top-k value, or {@code null} to retain the current value
     * @param topP new top-p value, or {@code null} to retain the current value
     * @return the saved settings
     * @throws IllegalArgumentException if no value is supplied or a value is outside its supported range
     * @throws IOException if current settings cannot be read or the update cannot be written
     */
    public synchronized Settings update(Integer topK, Double topP) throws IOException {
        if (topK == null && topP == null) {
            throw new IllegalArgumentException("Provide a top-k or top-p value to update.");
        }
        Settings current = load();
        Settings updated = validate(
                topK == null ? current.topK() : topK,
                topP == null ? current.topP() : topP);
        write(updated);
        return updated;
    }

    /**
     * Builds request options from the latest persisted values.
     *
     * @return Ollama option customiser containing only top-k and top-p
     * @throws IOException if saved settings cannot be read or are invalid
     */
    public synchronized OllamaChatOptions.Builder optionsForNextRequest() throws IOException {
        Settings current = load();
        return OllamaChatOptions.builder().topK(current.topK()).topP(current.topP());
    }

    private static Settings validate(int topK, double topP) {
        if (topK < MIN_TOP_K || topK > MAX_TOP_K) {
            throw new IllegalArgumentException(
                    "Top-k must be between " + MIN_TOP_K + " and " + MAX_TOP_K + ".");
        }
        if (!Double.isFinite(topP) || topP < 0 || topP > 1) {
            throw new IllegalArgumentException("Top-p must be between 0 and 1.");
        }
        return new Settings(topK, topP);
    }

    private void write(Settings settings) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "generation-settings-", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(settings), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private record StoredSettings(Integer topK, Double topP) {
    }

    /**
     * Supported top-k and top-p values for Ollama requests.
     *
     * @param topK token candidate limit from 1 to 1,000
     * @param topP nucleus sampling threshold from 0 to 1
     */
    public record Settings(int topK, double topP) {
        /**
         * Returns the existing Ollama defaults used when no saved values are present.
         *
         * @return default generation settings
         */
        public static Settings defaults() {
            return new Settings(DEFAULT_TOP_K, DEFAULT_TOP_P);
        }
    }
}
