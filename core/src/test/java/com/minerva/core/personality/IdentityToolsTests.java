package com.minerva.core.personality;

import com.minerva.devices.BraincraftHat;
import com.minerva.devices.HardwareConfigurationStore;
import com.minerva.devices.IdentityService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class IdentityToolsTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void onlyConfirmsPersistedEvidenceSupportedIdentityChanges() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        var service = new IdentityService(store,
                new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json")),
                new BraincraftHat(Optional.empty(), Optional.empty()), 1);
        var tools = new IdentityTools(store, service);
        String evidence = "Long-running interest records and repeated personality notes support this name.";

        String result = tools.chooseIdentity("Rowan", "they/them", "#334455", evidence);

        assertEquals("Saved identity changes: personal name, pronouns, identity colour.", result);
        assertEquals("Rowan", store.load().name());
        assertEquals("they/them", store.load().pronouns());
        assertEquals("#334455", store.load().colour());
    }

    @Test
    void rejectsUnsupportedOrEvidenceFreeIdentityChangesWithoutSaving() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        var service = new IdentityService(store,
                new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json")),
                new BraincraftHat(Optional.empty(), Optional.empty()), 1);
        var tools = new IdentityTools(store, service);

        assertThrows(IllegalArgumentException.class, () -> tools.chooseIdentity("Rowan", "", "", "too short"));
        assertThrows(IllegalArgumentException.class, () -> tools.chooseIdentity(
                "Resonant", "", "", "Stable evidence is required to support a personal name."));
        assertEquals(IdentityStore.UNNAMED_PLACEHOLDER, store.load().displayName());
    }
}
