package com.minerva.advisors;

import com.minerva.devices.BraincraftHat;
import com.minerva.devices.IdentityService;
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
    private final BraincraftHat braincraftHat;
    private final IdentityService identityService;
    private final int ledCount;
    private final Logger logger = LoggerFactory.getLogger(BraincraftHatAdvisor.class);

    /**
     * Creates an advisor for the configured BrainCraft HAT Dotstar strip.
     *
     * @param braincraftHat facade for the HAT peripherals
     * @param ledCount number of configured Dotstar LEDs
     */
    public BraincraftHatAdvisor(BraincraftHat braincraftHat, int ledCount) {
        this(braincraftHat, null, ledCount);
    }

    /**
     * Creates an advisor that restores the saved identity colour when a model call completes.
     *
     * @param braincraftHat facade for the HAT peripherals
     * @param identityService applies saved colour and brightness
     * @param ledCount number of configured Dotstar LEDs
     */
    public BraincraftHatAdvisor(BraincraftHat braincraftHat, IdentityService identityService, int ledCount) {
        this.braincraftHat = Objects.requireNonNull(braincraftHat, "braincraftHat");
        this.identityService = identityService;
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

        if (identityService != null) {
            identityService.setActivity(active);
            return;
        }

        try {
            for (int index = 0; index < ledCount; index++) {
                braincraftHat.setDotstar(index, active ? 6 : 0, active ? 0 : 0,
                        active ? 64 : 0, active ? 255 : 0);
            }
            braincraftHat.showDotstars();
        } catch (IOException | RuntimeException exception) {
            logger.warn("Unable to update BrainCraft HAT activity LEDs.", exception);
        }
    }
}
