const customizationOptions = {
    palette: new Set(["forest", "ocean", "rose", "midnight", "gothic", "cyberpunk", "futuristic",
        "occult", "grimdark", "dark"]),
    layout: new Set(["compact", "comfortable", "wide"]),
    typography: new Set(["system", "serif", "mono"])
};
let proactiveMessagingSavePending = false;

async function applyMinervaCustomization() {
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
        console.error("Could not apply Minerva's saved appearance settings", error);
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
        console.error("Could not save Minerva's proactive Discord messaging preference", error);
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

async function loadMinervaVoices() {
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
        console.error("Could not load Minerva's voice choices", error);
    }
}

window.applyMinervaCustomization = applyMinervaCustomization;
void applyMinervaCustomization();
void loadMinervaVoices();
window.setInterval(() => {
    if (!document.hidden) {
        void applyMinervaCustomization();
    }
}, 60_000);
