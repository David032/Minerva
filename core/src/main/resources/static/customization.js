const customizationOptions = {
    palette: new Set(["forest", "ocean", "rose", "midnight", "gothic", "cyberpunk", "futuristic",
        "occult", "grimdark", "dark"]),
    layout: new Set(["compact", "comfortable", "wide"]),
    typography: new Set(["system", "serif", "mono"])
};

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
    } catch (error) {
        console.error("Could not apply Minerva's saved appearance settings", error);
    }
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
