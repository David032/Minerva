const customizationOptions = {
    palette: new Set(["forest", "ocean", "rose", "midnight", "gothic", "cyberpunk", "futuristic",
        "occult", "grimdark", "dark"]),
    layout: new Set(["compact", "comfortable", "wide"]),
    typography: new Set(["system", "serif", "mono"])
};
let proactiveMessagingSavePending = false;
const companionTitleTemplate = document.title;

async function applyResonantCustomization() {
    try {
        const response = await fetch("/api/customization");
        if (!response.ok) {
            throw new Error(`Request failed (${response.status})`);
        }
        const settings = await response.json();
        for (const [name, allowed] of Object.entries(customizationOptions)) {
            if (!allowed.has(settings[name])) {
                throw new Error(`Unsupported ${name} value from the customization endpoint.`);
            }
            document.body.dataset[name] = settings[name];
        }
        const proactiveToggle = document.getElementById("proactive-messaging-enabled");
        const proactiveStatus = document.getElementById("proactive-messaging-status");
        if (proactiveToggle && !proactiveMessagingSavePending) {
            if (typeof settings.proactiveMessagingEnabled !== "boolean") {
                throw new Error("The customization endpoint did not return a proactive messaging state.");
            }
            proactiveToggle.checked = settings.proactiveMessagingEnabled;
            proactiveToggle.dataset.savedEnabled = String(settings.proactiveMessagingEnabled);
            proactiveToggle.disabled = false;
            if (proactiveStatus && proactiveStatus.dataset.state !== "error") {
                proactiveStatus.textContent = settings.proactiveMessagingEnabled
                    ? "Heartbeat-initiated Discord messages are enabled."
                    : "Heartbeat-initiated Discord messages are disabled.";
            }
        }
    } catch (error) {
        const proactiveStatus = document.getElementById("proactive-messaging-status");
        if (proactiveStatus) {
            proactiveStatus.className = "notice error";
            proactiveStatus.textContent = "Saved Discord messaging settings could not be loaded.";
        }
        console.error("Could not apply Resonant's saved appearance settings", error);
    }
}

async function saveProactiveMessagingPreference(toggle, status) {
    const previous = toggle.dataset.savedEnabled === "true";
    proactiveMessagingSavePending = true;
    toggle.disabled = true;
    status.dataset.state = "";
    status.className = "notice";
    status.textContent = "Saving Discord messaging preference…";
    try {
        const response = await fetch("/api/customization/proactive-messaging", {
            method: "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify({enabled: toggle.checked})
        });
        if (!response.ok) {
            throw new Error(`Request failed (${response.status})`);
        }
        const saved = await response.json();
        if (typeof saved.proactiveMessagingEnabled !== "boolean") {
            throw new Error("The customization endpoint did not confirm the saved state.");
        }
        toggle.checked = saved.proactiveMessagingEnabled;
        toggle.dataset.savedEnabled = String(saved.proactiveMessagingEnabled);
        status.className = "notice success";
        status.textContent = saved.proactiveMessagingEnabled
            ? "Heartbeat-initiated Discord messages are enabled."
            : "Heartbeat-initiated Discord messages are disabled.";
    } catch (error) {
        toggle.checked = previous;
        status.className = "notice error";
        status.dataset.state = "error";
        status.textContent = "Could not save this preference. The previous setting is still in effect.";
        console.error("Could not save Resonant's proactive Discord messaging preference", error);
    } finally {
        proactiveMessagingSavePending = false;
        toggle.disabled = false;
    }
}

const proactiveMessagingToggle = document.getElementById("proactive-messaging-enabled");
const proactiveMessagingStatus = document.getElementById("proactive-messaging-status");
if (proactiveMessagingToggle && proactiveMessagingStatus) {
    proactiveMessagingToggle.addEventListener("change", () =>
        saveProactiveMessagingPreference(proactiveMessagingToggle, proactiveMessagingStatus));
}

async function loadResonantVoices() {
    const select = document.getElementById("voice");
    const status = document.getElementById("voice-status");
    if (!select || !status) {
        return;
    }
    try {
        const response = await fetch("/api/voices");
        if (!response.ok) {
            throw new Error(`Request failed (${response.status})`);
        }
        const choices = await response.json();
        const selected = select.dataset.selectedVoice;
        const voices = [
            ...(choices.present ?? []).map(id => ({id, state: "available"})),
            ...(choices.downloadable ?? []).map(id => ({id, state: "downloadable"}))
        ];
        const unique = new Map(voices.map(voice => [voice.id, voice]));
        if (selected && !unique.has(selected)) {
            unique.set(selected, {id: selected, state: "saved selection"});
        }
        select.replaceChildren();
        for (const voice of unique.values()) {
            const option = document.createElement("option");
            option.value = voice.id;
            option.textContent = `${voice.id} (${voice.state})`;
            option.selected = voice.id === selected;
            select.append(option);
        }
        status.textContent = voices.length > 0
            ? "Choose a voice currently available or downloadable by SimpleVoice."
            : "SimpleVoice has not advertised any voices.";
    } catch (error) {
        status.textContent = "Available voices could not be loaded. The saved voice remains unchanged.";
        console.error("Could not load Resonant's voice choices", error);
    }
}

