package com.minerva.advisors;

import com.minerva.devices.BraincraftHat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;

import java.io.IOException;
import java.util.Objects;

/**
 * Shows model-call activity directly on the BrainCraft HAT Dotstar LEDs.
 */
public class BraincraftHatAdvisor implements BaseAdvisor {
    private static final int ACTIVE_BRIGHTNESS = 12;
    private static final int ACTIVE_RED = 0;
    private static final int ACTIVE_GREEN = 64;
    private static final int ACTIVE_BLUE = 255;

    private final BraincraftHat braincraftHat;
    private final int ledCount;
    private final Logger logger = LoggerFactory.getLogger(BraincraftHatAdvisor.class);

    /**
     * Creates an advisor for the configured BrainCraft HAT Dotstar strip.
     *
     * @param braincraftHat facade for the HAT peripherals
     * @param ledCount number of configured Dotstar LEDs
     */
    public BraincraftHatAdvisor(BraincraftHat braincraftHat, int ledCount) {
        this.braincraftHat = Objects.requireNonNull(braincraftHat, "braincraftHat");
        if (ledCount < 1) {
            throw new IllegalArgumentException("The configured Dotstar LED count must be positive.");
        }
        this.ledCount = ledCount;
        if (!braincraftHat.areDotstarsAvailable()) {
            logger.info("BrainCraft HAT Dotstar LEDs are unavailable; activity indication is disabled.");
        }
    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        return chatClientRequest;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        setActivity(true);
        try {
            return callAdvisorChain.nextCall(chatClientRequest);
        } finally {
            setActivity(false);
        }
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        return chatClientResponse;
    }

    @Override
    public int getOrder() {
        return 0;
    }

    private void setActivity(boolean active) {
        if (!braincraftHat.areDotstarsAvailable()) {
            return;
        }

        int brightness = active ? ACTIVE_BRIGHTNESS : 0;
        int red = active ? ACTIVE_RED : 0;
        int green = active ? ACTIVE_GREEN : 0;
        int blue = active ? ACTIVE_BLUE : 0;
        try {
            for (int index = 0; index < ledCount; index++) {
                braincraftHat.setDotstar(index, brightness, red, green, blue);
            }
            braincraftHat.showDotstars();
        } catch (IOException | RuntimeException exception) {
            logger.warn("Unable to update BrainCraft HAT activity LEDs.", exception);
        }
    }
}
