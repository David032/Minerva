package com.minerva.api;

import com.minerva.core.personality.IdentityStore;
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
class IdentityControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exposesPersistsAndResetsIdentityWithoutGivingItTheProductName() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        var service = new IdentityService(store,
                new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json")),
                new BraincraftHat(Optional.empty(), Optional.empty()), 1);
        var controller = new IdentityController(store, service);

        assertEquals("????????", controller.identity().displayName());
        var saved = controller.save(new IdentityController.IdentityRequest("Rowan", "she/her", "#227744"));
        assertEquals("Rowan", saved.displayName());
        assertEquals("she/her", saved.pronouns());
        assertEquals("#227744", saved.colour());
        assertThrows(IllegalArgumentException.class,
                () -> controller.save(new IdentityController.IdentityRequest("Resonant", "", "#227744")));
        assertEquals("????????", controller.reset().displayName());
    }
}
