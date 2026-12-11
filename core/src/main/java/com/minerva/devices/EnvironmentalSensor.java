package com.minerva.devices;

/**
 * A readable environmental sensor, independent of its hardware transport.
 */
@FunctionalInterface
public interface EnvironmentalSensor {
    /**
     * Reads a complete sensor measurement.
     *
     * @return temperature, pressure and relative humidity
     */
    Measurement readMeasurement();

    /**
     * One BME280 measurement in SI units.
     *
     * @param temperatureCelsius temperature in degrees Celsius
     * @param pressurePascals pressure in pascals
     * @param relativeHumidityPercent relative humidity in percent
     */
    record Measurement(float temperatureCelsius, float pressurePascals, float relativeHumidityPercent) {
    }
}
