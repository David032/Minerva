package com.minerva.api;

import com.minerva.devices.BraincraftHat;
import com.minerva.devices.GpioDeviceProvider;
import com.minerva.devices.HardwareConfigurationStore;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class HardwareControllerTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void savesPerDeviceSelectionsWithoutChangingTheLiveProcess() throws IOException {
        var store = new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json"));
        var controller = new HardwareController(store, mock(GpioDeviceProvider.class), unavailableHat());

        var status = controller.saveDevices(new HardwareController.DeviceSelection(true, false, true));

        assertTrue(status.bme280Enabled());
        assertFalse(status.displayEnabled());
        assertTrue(status.dotstarEnabled());
        assertFalse(status.bme280Available());
        assertEquals(new HardwareConfigurationStore.Settings(true, false, true, true), store.load());
    }

    @Test
    void changesAndPersistsTheBacklightImmediately() throws IOException {
        var store = new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json"));
        var backlightOn = new AtomicBoolean(true);
        var display = mock(BraincraftHat.Display.class);
        when(display.isBacklightAvailable()).thenReturn(true);
        when(display.isBacklightEnabled()).thenAnswer(ignored -> backlightOn.get());
        doAnswer(invocation -> {
            backlightOn.set(invocation.getArgument(0));
            return null;
        }).when(display).setBacklightEnabled(false);
        var hat = new BraincraftHat(Optional.of(display), Optional.empty());
        var controller = new HardwareController(store, mock(GpioDeviceProvider.class), hat);

        ResponseEntity<?> response = controller.setBacklight(new HardwareController.BacklightRequest(false));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse(backlightOn.get());
        assertFalse(store.load().backlightEnabled());
        verify(display).setBacklightEnabled(false);
    }

    @Test
    void rejectsBacklightChangesWhenTheDisplayIsUnavailable() throws IOException {
        var store = new HardwareConfigurationStore(temporaryDirectory.resolve("hardware.json"));
        var controller = new HardwareController(store, mock(GpioDeviceProvider.class), unavailableHat());

        ResponseEntity<?> response = controller.setBacklight(new HardwareController.BacklightRequest(false));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertTrue(store.load().backlightEnabled());
    }

    private static BraincraftHat unavailableHat() {
        return new BraincraftHat(Optional.empty(), Optional.empty());
    }
}
