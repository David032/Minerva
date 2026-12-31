package com.minerva.core.personality;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class CustomizationStoreTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void persistsOnlySupportedSettingsAndKeepsBiographyWhenReset() throws IOException {
        CustomizationStore store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        store.saveBiography("A thoughtful assistant.", "source-hash");

        var saved = store.saveSettings("ocean", "wide", "serif", "formal");
        var withVoice = store.saveSettings("ocean", "wide", "serif", "formal", "en_uk_voice");
        var optedIn = store.saveProactiveMessagingEnabled(true);
        store.saveSettings("rose", "wide", "serif", "formal");
        var reset = store.resetSettings();

        assertEquals("ocean", saved.palette());
        assertEquals("wide", saved.layout());
        assertEquals("serif", saved.typography());
        assertEquals("formal", saved.speakingStyle());
        assertEquals("en_uk_voice", withVoice.voice());
        assertFalse(saved.proactiveMessagingEnabled());
        assertTrue(optedIn.proactiveMessagingEnabled());
        assertEquals("forest", reset.palette());
        assertEquals("comfortable", reset.layout());
        assertEquals(CustomizationStore.DEFAULT_VOICE, reset.voice());
        assertEquals("A thoughtful assistant.", reset.biography());
        assertEquals("source-hash", reset.biographySourceDigest());
        assertTrue(reset.proactiveMessagingEnabled());
    }

    @Test
    void keepsSelectedVoiceWhenOtherSettingsChangeAndLoadsOldFilesWithDefaultVoice() throws IOException {
        Path path = temporaryDirectory.resolve("customization.json");
        CustomizationStore store = new CustomizationStore(path);
        store.saveSettings("forest", "comfortable", "system", "warm", "en_uk_voice");
        store.saveSettings("ocean", "wide", "serif", "formal");

        assertEquals("en_uk_voice", new CustomizationStore(path).load().voice());
        Files.writeString(path, """
                {"palette":"forest","layout":"comfortable","typography":"system","speakingStyle":"warm",
                 "biography":"","biographySourceDigest":""}
                """);
        assertEquals(CustomizationStore.DEFAULT_VOICE, new CustomizationStore(path).load().voice());
        assertFalse(new CustomizationStore(path).load().proactiveMessagingEnabled());
    }

    @Test
    void rejectsUnsafeVoiceIdentifiers() throws IOException {
        CustomizationStore store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));

        assertThrows(IllegalArgumentException.class,
                () -> store.saveSettings("forest", "comfortable", "system", "warm", "voice&other"));
        assertEquals(CustomizationStore.DEFAULT_VOICE, store.load().voice());
    }

    @Test
    void persistsProactiveMessagingOptInAcrossStoreInstances() throws IOException {
        Path path = temporaryDirectory.resolve("customization.json");
        CustomizationStore store = new CustomizationStore(path);

        store.saveProactiveMessagingEnabled(true);

        assertTrue(new CustomizationStore(path).load().proactiveMessagingEnabled());
    }

    @Test
    void reportsProactiveMessagingPersistenceFailures() throws IOException {
        Path path = Files.createDirectory(temporaryDirectory.resolve("customization.json"));
        CustomizationStore store = new CustomizationStore(path);

        assertThrows(IOException.class, () -> store.saveProactiveMessagingEnabled(true));
    }

    @Test
    void rejectsUnlistedAppearanceValuesInsteadOfPersistingArbitraryCss() throws IOException {
        CustomizationStore store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));

        assertThrows(IllegalArgumentException.class,
                () -> store.saveSettings("red; background-image: url(x)", "wide", "system", "warm"));
        assertEquals("forest", store.load().palette());
    }

    @ParameterizedTest
    @ValueSource(strings = {"gothic", "cyberpunk", "futuristic", "occult", "grimdark", "dark"})
    void persistsNewColourPalettes(String palette) throws IOException {
        Path path = temporaryDirectory.resolve("customization.json");
        CustomizationStore store = new CustomizationStore(path);

        store.saveSettings(palette, "comfortable", "system", "warm");

        assertEquals(palette, new CustomizationStore(path).load().palette());
    }

    @Test
    void appendsSpeakingStyleAsAUserPreference() throws IOException {
        CustomizationStore store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        store.saveSettings("forest", "comfortable", "system", "playful");

        String prompt = store.appendSpeakingStyle("Base instructions");

        assertTrue(prompt.contains("<preferred_speaking_style>playful</preferred_speaking_style>"));
        assertTrue(prompt.contains("does not override base instructions"));
    }
}
