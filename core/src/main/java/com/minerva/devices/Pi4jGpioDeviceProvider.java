package com.minerva.devices;

import com.pi4j.Pi4J;
import com.pi4j.context.Context;
import com.pi4j.drivers.display.graphics.GraphicsDisplay;
import com.pi4j.drivers.display.graphics.PixelFormat;
import com.pi4j.drivers.display.graphics.st7789.St7789Driver;
import com.pi4j.drivers.sensor.environment.bmx280.Bmx280Driver;
import com.pi4j.io.gpio.digital.DigitalOutput;
import com.pi4j.io.gpio.digital.DigitalState;
import com.pi4j.io.i2c.I2C;
import com.pi4j.io.i2c.I2CImplementation;
import com.pi4j.io.spi.Spi;
import com.pi4j.io.spi.SpiMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pi4J FFM implementation for the Pi 5 GPIO, I2C and SPI peripherals on a BrainCraft HAT.
 */
public class Pi4jGpioDeviceProvider implements GpioDeviceProvider {
    private static final Logger logger = LoggerFactory.getLogger(Pi4jGpioDeviceProvider.class);
    private final boolean sensorEnabled;
    private final boolean displayEnabled;
    private final boolean dotstarEnabled;
    private final boolean backlightEnabled;
    private final int i2cBus;
    private final int i2cAddress;
    private final int displayHeight;
    private final int dotstarLedCount;
    private final List<AutoCloseable> resources = new ArrayList<>();
    private Context context;
    private Optional<EnvironmentalSensor> sensor;
    private Optional<BraincraftHat.Display> display;
    private Optional<BraincraftHat.Dotstar> dotstar;

    /**
     * Creates a GPIO provider, leaving Pi4J uninitialised when hardware is disabled.
     *
     * @param enabled whether to access GPIO devices
     * @param i2cBus I2C bus number
     * @param i2cAddress BME280 I2C address
     * @param displayHeight ST7789 panel height in pixels
     * @param dotstarLedCount number of HAT Dotstar LEDs
     */
    public Pi4jGpioDeviceProvider(
            boolean enabled,
            int i2cBus,
            int i2cAddress,
            int displayHeight,
            int dotstarLedCount
    ) {
        this(enabled, enabled, enabled, true, i2cBus, i2cAddress, displayHeight, dotstarLedCount);
    }

