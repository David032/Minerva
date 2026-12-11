package com.minerva.tools.gpio;

import com.pi4j.Pi4J;
import com.pi4j.context.Context;
import com.pi4j.drivers.sensor.environment.bmx280.Bmx280Driver;
import com.pi4j.io.i2c.I2C;
import com.pi4j.io.i2c.I2CImplementation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;

public class Bme280Tools {
    Bmx280Driver driver;
    boolean enabled = false;
    static final Logger logger = LoggerFactory.getLogger(Bme280Tools.class);

    public Bme280Tools(){
        try {
            Context pi4j = Pi4J.newAutoContext();

            var i2cConfig = I2C.newConfigBuilder(pi4j)
                    .bus(0)
                    .device(0x76)
                    .i2cImplementation(I2CImplementation.DIRECT)
                    .build();
            var i2c = pi4j.create(i2cConfig);
            driver = new Bmx280Driver(i2c);
            enabled = true;
        } catch (Exception ex) {
            logger.warn("Error initializing Bme280Tools");
            logger.error(ex.getMessage());
        }

    }

    @Tool(description = "Returns the temperature in Celsius from a connected environmental sensor")
    String getTemperature(){
        if(enabled){
            var reading = driver.readMeasurement().getTemperature();
            logger.info("Bme280Tools getTemperature called. Reading temperature: {}", reading);
            return String.valueOf(reading);
        } else {
            return "No environmental sensor connected";
        }
    }

    @Tool(description = "Returns the pressure from a connected environmental sensor")
    String getPressure(){
        if(enabled){
            var reading = driver.readMeasurement().getPressure();
            logger.info("Bme280Tools getTemperature called. Reading pressure: {}", reading);
            return String.valueOf(reading);
        } else {
            return "No environmental sensor connected";
        }
    }

    @Tool(description = "Returns the humidity from a connected environmental sensor")
    String getHumidity(){
        if(enabled){
            var reading = driver.readMeasurement().getHumidity();
            logger.info("Bme280Tools getTemperature called. Reading humidity: {}", reading);
            return String.valueOf(reading);
        } else {
            return "No environmental sensor connected";
        }
    }
}
