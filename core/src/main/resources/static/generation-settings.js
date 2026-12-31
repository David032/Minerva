(() => {
    const form = document.getElementById("generation-settings-form");
    const topK = document.getElementById("generation-top-k");
    const topP = document.getElementById("generation-top-p");
    const reset = document.getElementById("generation-settings-reset");
    const status = document.getElementById("generation-settings-status");

    if (!form || !topK || !topP || !reset || !status) {
        return;
    }

    [topK, topP].forEach(input => {
        input.dataset.savedValue = input.value;
    });

    async function save(values, changedInputs) {
        [topK, topP].forEach(input => {
            input.disabled = true;
        });
        changedInputs.forEach(input => input.removeAttribute("aria-invalid"));
        reset.disabled = true;
        try {
            const response = await fetch("/api/generation-settings", {
                method: "PATCH",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify(values)
            });
            const result = await response.json().catch(() => ({}));
            if (!response.ok) {
                throw new Error(result.error || "Could not save generation settings.");
            }
            topK.value = result.topK;
            topP.value = result.topP;
            topK.dataset.savedValue = result.topK;
            topP.dataset.savedValue = result.topP;
            status.className = "notice success";
            status.textContent = "Generation settings saved. Future foreground and heartbeat responses will use these values.";
        } catch (error) {
            changedInputs.forEach(input => {
                input.value = input.dataset.savedValue;
                input.setAttribute("aria-invalid", "true");
            });
            status.className = "notice error";
            status.textContent = error.message || "Could not save generation settings.";
        } finally {
            [topK, topP].forEach(input => {
                input.disabled = false;
            });
            reset.disabled = false;
        }
    }

    function saveChangedInput(input, key) {
        if (!input.reportValidity()) {
            input.setAttribute("aria-invalid", "true");
            status.className = "notice error";
            status.textContent = `Enter a valid ${key === "topK" ? "top-k" : "top-p"} value.`;
            return;
        }
        const value = input.valueAsNumber;
        save({ [key]: value }, [input]);
    }

    topK.addEventListener("change", () => saveChangedInput(topK, "topK"));
    topP.addEventListener("change", () => saveChangedInput(topP, "topP"));
    reset.addEventListener("click", () => {
        topK.value = form.dataset.defaultTopK;
        topP.value = form.dataset.defaultTopP;
        save({ topK: topK.valueAsNumber, topP: topP.valueAsNumber }, [topK, topP]);
    });
})();
