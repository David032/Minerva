package com.minerva.devices;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Hardware-independent access to the BrainCraft HAT display and Dotstar LEDs.
 */
public class BraincraftHat {
    private final Optional<Display> display;
    private final Optional<Dotstar> dotstar;

    /**
     * Creates a BrainCraft HAT facade from whichever peripherals are available.
     *
     * @param display the display implementation, or empty when unavailable
     * @param dotstar the Dotstar implementation, or empty when unavailable
     */
    public BraincraftHat(Optional<Display> display, Optional<Dotstar> dotstar) {
        this.display = Objects.requireNonNull(display, "display");
        this.dotstar = Objects.requireNonNull(dotstar, "dotstar");
    }

    /**
     * Indicates whether the HAT display was initialised.
     *
     * @return true when display operations are available
     */
    public boolean isDisplayAvailable() {
        return display.isPresent();
    }

    /**
     * Indicates whether the HAT Dotstar strip was initialised.
     *
     * @return true when Dotstar operations are available
     */
    public boolean areDotstarsAvailable() {
        return dotstar.isPresent();
    }

    /**
     * Clears the display to an ARGB colour.
     *
     * @param argb the colour to fill the display with
     */
    public void clearDisplay(int argb) {
        display().clear(argb);
    }

    /**
     * Sets one display pixel to an ARGB colour.
     *
     * @param x horizontal pixel coordinate
     * @param y vertical pixel coordinate
     * @param argb pixel colour
     */
    public void setDisplayPixel(int x, int y, int argb) {
        display().setPixel(x, y, argb);
    }

    /**
     * Flushes pending display changes to the physical screen.
     */
    public void flushDisplay() {
        display().flush();
    }

    /**
     * Indicates whether the display backlight can be controlled.
     *
     * @return true when a controllable backlight is available
     */
    public boolean isBacklightAvailable() {
        return display.filter(Display::isBacklightAvailable).isPresent();
    }

    /**
     * Indicates whether the display backlight is on.
     *
     * @return true when the available backlight is on
     */
    public boolean isBacklightEnabled() {
        return isBacklightAvailable() && display.orElseThrow().isBacklightEnabled();
    }

    /**
     * Sets the BrainCraft HAT display backlight state.
     *
     * @param enabled true to turn the backlight on
     */
    public void setBacklightEnabled(boolean enabled) {
        display().setBacklightEnabled(enabled);
    }

    /**
     * Sets the colour and brightness of one Dotstar LED.
     *
     * @param index zero-based LED index
     * @param brightness APA102 brightness from 0 to 31
     * @param red red channel from 0 to 255
     * @param green green channel from 0 to 255
     * @param blue blue channel from 0 to 255
     */
    public void setDotstar(int index, int brightness, int red, int green, int blue) {
        dotstar().setPixel(index, brightness, red, green, blue);
    }

    /**
     * Sends the buffered Dotstar colours to the HAT.
     *
     * @throws IOException if a GPIO write fails
     */
    public void showDotstars() throws IOException {
        dotstar().show();
    }

    private Display display() {
        return display.orElseThrow(() -> new IllegalStateException("BrainCraft HAT display is unavailable."));
    }

    private Dotstar dotstar() {
        return dotstar.orElseThrow(() -> new IllegalStateException("BrainCraft HAT Dotstar LEDs are unavailable."));
    }

    /**
     * Minimal display operations used by the HAT facade.
     */
    public interface Display {
        /**
         * Fills the display with an ARGB colour.
         *
         * @param argb fill colour
         */
        void clear(int argb);

        /**
         * Sets one pixel to an ARGB colour.
         *
         * @param x horizontal pixel coordinate
         * @param y vertical pixel coordinate
         * @param argb pixel colour
         */
        void setPixel(int x, int y, int argb);

        /**
         * Transfers buffered pixels to the display.
         */
        void flush();

        /**
         * Indicates whether this display exposes a backlight control.
         *
         * @return true when the backlight is controllable
         */
        default boolean isBacklightAvailable() {
            return false;
        }

        /**
         * Indicates whether this display's backlight is on.
         *
         * @return true when the backlight is on
         */
        default boolean isBacklightEnabled() {
            return false;
        }

        /**
         * Sets this display's backlight state.
         *
         * @param enabled true to turn the backlight on
         */
        default void setBacklightEnabled(boolean enabled) {
            throw new IllegalStateException("BrainCraft HAT backlight control is unavailable.");
        }
    }

    /**
     * Buffered Dotstar LED operations used by the HAT facade.
     */
    public interface Dotstar {
        /**
         * Sets one LED's colour and brightness.
         *
         * @param index zero-based LED index
         * @param brightness APA102 brightness from 0 to 31
         * @param red red channel from 0 to 255
         * @param green green channel from 0 to 255
         * @param blue blue channel from 0 to 255
         */
        void setPixel(int index, int brightness, int red, int green, int blue);

        /**
         * Sends the current LED frame.
         *
         * @throws IOException if a GPIO write fails
         */
        void show() throws IOException;
    }
}
