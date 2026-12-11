package com.minerva.devices;

import com.minerva.tools.gpio.Bme280Tools;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Tag("Unit")
class GpioConfigurationTests {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GpioConfiguration.class);

    @Test
    void registersHardwareIndependentBeansByDefault() {
        contextRunner.run(context -> {
            assertNotNull(context.getBean(Bme280Tools.class));
            var hat = context.getBean(BraincraftHat.class);
            assertFalse(hat.isDisplayAvailable());
            assertFalse(hat.areDotstarsAvailable());
        });
    }
}
