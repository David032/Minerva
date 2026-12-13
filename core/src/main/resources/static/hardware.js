(() => {
    const devicesForm = document.getElementById("hardware-devices-form");
    const devicesStatus = document.getElementById("hardware-devices-status");
    const backlight = document.getElementById("backlight-enabled");
    const backlightStatus = document.getElementById("backlight-status");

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
                devicesStatus.textContent = "Selections saved. Restart Minerva to apply device changes.";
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
