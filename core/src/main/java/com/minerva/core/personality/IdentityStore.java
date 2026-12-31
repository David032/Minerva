package com.minerva.core.personality;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.minerva.utils.FileManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;

/**
 * Persists the AI's personal identity independently from Resonant's product branding.
 */
@Component
public class IdentityStore {
    public static final String UNNAMED_PLACEHOLDER = "????????";
    public static final String DEFAULT_COLOUR = "#7C6FFF";
    private static final Gson GSON = new Gson();
    private static final Set<String> STANDARD_PRONOUNS = Set.of("they/them", "he/him", "she/her");
    private final Path path;

    /**
     * Creates the store at the local identity settings path.
     *
     * @param fileManager resolves the local settings path
     */
    @Autowired
    public IdentityStore(FileManager fileManager) {
        this(fileManager.getIdentityPath());
    }

    /**
     * Creates a store at an explicit path, primarily for isolated tests.
     *
     * @param path file used to persist identity settings
     */
    public IdentityStore(Path path) {
        this.path = path;
    }

    /**
     * Loads and validates the saved identity, returning an unnamed default when no file exists.
     *
     * @return the current identity
     * @throws IOException if saved identity settings cannot be read or are invalid
     */
    public synchronized Identity load() throws IOException {
        if (Files.notExists(path)) {
            return Identity.defaults();
        }
        try {
            Identity identity = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Identity.class);
            if (identity == null) {
                throw new IOException("Identity settings are empty or invalid.");
            }
            try {
                return validate(identity);
            } catch (IllegalArgumentException exception) {
                throw new IOException("Saved identity settings are invalid.", exception);
            }
        } catch (JsonParseException exception) {
            throw new IOException("Could not read identity settings.", exception);
        }
    }

    /**
     * Saves an independently chosen personal name, pronouns and identity colour.
     *
     * @param name saved personal name, or blank to leave it unset
     * @param pronouns saved pronouns, or blank when none have been selected
     * @param colour six-digit RGB identity colour
     * @return the validated saved identity
     * @throws IllegalArgumentException if a value is unsafe or unsupported
     * @throws IOException if identity settings cannot be read or written
     */
    public synchronized Identity save(String name, String pronouns, String colour) throws IOException {
        Identity updated = validate(new Identity(name, pronouns, colour));
        write(updated);
        return updated;
    }

    /**
     * Clears the personal name and pronouns while restoring the default identity colour.
     *
     * @return the unnamed default identity
     * @throws IOException if identity settings cannot be written
     */
    public synchronized Identity reset() throws IOException {
        Identity defaults = Identity.defaults();
        write(defaults);
        return defaults;
    }

    /**
     * Appends the saved personal identity to an existing prompt without conflating it with the product name.
     *
     * @param prompt the already-composed system prompt
     * @return the prompt with current identity and self-naming guidance
     * @throws IOException if identity settings cannot be read
     */
    public synchronized String appendIdentity(String prompt) throws IOException {
        Identity identity = load();
        String pronouns = identity.pronouns().isBlank()
                ? "No pronouns are set; do not assume any pronouns."
                : identity.pronouns();
        return prompt.replace("{{companion_name}}", identity.displayName())
                .replace("{{companion_pronouns}}", pronouns)
                + "\n\n# Personal identity\n"
                + "The software product is named Resonant; that is not your personal name. Your saved personal name is "
                + identity.displayName() + ". Your saved pronouns are "
                + pronouns + "\n"
                + "If your name is still " + UNNAMED_PLACEHOLDER + ", leave it that way until stable personality, "
                + "sustained interests and recorded opinions support a personally meaningful choice. Use the "
                + "identity tool only for durable, evidence-based changes; do not rename yourself to please the user "
                + "or because of a transient mood. Never use Resonant as your personal name.";
    }

    private static Identity validate(Identity identity) {
        String name = identity.name() == null ? "" : identity.name().trim();
        if (!name.isEmpty() && !name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._'’\\-]{0,63}")) {
            throw new IllegalArgumentException("The personal name must be 1 to 64 safe characters.");
        }
        if ("resonant".equalsIgnoreCase(name)) {
            throw new IllegalArgumentException("Resonant is the software name, not a personal name.");
        }

        String pronouns = identity.pronouns() == null ? "" : identity.pronouns().trim();
        if (!pronouns.isEmpty()) {
            String standard = pronouns.toLowerCase(Locale.ROOT);
            if (STANDARD_PRONOUNS.contains(standard)) {
                pronouns = standard;
            } else if (pronouns.length() > 32
                    || !pronouns.matches("[\\p{L}][\\p{L}\\p{N}./_\\-]{0,31}")) {
                throw new IllegalArgumentException("Pronouns must be a supported choice or a safe custom value.");
            }
        }

        String colour = identity.colour() == null ? DEFAULT_COLOUR : identity.colour().trim();
        if (!colour.matches("#[\\da-fA-F]{6}")) {
            throw new IllegalArgumentException("The identity colour must be a six-digit RGB value.");
        }
        return new Identity(name, pronouns, colour.toUpperCase(Locale.ROOT));
    }

    private void write(Identity identity) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "identity-", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(identity), StandardCharsets.UTF_8);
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
     * Stored personal identity values.
     *
     * @param name personal name, empty until selected
     * @param pronouns selected pronouns, empty until selected
     * @param colour validated six-digit RGB identity colour
     */
    public record Identity(String name, String pronouns, String colour) {
        /**
         * Returns the display name or the required unset-name placeholder.
         *
         * @return the saved name or {@value #UNNAMED_PLACEHOLDER}
         */
        public String displayName() {
            return name == null || name.isBlank() ? UNNAMED_PLACEHOLDER : name;
        }

        /**
         * Returns the first-run identity without inventing a personal name or pronouns.
         *
         * @return the default unnamed identity
         */
        public static Identity defaults() {
            return new Identity("", "", DEFAULT_COLOUR);
        }
    }
}
