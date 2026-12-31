package com.minerva.core.personality;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class IdentityStoreTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void startsUnnamedWithoutAssumingPronounsAndKeepsIdentityIndependent() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));

        var identity = store.load();

        assertEquals(IdentityStore.UNNAMED_PLACEHOLDER, identity.displayName());
        assertEquals("", identity.pronouns());
        assertEquals(IdentityStore.DEFAULT_COLOUR, identity.colour());
    }

    @Test
    void persistsStandardAndCustomPronounsAndValidatedColour() throws IOException {
        Path path = temporaryDirectory.resolve("identity.json");
        var store = new IdentityStore(path);

        store.save(" Rowan ", "THEY/THEM", "#abcdef");
        var standard = new IdentityStore(path).load();
        store.save("Rowan", "xe/xem", "#11aa22");
        var custom = new IdentityStore(path).load();

        assertEquals("Rowan", standard.name());
        assertEquals("they/them", standard.pronouns());
        assertEquals("#ABCDEF", standard.colour());
        assertEquals("xe/xem", custom.pronouns());
        assertEquals("#11AA22", custom.colour());
    }

    @Test
    void rejectsUnsafeNamesPronounsAndCssColoursWithoutChangingSavedIdentity() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        store.save("Rowan", "they/them", "#123456");

        assertThrows(IllegalArgumentException.class, () -> store.save("<script>", "they/them", "#123456"));
        assertThrows(IllegalArgumentException.class, () -> store.save("Rowan", "they them", "#123456"));
        assertThrows(IllegalArgumentException.class,
                () -> store.save("Rowan", "they/them", "red; background:url(x)"));

        assertEquals("Rowan", store.load().name());
        assertEquals("they/them", store.load().pronouns());
        assertEquals("#123456", store.load().colour());
    }

    @Test
    void reportsCorruptIdentityFileInsteadOfReplacingIt() throws IOException {
        Path path = temporaryDirectory.resolve("identity.json");
        Files.writeString(path, "{ not-json");
        var store = new IdentityStore(path);

        assertThrows(IOException.class, store::load);
        assertTrue(Files.readString(path).contains("not-json"));
    }

    @Test
    void resetsToTheExactUnsetNamePlaceholder() throws IOException {
        Path path = temporaryDirectory.resolve("identity.json");
        var store = new IdentityStore(path);
        store.save("Rowan", "she/her", "#123456");

        var reset = store.reset();

        assertEquals("????????", reset.displayName());
        assertEquals("", reset.pronouns());
        assertEquals(IdentityStore.DEFAULT_COLOUR, reset.colour());
    }

    @Test
    void appendsSavedIdentityAndUsesPlaceholderUntilNamed() throws IOException {
        var store = new IdentityStore(temporaryDirectory.resolve("identity.json"));

        String unnamedPrompt = store.appendIdentity(
                "You are {{assistant_name}}; pronouns: {{assistant_pronouns}}.");
        store.save("Rowan", "", "#123456");
        String namedPrompt = store.appendIdentity(
                "You are {{assistant_name}}; pronouns: {{assistant_pronouns}}.");

        assertTrue(unnamedPrompt.startsWith("You are ????????; pronouns: No pronouns are set"));
        assertTrue(unnamedPrompt.contains("Never use Resonant as your personal name."));
        assertTrue(namedPrompt.startsWith("You are Rowan; pronouns: No pronouns are set"));
    }
}
