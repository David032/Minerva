package com.minerva.devices;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.minerva.utils.FileManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Persists the GPIO devices selected by the operator and the BrainCraft HAT backlight state.
 */
@Component
public class HardwareConfigurationStore {
    private static final Gson GSON = new Gson();
    private final Path path;
    private final boolean legacyGpioDefault;

    /**
     * Creates the store at Minerva's local hardware configuration path.
     *
     * @param fileManager resolves the local settings path
     * @param legacyGpioDefault initial setting used only when no saved configuration exists
     */
    @Autowired
    public HardwareConfigurationStore(
            FileManager fileManager,
            @Value("${minerva.gpio.enabled:false}") boolean legacyGpioDefault
    ) {
        this(fileManager.getHardwareConfigurationPath(), legacyGpioDefault);
    }

    /**
     * Creates a store at an explicit path, primarily for isolated tests.
     *
     * @param path file used to persist hardware configuration
     */
    public HardwareConfigurationStore(Path path) {
        this(path, false);
    }

    HardwareConfigurationStore(Path path, boolean legacyGpioDefault) {
        this.path = path;
        this.legacyGpioDefault = legacyGpioDefault;
    }

    /**
     * Loads the saved configuration, using the legacy GPIO setting only for first-run defaults.
     *
     * @return the selected hardware settings
     * @throws IOException if a saved configuration cannot be read or is invalid
     */
    public synchronized Settings load() throws IOException {
        if (Files.notExists(path)) {
            return Settings.defaults(legacyGpioDefault);
        }
        try {
            Settings settings = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Settings.class);
            if (settings == null) {
                throw new IOException("Hardware configuration is empty or invalid.");
            }
            return settings;
        } catch (JsonParseException exception) {
            throw new IOException("Could not read hardware configuration.", exception);
        }
    }

    /**
     * Saves the selected hardware devices and backlight state.
     *
     * @param settings the configuration to persist
     * @throws IOException if the configuration cannot be written
     */
    public synchronized void save(Settings settings) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "hardware-settings-", ".tmp");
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

    /**
     * User-selected GPIO devices and the desired backlight state.
     *
     * @param bme280Enabled whether the BME280 should be opened on the next start
     * @param displayEnabled whether the BrainCraft display should be opened on the next start
     * @param dotstarEnabled whether the BrainCraft Dotstar LEDs should be opened on the next start
     * @param backlightEnabled whether the BrainCraft display backlight should be on
     */
    public record Settings(
            boolean bme280Enabled,
            boolean displayEnabled,
            boolean dotstarEnabled,
            boolean backlightEnabled
    ) {
        /**
         * Returns first-run defaults, preserving the legacy global GPIO choice when present.
         *
         * @param gpioEnabled the prior global GPIO setting
         * @return default hardware selections
         */
        public static Settings defaults(boolean gpioEnabled) {
            return new Settings(gpioEnabled, gpioEnabled, gpioEnabled, true);
        }

        /**
         * Returns these device selections with an updated backlight state.
         *
         * @param enabled whether the backlight should be on
         * @return updated settings
         */
        public Settings withBacklightEnabled(boolean enabled) {
            return new Settings(bme280Enabled, displayEnabled, dotstarEnabled, enabled);
        }
    }
}
