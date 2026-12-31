package com.minerva.devices;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class HardwareConfigurationStoreTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void usesTheLegacyGlobalChoiceOnlyForFirstRunDefaults() {
        var disabled = new HardwareConfigurationStore(temporaryDirectory.resolve("disabled.json"));
        var legacyEnabled = new HardwareConfigurationStore(temporaryDirectory.resolve("enabled.json"), true);

        assertEquals(new HardwareConfigurationStore.Settings(false, false, false, true), load(disabled));
        assertEquals(new HardwareConfigurationStore.Settings(true, true, true, true), load(legacyEnabled));
    }

    @Test
    void savedDeviceSelectionsOverrideLegacyDefaults() throws IOException {
        Path path = temporaryDirectory.resolve("hardware.json");
        var settings = new HardwareConfigurationStore.Settings(false, true, false, false);
        var store = new HardwareConfigurationStore(path, true);

        store.save(settings);

        assertEquals(settings, new HardwareConfigurationStore(path, false).load());
    }

    @Test
    void reportsCorruptSavedConfiguration() throws IOException {
        Path path = temporaryDirectory.resolve("hardware.json");
        Files.writeString(path, "{ not-json");

        assertThrows(IOException.class, () -> new HardwareConfigurationStore(path).load());
    }

    @Test
    void preservesLegacySettingsAndUsesASeparateDefaultDotstarBrightness() throws IOException {
        Path path = temporaryDirectory.resolve("legacy-hardware.json");
        Files.writeString(path, """
                {"bme280Enabled":true,"displayEnabled":false,"dotstarEnabled":true,"backlightEnabled":false}
                """);

        var settings = new HardwareConfigurationStore(path).load();

        assertEquals(new HardwareConfigurationStore.Settings(true, false, true, false, 6), settings);
    }

    @Test
    void savesDotstarBrightnessWithoutChangingBacklightState() throws IOException {
        Path path = temporaryDirectory.resolve("hardware.json");
        var store = new HardwareConfigurationStore(path);
        var initial = new HardwareConfigurationStore.Settings(false, true, true, false);
        store.save(initial);

        var updated = initial.withLedBrightness(19);
        store.save(updated);

        assertEquals(19, new HardwareConfigurationStore(path).load().ledBrightness());
        assertEquals(false, new HardwareConfigurationStore(path).load().backlightEnabled());
    }

    @Test
    void rejectsBrightnessOutsideTheDotstarHardwareRange() {
        var settings = new HardwareConfigurationStore.Settings(false, false, true, true);

        assertThrows(IllegalArgumentException.class, () -> settings.withLedBrightness(32));
        assertThrows(IllegalArgumentException.class, () -> settings.withLedBrightness(-1));
    }

    private static HardwareConfigurationStore.Settings load(HardwareConfigurationStore store) {
        try {
            return store.load();
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }
}
