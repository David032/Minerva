package com.minerva.api;

import com.minerva.core.generation.GenerationSettingsStore;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ui.ExtendedModelMap;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class GenerationSettingsControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exposesDefaultsAndPageValues() throws IOException {
        var controller = new GenerationSettingsController(
                new GenerationSettingsStore(temporaryDirectory.resolve("settings.json")));
        var model = new ExtendedModelMap();

        assertEquals("generation-settings", controller.page(model));
        assertEquals(GenerationSettingsStore.Settings.defaults(), model.getAttribute("settings"));
        assertEquals(80, model.getAttribute("defaultTopK"));
        assertEquals(0.95, model.getAttribute("defaultTopP"));
        assertEquals(GenerationSettingsStore.Settings.defaults(), controller.settings());
    }

    @Test
    void partiallyUpdatesAndRejectsInvalidApiValues() throws IOException {
        var controller = new GenerationSettingsController(
                new GenerationSettingsStore(temporaryDirectory.resolve("settings.json")));

        var updated = controller.update(new GenerationSettingsController.SettingsUpdate(null, 0.35));

        assertEquals(new GenerationSettingsStore.Settings(80, 0.35), updated);
        var exception = assertThrows(IllegalArgumentException.class,
                () -> controller.update(new GenerationSettingsController.SettingsUpdate(0, null)));
        var response = controller.badRequest(exception);
        assertEquals(400, response.getStatusCode().value());
        assertTrue(response.getBody().error().contains("Top-k"));
    }
}
