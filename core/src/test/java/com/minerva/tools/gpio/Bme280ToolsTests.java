package com.minerva.tools.gpio;

import com.minerva.devices.EnvironmentalSensor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class Bme280ToolsTests {

    @Test
    void formatsSensorReadingsWithUnits() {
        var sensor = Optional.<EnvironmentalSensor>of(() ->
                new EnvironmentalSensor.Measurement(21.5f, 101325.0f, 48.25f));
        var tools = new Bme280Tools(sensor);

        assertEquals("21.50 °C", tools.getTemperature());
        assertEquals("101325.00 Pa", tools.getPressure());
        assertEquals("48.25%", tools.getHumidity());
    }

    @Test
    void reportsWhenHardwareIsUnavailable() {
        var tools = new Bme280Tools(Optional.empty());

        assertEquals("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.",
                tools.getTemperature());
        assertEquals("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.",
                tools.getPressure());
        assertEquals("BME280 sensor unavailable; GPIO hardware is disabled or the sensor was not detected.",
                tools.getHumidity());
    }

    @Test
    void surfacesSensorReadFailures() {
        var tools = new Bme280Tools(Optional.of(() -> {
            throw new IllegalStateException("I2C read failed");
        }));

        var exception = assertThrows(IllegalStateException.class, tools::getTemperature);
        assertEquals("I2C read failed", exception.getMessage());
    }
}
