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

    private static HardwareConfigurationStore.Settings load(HardwareConfigurationStore store) {
        try {
            return store.load();
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }
}
