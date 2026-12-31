package com.minerva.core.personality;

import com.minerva.devices.IdentityService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Objects;

/**
 * Provides the companion with a bounded tool for saving its personal identity.
 */
@Component
public class IdentityTools {
    private final IdentityStore identityStore;
    private final IdentityService identityService;

    /**
     * Creates the identity tool.
     *
     * @param identityStore reads the current saved identity
     * @param identityService persists identity changes and applies the LED colour
     */
    public IdentityTools(IdentityStore identityStore, IdentityService identityService) {
        this.identityStore = Objects.requireNonNull(identityStore, "identityStore");
        this.identityService = Objects.requireNonNull(identityService, "identityService");
    }

    /**
     * Saves an evidence-based name, pronouns or identity colour without changing omitted values.
     *
     * @param name new personal name, or blank to keep the current name
     * @param pronouns one of they/them, he/him, she/her, it/its, a safe custom choice, or blank to keep current
     * @param colour six-digit RGB colour, or blank to keep the current colour
     * @param evidence concise durable personality and interest evidence supporting the change
     * @return a confirmation describing only successfully persisted changes
     * @throws IllegalArgumentException if evidence is missing or a value is unsupported
     * @throws IOException if identity settings cannot be read or saved
     */
    @Tool(description = "Save your own personal identity independently of Resonant, the software product. "
            + "Use only after reviewing stable personality evidence, sustained interests and recorded opinions; "
            + "do not infer a name from a brief mood or a single conversation. Set a name only when you can "
            + "explain a durable, personally meaningful reason. Do not rename yourself merely to please the user. "
            + "Pronouns may be they/them, he/him, she/her, it/its, or a safe custom choice. Colour must be #RRGGBB. "
            + "Pass blank for any field that should stay unchanged, and supply concise supporting evidence. "
            + "A saved identity is reversible from the Resonant settings page. Confirm only saved changes.")
    public String chooseIdentity(String name, String pronouns, String colour, String evidence) throws IOException {
        var current = identityStore.load();
        boolean nameRequested = name != null && !name.isBlank();
        boolean pronounsRequested = pronouns != null && !pronouns.isBlank();
        boolean colourRequested = colour != null && !colour.isBlank();
        if (!nameRequested && !pronounsRequested && !colourRequested) {
            return "No identity changes were requested.";
        }
        if (evidence == null || evidence.trim().length() < 40) {
            throw new IllegalArgumentException(
                    "Provide at least 40 characters of durable personality or interest evidence.");
        }
        String savedName = nameRequested ? name.trim() : current.name();
        String savedPronouns = pronounsRequested ? pronouns.trim() : current.pronouns();
        String savedColour = colourRequested ? colour.trim() : current.colour();
        if (savedName.equals(current.name())
                && savedPronouns.equals(current.pronouns())
                && savedColour.equalsIgnoreCase(current.colour())) {
            return "No identity changes were made; the requested values already match the saved identity.";
        }
        var saved = identityService.save(savedName, savedPronouns, savedColour);
        return "Saved identity changes: " + describeChanges(current, saved) + ".";
    }

    private static String describeChanges(IdentityStore.Identity before, IdentityStore.Identity after) {
        var changes = new java.util.ArrayList<String>();
        if (!Objects.equals(before.name(), after.name())) {
            changes.add("personal name");
        }
        if (!Objects.equals(before.pronouns(), after.pronouns())) {
            changes.add("pronouns");
        }
        if (!Objects.equals(before.colour(), after.colour())) {
            changes.add("identity colour");
        }
        return String.join(", ", changes);
    }
}
