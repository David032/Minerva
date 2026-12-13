package com.minerva.devices;

import com.minerva.tools.gpio.Bme280Tools;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Configures hardware-backed or unavailable GPIO devices from application settings.
 */
@Configuration
class GpioConfiguration {
    /**
     * Creates the configured Pi4J device provider.
     *
     * @param hardwareConfigurationStore saved device selections and backlight state
     * @param i2cBus configured I2C bus
     * @param i2cAddress configured BME280 address in decimal or hexadecimal notation
     * @param displayHeight configured ST7789 display height
     * @param dotstarLedCount configured number of Dotstar LEDs
     * @return the shared hardware provider
     * @throws IOException if the saved hardware configuration cannot be read
     */
    @Bean(destroyMethod = "close")
    GpioDeviceProvider gpioDeviceProvider(
            HardwareConfigurationStore hardwareConfigurationStore,
            @Value("${minerva.gpio.i2c.bus:1}") int i2cBus,
            @Value("${minerva.gpio.i2c.address:0x76}") String i2cAddress,
            @Value("${minerva.braincraft.display.height:240}") int displayHeight,
            @Value("${minerva.braincraft.dotstar.led-count:3}") int dotstarLedCount
    ) throws IOException {
        var settings = hardwareConfigurationStore.load();
        return new Pi4jGpioDeviceProvider(settings.bme280Enabled(), settings.displayEnabled(),
                settings.dotstarEnabled(), settings.backlightEnabled(), i2cBus, Integer.decode(i2cAddress),
                displayHeight, dotstarLedCount);
    }

    /**
     * Creates the BME280 tools for assistant tool registration.
     *
     * @param provider the configured GPIO device provider
     * @return the BME280 tool facade
     */
    @Bean
    Bme280Tools bme280Tools(GpioDeviceProvider provider) {
        return new Bme280Tools(provider.bme280Sensor());
    }

    /**
     * Creates a hardware-independent BrainCraft HAT facade.
     *
     * @param provider the configured GPIO device provider
     * @return the HAT facade
     */
    @Bean
    BraincraftHat braincraftHat(GpioDeviceProvider provider) {
        return new BraincraftHat(provider.braincraftDisplay(), provider.braincraftDotstar());
    }
}
