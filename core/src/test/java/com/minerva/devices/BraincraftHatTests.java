package com.minerva.devices;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class BraincraftHatTests {

    @Test
    void forwardsDisplayAndDotstarOperations() throws IOException {
        var displayCalls = new AtomicInteger();
        var dotstarCalls = new AtomicInteger();
        var backlightOn = new java.util.concurrent.atomic.AtomicBoolean(true);
        var hat = new BraincraftHat(
                Optional.of(new BraincraftHat.Display() {
                    @Override
                    public void clear(int argb) {
                        assertEquals(0xff000000, argb);
                        displayCalls.incrementAndGet();
                    }

                    @Override
                    public void setPixel(int x, int y, int argb) {
                        assertEquals(10, x);
                        assertEquals(20, y);
                        assertEquals(0xffff0000, argb);
                        displayCalls.incrementAndGet();
                    }

                    @Override
                    public void flush() {
                        displayCalls.incrementAndGet();
                    }

                    @Override
                    public boolean isBacklightAvailable() {
                        return true;
                    }

                    @Override
                    public boolean isBacklightEnabled() {
                        return backlightOn.get();
                    }

                    @Override
                    public void setBacklightEnabled(boolean enabled) {
                        backlightOn.set(enabled);
                    }
                }),
                Optional.of(new BraincraftHat.Dotstar() {
                    @Override
                    public void setPixel(int index, int brightness, int red, int green, int blue) {
                        assertEquals(2, index);
                        assertEquals(31, brightness);
                        assertEquals(255, red);
                        assertEquals(10, green);
                        assertEquals(0, blue);
                        dotstarCalls.incrementAndGet();
                    }

                    @Override
                    public void show() {
                        dotstarCalls.incrementAndGet();
                    }
                }));

        assertTrue(hat.isDisplayAvailable());
        assertTrue(hat.areDotstarsAvailable());
        assertTrue(hat.isBacklightAvailable());
        assertTrue(hat.isBacklightEnabled());
        hat.setBacklightEnabled(false);
        assertFalse(hat.isBacklightEnabled());
        hat.clearDisplay(0xff000000);
        hat.setDisplayPixel(10, 20, 0xffff0000);
        hat.flushDisplay();
        hat.setDotstar(2, 31, 255, 10, 0);
        hat.showDotstars();
        assertEquals(3, displayCalls.get());
        assertEquals(2, dotstarCalls.get());
    }

    @Test
    void unavailablePeripheralsAreExplicit() {
        var hat = new BraincraftHat(Optional.empty(), Optional.empty());

        assertFalse(hat.isDisplayAvailable());
        assertFalse(hat.areDotstarsAvailable());
        assertThrows(IllegalStateException.class, () -> hat.clearDisplay(0));
        assertThrows(IllegalStateException.class, () -> hat.setDotstar(0, 1, 0, 0, 0));
    }
}
