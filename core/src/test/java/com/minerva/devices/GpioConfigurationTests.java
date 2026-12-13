package com.minerva.devices;

import com.minerva.tools.gpio.Bme280Tools;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Tag("Unit")
class GpioConfigurationTests {
    @TempDir
    Path temporaryDirectory;

    private ApplicationContextRunner contextRunner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(GpioConfiguration.class)
                .withBean(HardwareConfigurationStore.class,
                        () -> new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json")));
    }

    @Test
    void registersHardwareIndependentBeansByDefault() {
        contextRunner().run(context -> {
            assertNotNull(context.getBean(Bme280Tools.class));
            var hat = context.getBean(BraincraftHat.class);
            assertFalse(hat.isDisplayAvailable());
            assertFalse(hat.areDotstarsAvailable());
            assertFalse(hat.isBacklightAvailable());
        });
    }
}
