package com.minerva.devices;

import com.minerva.core.personality.IdentityStore;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("Unit")
class IdentityServiceTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void appliesSavedIdentityColourAndConfiguredBrightnessToEveryLed() throws IOException {
        var identityStore = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        identityStore.save("Rowan", "they/them", "#123456");
        var hardwareStore = new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json"));
        hardwareStore.save(new HardwareConfigurationStore.Settings(false, false, true, true, 17));
        var dotstar = new RecordingDotstar();
        var service = new IdentityService(identityStore, hardwareStore,
                new BraincraftHat(Optional.empty(), Optional.of(dotstar)), 3);

        service.applySavedIdentity();

        assertEquals(List.of(
                new Pixel(17, 0x12, 0x34, 0x56),
                new Pixel(17, 0x12, 0x34, 0x56),
                new Pixel(17, 0x12, 0x34, 0x56)
        ), dotstar.frame);
        assertEquals(1, dotstar.showCalls);
    }

    @Test
    void restoresTheIdentityColourAfterBlueActivityAndSkipsMissingHardware() throws IOException {
        var identityStore = new IdentityStore(temporaryDirectory.resolve("identity.json"));
        identityStore.save("Rowan", "they/them", "#123456");
        var hardwareStore = new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json"));
        hardwareStore.save(new HardwareConfigurationStore.Settings(false, false, true, true, 8));
        var dotstar = new RecordingDotstar();
        var service = new IdentityService(identityStore, hardwareStore,
                new BraincraftHat(Optional.empty(), Optional.of(dotstar)), 1);

        service.setActivity(true);
        assertEquals(List.of(new Pixel(8, 0, 64, 255)), dotstar.frame);
        service.setActivity(false);
        assertEquals(List.of(new Pixel(8, 0x12, 0x34, 0x56)), dotstar.frame);

        var unavailable = new IdentityService(identityStore, hardwareStore,
                new BraincraftHat(Optional.empty(), Optional.empty()), 1);
        unavailable.applySavedIdentity();
    }

    private record Pixel(int brightness, int red, int green, int blue) {}

    private static class RecordingDotstar implements BraincraftHat.Dotstar {
        private final List<Pixel> frame = new ArrayList<>();
        private int showCalls;

        @Override
        public void setPixel(int index, int brightness, int red, int green, int blue) {
            while (frame.size() <= index) frame.add(null);
            frame.set(index, new Pixel(brightness, red, green, blue));
        }

        @Override
        public void show() {
            showCalls++;
        }
    }
}
