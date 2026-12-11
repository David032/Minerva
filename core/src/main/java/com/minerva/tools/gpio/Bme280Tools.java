package com.minerva.tools.gpio;

import com.minerva.devices.EnvironmentalSensor;
import org.springframework.ai.tool.annotation.Tool;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Exposes readings from an optional BME280 environmental sensor.
 */
public class Bme280Tools {
    private final Optional<EnvironmentalSensor> sensor;

    /**
     * Creates sensor tools backed by a physical sensor when one is available.
     *
     * @param sensor the configured sensor, or empty when GPIO hardware is disabled or unavailable
     */
    public Bme280Tools(Optional<EnvironmentalSensor> sensor) {
        this.sensor = Objects.requireNonNull(sensor, "sensor");
    }

    /**
     * Returns the current temperature in degrees Celsius.
     *
     * @return the temperature, or an explicit unavailable status
     */
    @Tool(description = "Read the temperature in degrees Celsius from the connected BME280 environmental sensor")
    public String getTemperature() {
        return sensor.map(device -> String.format(Locale.ROOT, "%.2f °C",
                        device.readMeasurement().temperatureCelsius()))
                .orElse("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.");
    }

    /**
     * Returns the current pressure in pascals.
     *
     * @return the pressure, or an explicit unavailable status
     */
    @Tool(description = "Read the atmospheric pressure in pascals from the connected BME280 environmental sensor")
    public String getPressure() {
        return sensor.map(device -> String.format(Locale.ROOT, "%.2f Pa",
                        device.readMeasurement().pressurePascals()))
                .orElse("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.");
    }

    /**
     * Returns the current relative humidity as a percentage.
     *
     * @return the relative humidity, or an explicit unavailable status
     */
    @Tool(description = "Read the relative humidity as a percentage from the connected BME280 environmental sensor")
    public String getHumidity() {
        return sensor.map(device -> String.format(Locale.ROOT, "%.2f%%",
                        device.readMeasurement().relativeHumidityPercent()))
                .orElse("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.");
    }
}
