package com.minerva.devices;

import java.util.List;
import java.util.Objects;

/**
 * Encodes a buffered APA102/Dotstar LED frame.
 */
public final class DotstarFrameEncoder {
    private DotstarFrameEncoder() {
    }

    /**
     * Encodes pixels as a start frame, APA102 pixel frames and an end frame.
     *
     * @param pixels pixels in strip order
     * @return encoded frame bytes
     */
    public static byte[] encode(List<Pixel> pixels) {
        Objects.requireNonNull(pixels, "pixels");
        byte[] frame = new byte[4 + pixels.size() * 4 + 4];
        int offset = 4;
        for (Pixel pixel : pixels) {
            frame[offset++] = (byte) (0b1110_0000 | pixel.brightness());
            frame[offset++] = (byte) pixel.blue();
            frame[offset++] = (byte) pixel.green();
            frame[offset++] = (byte) pixel.red();
        }
        for (int i = frame.length - 4; i < frame.length; i++) {
            frame[i] = (byte) 0xFF;
        }
        return frame;
    }

    /**
     * One validated APA102 pixel.
     *
     * @param brightness global brightness from 0 to 31
     * @param red red channel from 0 to 255
     * @param green green channel from 0 to 255
     * @param blue blue channel from 0 to 255
     */
    public record Pixel(int brightness, int red, int green, int blue) {
        /**
         * Validates brightness and colour channel ranges.
         */
        public Pixel {
            if (brightness < 0 || brightness > 31) {
                throw new IllegalArgumentException("Dotstar brightness must be between 0 and 31.");
            }
            if (red < 0 || red > 255 || green < 0 || green > 255 || blue < 0 || blue > 255) {
                throw new IllegalArgumentException("Dotstar colour channels must be between 0 and 255.");
            }
        }
    }
}