window.applyResonantCustomization = applyResonantCustomization;

async function applyAssistantIdentity() {
    try {
        const response = await fetch("/api/identity");
        if (!response.ok) {
            throw new Error(`Request failed (${response.status})`);
        }
        const identity = await response.json();
        const name = typeof identity.displayName === "string" && identity.displayName
            ? identity.displayName
            : "????????";
        document.querySelectorAll("[data-companion-name]").forEach(element => {
            element.textContent = name;
        });
        document.querySelectorAll("[data-companion-name-label]").forEach(element => {
            element.textContent = element.dataset.companionNameLabel.replaceAll("{name}", name);
        });
        document.querySelectorAll("[data-companion-name-placeholder]").forEach(element => {
            element.placeholder = element.dataset.companionNamePlaceholder.replaceAll("{name}", name);
        });
        document.title = companionTitleTemplate.replaceAll("????????", name);
        if (typeof identity.colour === "string" && /^#[\da-fA-F]{6}$/.test(identity.colour)) {
            document.documentElement.style.setProperty("--identity-color", identity.colour);
        }
        if (document.body.dataset.identityFormReady !== "true") {
            const nameInput = document.getElementById("identity-name");
            const pronounSelect = document.getElementById("identity-pronouns");
            const customPronouns = document.getElementById("identity-custom-pronouns");
            const colourInput = document.getElementById("identity-colour");
            if (nameInput) nameInput.value = identity.name || "";
            if (pronounSelect && customPronouns) {
                const standard = ["", "they/them", "he/him", "she/her"];
                if (standard.includes(identity.pronouns || "")) {
                    pronounSelect.value = identity.pronouns || "";
                    customPronouns.hidden = true;
                    customPronouns.value = "";
                } else if (identity.pronouns) {
                    pronounSelect.value = "custom";
                    customPronouns.hidden = false;
                    customPronouns.value = identity.pronouns;
                }
                pronounSelect.addEventListener("change", () => {
                    customPronouns.hidden = pronounSelect.value !== "custom";
                    if (customPronouns.hidden) customPronouns.value = "";
                });
            }
            if (colourInput) colourInput.value = identity.colour || "#7C6FFF";
            document.body.dataset.identityFormReady = "true";
        }
    } catch (error) {
        const status = document.getElementById("identity-status");
        if (status) {
            status.className = "notice error";
            status.textContent = "The saved identity could not be loaded.";
        }
        console.error("Could not load the saved companion identity", error);
    }
}

async function saveAssistantIdentity(url, payload, status) {
    status.className = "notice";
    status.textContent = "Saving identity…";
    try {
        const response = await fetch(url, {
            method: "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify(payload)
        });
        const result = await response.json();
        if (!response.ok) {
            throw new Error(result.error || "Could not save identity settings.");
        }
        document.body.dataset.identityFormReady = "";
        await applyAssistantIdentity();
        status.className = "notice success";
        status.textContent = url.endsWith("/reset") ? "Identity reset." : "Identity saved.";
    } catch (error) {
        status.className = "notice error";
        status.textContent = error.message || "Could not save identity settings.";
        console.error("Could not save the companion identity", error);
    }
}

const identityForm = document.getElementById("identity-form");
const identityStatus = document.getElementById("identity-status");
if (identityForm && identityStatus) {
    identityForm.addEventListener("submit", event => {
        event.preventDefault();
        const values = new FormData(identityForm);
        const pronounChoice = values.get("pronouns");
        void saveAssistantIdentity("/api/identity", {
            name: values.get("name"),
            pronouns: pronounChoice === "custom" ? values.get("customPronouns") : pronounChoice,
            colour: values.get("colour")
        }, identityStatus);
    });
    document.getElementById("identity-reset")?.addEventListener("click", () =>
        void saveAssistantIdentity("/api/identity/reset", {}, identityStatus));
}

void applyResonantCustomization();
void loadResonantVoices();
void applyAssistantIdentity();
window.setInterval(() => {
    if (!document.hidden) {
        void applyResonantCustomization();
        void applyAssistantIdentity();
    }
}, 60_000);
