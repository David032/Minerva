package com.minerva.devices;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("Unit")
class DotstarFrameEncoderTests {

    @Test
    void encodesApa102FrameAndBgrChannels() {
        byte[] frame = DotstarFrameEncoder.encode(List.of(
                new DotstarFrameEncoder.Pixel(31, 0x11, 0x22, 0x33)));

        assertArrayEquals(new byte[] {
                0, 0, 0, 0,
                (byte) 0xff, 0x33, 0x22, 0x11,
                (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff
        }, frame);
    }

    @Test
    void encodesEmptyStripAsStartAndEndFrames() {
        assertArrayEquals(new byte[] {
                0, 0, 0, 0, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff
        }, DotstarFrameEncoder.encode(List.of()));
    }

    @Test
    void rejectsBrightnessAndColourValuesOutsideApa102Ranges() {
        assertThrows(IllegalArgumentException.class,
                () -> new DotstarFrameEncoder.Pixel(32, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new DotstarFrameEncoder.Pixel(1, -1, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new DotstarFrameEncoder.Pixel(1, 0, 0, 256));
    }
}
