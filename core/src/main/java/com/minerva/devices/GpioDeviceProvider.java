package com.minerva.devices;

import java.util.Optional;

/**
 * Creates optional GPIO-backed devices while allowing callers to run without hardware.
 */
public interface GpioDeviceProvider extends AutoCloseable {
    /**
     * Returns the BME280 sensor when enabled and detected.
     *
     * @return an available sensor, or empty
     */
    Optional<EnvironmentalSensor> bme280Sensor();

    /**
     * Returns the BrainCraft HAT ST7789 display when enabled and detected.
     *
     * @return an available display, or empty
     */
    Optional<BraincraftHat.Display> braincraftDisplay();

    /**
     * Returns the BrainCraft HAT Dotstar strip when enabled and detected.
     *
     * @return an available strip, or empty
     */
    Optional<BraincraftHat.Dotstar> braincraftDotstar();

    /**
     * Releases device and Pi4J resources.
     */
    @Override
    void close();
}
