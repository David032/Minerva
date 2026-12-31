package com.minerva.api;

import com.minerva.core.personality.CustomizationStore;
import com.minerva.core.personality.CustomizationTools;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("Unit")
class CustomizationControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void servesSavedAppearanceSettingsToTheUi() throws Exception {
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        new CustomizationTools(store).customize("rose", "wide", "serif", "formal");
        var mockMvc = MockMvcBuilders.standaloneSetup(new CustomizationController(store)).build();

        mockMvc.perform(get("/api/customization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.palette").value("rose"))
                .andExpect(jsonPath("$.layout").value("wide"))
                .andExpect(jsonPath("$.typography").value("serif"));
    }
}
