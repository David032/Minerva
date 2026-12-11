package com.minerva.devices;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class Pi4jGpioDeviceProviderTests {

    @Test
    void doesNotInitialisePi4jWhenHardwareIsDisabled() {
        var provider = new Pi4jGpioDeviceProvider(false, 1, 0x76, 240, 3);

        assertFalse(provider.bme280Sensor().isPresent());
        assertFalse(provider.braincraftDisplay().isPresent());
        assertFalse(provider.braincraftDotstar().isPresent());
        provider.close();
    }

    @Test
    void validatesHardwareConfiguration() {
        assertThrows(IllegalArgumentException.class,
                () -> new Pi4jGpioDeviceProvider(false, -1, 0x76, 240, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new Pi4jGpioDeviceProvider(false, 1, 0x80, 240, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new Pi4jGpioDeviceProvider(false, 1, 0x76, 321, 3));
        assertThrows(IllegalArgumentException.class,
                () -> new Pi4jGpioDeviceProvider(false, 1, 0x76, 240, 0));
    }
}
