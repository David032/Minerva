package com.minerva.devices;

import com.minerva.core.personality.IdentityStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Objects;

/**
 * Applies the saved AI identity colour and configured brightness to the BrainCraft HAT LEDs.
 */
@Component
public class IdentityService {
    private static final Logger LOGGER = LoggerFactory.getLogger(IdentityService.class);
    private final IdentityStore identityStore;
    private final HardwareConfigurationStore hardwareConfigurationStore;
    private final BraincraftHat braincraftHat;
    private final int ledCount;

    /**
     * Creates the identity and Dotstar integration.
     *
     * @param identityStore saved AI identity
     * @param hardwareConfigurationStore saved LED brightness
     * @param braincraftHat available BrainCraft HAT peripherals
     * @param ledCount configured Dotstar LED count
     */
    @Autowired
    public IdentityService(
            IdentityStore identityStore,
            HardwareConfigurationStore hardwareConfigurationStore,
            BraincraftHat braincraftHat,
            @Value("${minerva.braincraft.dotstar.led-count:3}") int ledCount
    ) {
        this.identityStore = Objects.requireNonNull(identityStore, "identityStore");
        this.hardwareConfigurationStore = Objects.requireNonNull(
                hardwareConfigurationStore, "hardwareConfigurationStore");
        this.braincraftHat = Objects.requireNonNull(braincraftHat, "braincraftHat");
        if (ledCount < 1) {
            throw new IllegalArgumentException("The configured Dotstar LED count must be positive.");
        }
        this.ledCount = ledCount;
    }

    /**
     * Persists identity settings and applies their colour to available LEDs.
     *
     * @param name optional personal name
     * @param pronouns optional pronouns
     * @param colour six-digit RGB identity colour
     * @return the saved identity
     * @throws IOException if identity settings cannot be saved
     */
    public IdentityStore.Identity save(String name, String pronouns, String colour) throws IOException {
        IdentityStore.Identity saved = identityStore.save(name, pronouns, colour);
        apply(saved, false);
        return saved;
    }

    /**
     * Resets identity fields and applies the default identity colour.
     *
     * @return the reset identity
     * @throws IOException if identity settings cannot be saved
     */
    public IdentityStore.Identity reset() throws IOException {
        IdentityStore.Identity saved = identityStore.reset();
        apply(saved, false);
        return saved;
    }

    /**
     * Reapplies the saved identity colour using the current hardware brightness setting.
     */
    public void applySavedIdentity() {
        try {
            apply(identityStore.load(), false);
        } catch (IOException exception) {
            LOGGER.warn("Could not load identity settings for the BrainCraft HAT LEDs.", exception);
        }
    }

    /**
     * Displays model activity in blue and restores the identity colour when processing ends.
     *
     * @param active whether a model call is currently running
     */
    public void setActivity(boolean active) {
        try {
            apply(identityStore.load(), active);
        } catch (IOException exception) {
            LOGGER.warn("Could not load identity settings for the BrainCraft HAT LEDs.", exception);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void applyAtStartup() {
        applySavedIdentity();
    }

    private void apply(IdentityStore.Identity identity, boolean active) {
        if (!braincraftHat.areDotstarsAvailable()) {
            return;
        }
        try {
            int brightness = hardwareConfigurationStore.load().ledBrightness();
            int red = active ? 0 : Integer.parseInt(identity.colour().substring(1, 3), 16);
            int green = active ? 64 : Integer.parseInt(identity.colour().substring(3, 5), 16);
            int blue = active ? 255 : Integer.parseInt(identity.colour().substring(5, 7), 16);
            for (int index = 0; index < ledCount; index++) {
                braincraftHat.setDotstar(index, brightness, red, green, blue);
            }
            braincraftHat.showDotstars();
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Unable to apply the AI identity to BrainCraft HAT LEDs.", exception);
        }
    }
}