    /**
     * Creates a GPIO provider with individually selected devices.
     *
     * @param sensorEnabled whether to initialise the BME280 sensor
     * @param displayEnabled whether to initialise the BrainCraft HAT display
     * @param dotstarEnabled whether to initialise the BrainCraft HAT Dotstar strip
     * @param backlightEnabled whether the display backlight should start on
     * @param i2cBus I2C bus number
     * @param i2cAddress BME280 I2C address
     * @param displayHeight ST7789 panel height in pixels
     * @param dotstarLedCount number of HAT Dotstar LEDs
     */
    public Pi4jGpioDeviceProvider(
            boolean sensorEnabled,
            boolean displayEnabled,
            boolean dotstarEnabled,
            boolean backlightEnabled,
            int i2cBus,
            int i2cAddress,
            int displayHeight,
            int dotstarLedCount
    ) {
        if (i2cBus < 0) {
            throw new IllegalArgumentException("I2C bus number must not be negative.");
        }
        if (i2cAddress < 0x03 || i2cAddress > 0x77) {
            throw new IllegalArgumentException("I2C address must be a valid 7-bit address.");
        }
        if (displayHeight < 1 || displayHeight > 320) {
            throw new IllegalArgumentException("ST7789 display height must be between 1 and 320.");
        }
        if (dotstarLedCount < 1) {
            throw new IllegalArgumentException("Dotstar LED count must be positive.");
        }
        this.sensorEnabled = sensorEnabled;
        this.displayEnabled = displayEnabled;
        this.dotstarEnabled = dotstarEnabled;
        this.backlightEnabled = backlightEnabled;
        this.i2cBus = i2cBus;
        this.i2cAddress = i2cAddress;
        this.displayHeight = displayHeight;
        this.dotstarLedCount = dotstarLedCount;
        if (sensorEnabled || displayEnabled || dotstarEnabled) {
            try {
                context = Pi4J.newAutoContext();
            } catch (RuntimeException exception) {
                logger.error("GPIO devices are enabled but Pi4J could not initialise the hardware context.", exception);
            }
        } else {
            logger.info("GPIO devices are disabled; the sensor and BrainCraft HAT peripherals will be unavailable.");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized Optional<EnvironmentalSensor> bme280Sensor() {
        if (sensor == null) {
            sensor = initialiseSensor();
        }
        return sensor;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized Optional<BraincraftHat.Display> braincraftDisplay() {
        if (display == null) {
            display = initialiseDisplay();
        }
        return display;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized Optional<BraincraftHat.Dotstar> braincraftDotstar() {
        if (dotstar == null) {
            dotstar = initialiseDotstar();
        }
        return dotstar;
    }

    private Optional<EnvironmentalSensor> initialiseSensor() {
        if (!sensorEnabled || context == null) {
            return Optional.empty();
        }
        I2C i2c = null;
        try {
            var config = I2C.newConfigBuilder(context)
                    .bus(i2cBus)
                    .device(i2cAddress)
                    .i2cImplementation(I2CImplementation.DIRECT)
                    .build();
            i2c = context.create(config);
            Bmx280Driver driver = new Bmx280Driver(i2c);
            if (driver.getModel() != Bmx280Driver.Model.BME280) {
                driver.close();
                logger.warn("I2C device at bus {} address 0x{} is not a BME280.", i2cBus,
                        Integer.toHexString(i2cAddress));
                return Optional.empty();
            }
            resources.add(driver);
            return Optional.of(() -> {
                synchronized (driver) {
                    var reading = driver.readMeasurement();
                    return new EnvironmentalSensor.Measurement(
                            reading.getTemperature(), reading.getPressure(), reading.getHumidity());
                }
            });
        } catch (RuntimeException exception) {
            closeAfterFailedInitialisation(i2c);
            logger.error("Unable to initialise the BME280 on I2C bus {} at address 0x{}.", i2cBus,
                    Integer.toHexString(i2cAddress), exception);
            return Optional.empty();
        }
    }

    private Optional<BraincraftHat.Display> initialiseDisplay() {
        if (!displayEnabled || context == null) {
            return Optional.empty();
        }
        Spi spi = null;
        DigitalOutput dataCommand = null;
        DigitalOutput backlight = null;
        GraphicsDisplay graphics = null;
        try {
            spi = context.create(Spi.newConfigBuilder(context)
                    .id("braincraft-st7789")
                    .bus(0)
                    .channel(0)
                    .baud(St7789Driver.SPI_BAUDRATE)
                    .mode(SpiMode.MODE_0)
                    .build());
            dataCommand = createOutput("braincraft-st7789-dc", 25, DigitalState.LOW, false);
            backlight = createOutput("braincraft-st7789-backlight", 26,
                    backlightEnabled ? DigitalState.HIGH : DigitalState.LOW, true);
            graphics = new GraphicsDisplay(
                    new St7789Driver(spi, dataCommand, displayHeight, PixelFormat.RGB_565));
            resources.add(graphics::close);
            return Optional.of(new Pi4jDisplay(graphics, backlight, backlightEnabled));
        } catch (RuntimeException exception) {
            if (graphics != null) {
                try {
                    graphics.close();
                } catch (RuntimeException closeException) {
                    exception.addSuppressed(closeException);
                }
            } else {
                closeAfterFailedInitialisation(dataCommand);
                closeAfterFailedInitialisation(spi);
            }
            closeAfterFailedInitialisation(backlight);
            logger.error("Unable to initialise the BrainCraft HAT ST7789 display.", exception);
            return Optional.empty();
        }
    }

    private Optional<BraincraftHat.Dotstar> initialiseDotstar() {
        if (!dotstarEnabled || context == null) {
            return Optional.empty();
        }
        DigitalOutput data = null;
        DigitalOutput clock = null;
        try {
            data = createOutput("braincraft-dotstar-data", 5, DigitalState.LOW, true);
            clock = createOutput("braincraft-dotstar-clock", 6, DigitalState.LOW, true);
            return Optional.of(new Pi4jDotstar(dotstarLedCount, data, clock));
        } catch (RuntimeException exception) {
            closeAfterFailedInitialisation(clock);
            closeAfterFailedInitialisation(data);
            logger.error("Unable to initialise the BrainCraft HAT Dotstar LEDs.", exception);
            return Optional.empty();
        }
    }

    private DigitalOutput createOutput(String id, int bcmPin, DigitalState initialState, boolean track) {
        var config = DigitalOutput.newConfigBuilder(context)
                .id(id)
                .bcm(bcmPin)
                .initial(initialState)
                .shutdown(DigitalState.LOW)
                .build();
        DigitalOutput output = context.create(config);
        if (track) {
            resources.add(output);
        }
        return output;
    }

    private void closeAfterFailedInitialisation(AutoCloseable resource) {
        if (resource != null) {
            resources.remove(resource);
            try {
                resource.close();
            } catch (Exception exception) {
                logger.warn("Unable to close a GPIO resource after device initialisation failed.", exception);
            }
        }
    }

    /**
     * Releases opened devices and shuts down the Pi4J context.
     */
    @Override
    public synchronized void close() {
        for (int i = resources.size() - 1; i >= 0; i--) {
            try {
                resources.get(i).close();
            } catch (Exception exception) {
                logger.warn("Unable to close a GPIO device cleanly.", exception);
            }
        }
        resources.clear();
        if (context != null) {
            try {
                context.shutdown();
            } catch (RuntimeException exception) {
                logger.warn("Unable to shut down the Pi4J context cleanly.", exception);
            }
            context = null;
        }
    }

    private static final class Pi4jDisplay implements BraincraftHat.Display {
        private final GraphicsDisplay graphics;
        private final DigitalOutput backlight;
        private boolean backlightEnabled;

        private Pi4jDisplay(GraphicsDisplay graphics, DigitalOutput backlight, boolean backlightEnabled) {
            this.graphics = graphics;
            this.backlight = backlight;
            this.backlightEnabled = backlightEnabled;
        }

        @Override
        public void clear(int argb) {
            for (int y = 0; y < graphics.getHeight(); y++) {
                for (int x = 0; x < graphics.getWidth(); x++) {
                    graphics.setPixel(x, y, argb);
                }
            }
        }

        @Override
        public void setPixel(int x, int y, int argb) {
            graphics.setPixel(x, y, argb);
        }

        @Override
        public void flush() {
            graphics.flush();
        }

        @Override
        public boolean isBacklightAvailable() {
            return true;
        }

        @Override
        public synchronized boolean isBacklightEnabled() {
            return backlightEnabled;
        }

        @Override
        public synchronized void setBacklightEnabled(boolean enabled) {
            if (enabled) {
                backlight.high();
            } else {
                backlight.low();
            }
            backlightEnabled = enabled;
        }
    }

    private static final class Pi4jDotstar implements BraincraftHat.Dotstar {
        private final DigitalOutput data;
        private final DigitalOutput clock;
        private final List<DotstarFrameEncoder.Pixel> pixels;

        private Pi4jDotstar(int ledCount, DigitalOutput data, DigitalOutput clock) {
            this.data = data;
            this.clock = clock;
            pixels = new ArrayList<>(ledCount);
            for (int i = 0; i < ledCount; i++) {
                pixels.add(new DotstarFrameEncoder.Pixel(0, 0, 0, 0));
            }
        }

        @Override
        public synchronized void setPixel(int index, int brightness, int red, int green, int blue) {
            if (index < 0 || index >= pixels.size()) {
                throw new IndexOutOfBoundsException("Dotstar LED index is outside the configured strip.");
            }
            pixels.set(index, new DotstarFrameEncoder.Pixel(brightness, red, green, blue));
        }

        @Override
        public synchronized void show() throws IOException {
            byte[] frame = DotstarFrameEncoder.encode(pixels);
            for (byte value : frame) {
                for (int bit = 7; bit >= 0; bit--) {
                    if (((value >> bit) & 1) == 1) {
                        data.high();
                    } else {
                        data.low();
                    }
                    clock.high();
                    clock.low();
                }
            }
            data.low();
        }
    }
}
