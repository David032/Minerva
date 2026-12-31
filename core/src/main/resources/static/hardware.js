(() => {
    const devicesForm = document.getElementById("hardware-devices-form");
    const devicesStatus = document.getElementById("hardware-devices-status");
    const backlight = document.getElementById("backlight-enabled");
    const backlightStatus = document.getElementById("backlight-status");
    const brightnessForm = document.getElementById("led-brightness-form");
    const brightness = document.getElementById("led-brightness");
    const brightnessValue = document.getElementById("led-brightness-value");
    const brightnessStatus = document.getElementById("led-brightness-status");

    if (brightness && brightnessValue) {
        brightness.addEventListener("input", () => {
            brightnessValue.value = brightness.value;
            brightnessValue.textContent = brightness.value;
        });
    }

    if (brightnessForm && brightness && brightnessValue && brightnessStatus) {
        brightnessForm.addEventListener("submit", async event => {
            event.preventDefault();
            const previous = brightness.dataset.savedValue || brightness.value;
            brightness.disabled = true;
            brightnessStatus.className = "notice";
            brightnessStatus.textContent = "Saving LED brightness…";
            try {
                const response = await fetch("/api/hardware/led-brightness", {
                    method: "POST",
                    headers: {"Content-Type": "application/json"},
                    body: JSON.stringify({brightness: Number(brightness.value)})
                });
                const result = await response.json();
                if (!response.ok) {
                    throw new Error(result.error || "Could not save Dotstar brightness.");
                }
                brightness.value = String(result.ledBrightness);
                brightness.dataset.savedValue = String(result.ledBrightness);
                brightnessValue.value = String(result.ledBrightness);
                brightnessValue.textContent = String(result.ledBrightness);
                brightnessStatus.className = "notice success";
                brightnessStatus.textContent = result.dotstarAvailable
                    ? "LED brightness saved and applied."
                    : "LED brightness saved; it will apply when the LEDs are available.";
            } catch (error) {
                brightness.value = previous;
                brightnessValue.value = previous;
                brightnessValue.textContent = previous;
                brightnessStatus.className = "notice error";
                brightnessStatus.textContent = error.message || "Could not save Dotstar brightness.";
            } finally {
                brightness.disabled = false;
            }
        });
    }

    if (devicesForm && devicesStatus) {
        devicesForm.addEventListener("submit", async event => {
            event.preventDefault();
            const values = new FormData(devicesForm);
            const selection = {
                bme280Enabled: values.has("bme280Enabled"),
                displayEnabled: values.has("displayEnabled"),
                dotstarEnabled: values.has("dotstarEnabled")
            };
            try {
                const response = await fetch("/api/hardware/devices", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify(selection)
                });
                if (!response.ok) {
                    throw new Error("Could not save hardware selections.");
                }
                devicesStatus.className = "notice success";
                devicesStatus.textContent = "Selections saved. Restart Resonant to apply device changes.";
            } catch (error) {
                devicesStatus.className = "notice error";
                devicesStatus.textContent = error.message;
            }
        });
    }

    if (backlight && backlightStatus) {
        backlight.addEventListener("change", async () => {
            const requestedState = backlight.checked;
            backlight.disabled = true;
            try {
                const response = await fetch("/api/hardware/backlight", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({ enabled: requestedState })
                });
                const result = await response.json();
                if (!response.ok) {
                    throw new Error(result.error || "Could not change the BrainCraft HAT backlight.");
                }
                backlight.checked = result.backlightOn;
                backlightStatus.className = "notice success";
                backlightStatus.textContent = `Backlight ${result.backlightOn ? "on" : "off"}.`;
            } catch (error) {
                backlight.checked = !requestedState;
                backlightStatus.className = "notice error";
                backlightStatus.textContent = error.message;
            } finally {
                backlight.disabled = false;
            }
        });
    }
})();
