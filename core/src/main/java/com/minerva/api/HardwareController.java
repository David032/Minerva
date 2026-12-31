package com.minerva.api;

import com.minerva.devices.BraincraftHat;
import com.minerva.devices.GpioDeviceProvider;
import com.minerva.devices.HardwareConfigurationStore;
import com.minerva.devices.IdentityService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import java.io.IOException;

/**
 * Displays hardware configuration and exposes the BrainCraft HAT controls.
 */
@Controller
public class HardwareController {
    private final HardwareConfigurationStore configurationStore;
    private final GpioDeviceProvider deviceProvider;
    private final BraincraftHat braincraftHat;
    private final IdentityService identityService;

    /**
     * Creates the hardware page and control endpoints.
     *
     * @param configurationStore persists selected devices and backlight state
     * @param deviceProvider reports which GPIO devices are currently available
     * @param braincraftHat controls the BrainCraft HAT display backlight and Dotstar LEDs
     * @param identityService applies saved Dotstar identity colour and brightness
     */
    public HardwareController(
            HardwareConfigurationStore configurationStore,
            GpioDeviceProvider deviceProvider,
            BraincraftHat braincraftHat,
            IdentityService identityService
    ) {
        this.configurationStore = configurationStore;
        this.deviceProvider = deviceProvider;
        this.braincraftHat = braincraftHat;
        this.identityService = identityService;
    }

    /**
     * Displays the hardware configuration page.
     *
     * @param model view model for saved selections and device availability
     * @return the hardware page template
     * @throws IOException if saved hardware configuration cannot be read
     */
    @GetMapping("/hardware")
    public String page(Model model) throws IOException {
        model.addAttribute("hardware", status());
        return "hardware";
    }

    /**
     * Returns the saved hardware selections and currently available devices.
     *
     * @return current hardware state
     * @throws IOException if saved hardware configuration cannot be read
     */
    @GetMapping("/api/hardware")
    @ResponseBody
    public HardwareStatus status() throws IOException {
        var settings = configurationStore.load();
        boolean backlightAvailable = braincraftHat.isBacklightAvailable();
        return new HardwareStatus(
                settings.bme280Enabled(),
                deviceProvider.bme280Sensor().isPresent(),
                settings.displayEnabled(),
                braincraftHat.isDisplayAvailable(),
                settings.dotstarEnabled(),
                braincraftHat.areDotstarsAvailable(),
                settings.backlightEnabled(),
                backlightAvailable,
                backlightAvailable && braincraftHat.isBacklightEnabled(),
                settings.ledBrightness());
    }

    /**
     * Saves the selected GPIO devices for the next application start.
     *
     * @param selection desired enabled devices
     * @return updated selections and current device availability
     * @throws IOException if the configuration cannot be read or saved
     */
    @PostMapping("/api/hardware/devices")
    @ResponseBody
    public HardwareStatus saveDevices(@RequestBody DeviceSelection selection) throws IOException {
        if (selection == null) {
            throw new IllegalArgumentException("Device selections are required.");
        }
        var current = configurationStore.load();
        configurationStore.save(new HardwareConfigurationStore.Settings(
                selection.bme280Enabled(),
                selection.displayEnabled(),
                selection.dotstarEnabled(),
                current.backlightEnabled(),
                current.ledBrightness()));
        return status();
    }

    /**
     * Changes the BrainCraft HAT backlight immediately and persists the requested state.
     *
     * @param request desired backlight state
     * @return updated hardware state, or conflict when no backlight is available
     * @throws IOException if the requested state cannot be saved
     */
    @PostMapping("/api/hardware/backlight")
    @ResponseBody
    public ResponseEntity<?> setBacklight(@RequestBody BacklightRequest request) throws IOException {
        if (request == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("A backlight state is required."));
        }
        if (!braincraftHat.isBacklightAvailable()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorResponse("The BrainCraft HAT backlight is unavailable."));
        }
        braincraftHat.setBacklightEnabled(request.enabled());
        var settings = configurationStore.load().withBacklightEnabled(request.enabled());
        configurationStore.save(settings);
        return ResponseEntity.ok(status());
    }

    /**
     * Persists the requested Dotstar brightness and applies the identity colour immediately when available.
     *
     * @param request desired APA102 brightness from 0 to 31
     * @return updated hardware state
     * @throws IOException if the configuration cannot be saved
     */
    @PostMapping("/api/hardware/led-brightness")
    @ResponseBody
    public HardwareStatus setLedBrightness(@RequestBody LedBrightnessRequest request) throws IOException {
        if (request == null || request.brightness() == null) {
            throw new IllegalArgumentException("A Dotstar brightness value is required.");
        }
        var current = configurationStore.load();
        configurationStore.save(current.withLedBrightness(request.brightness()));
        identityService.applySavedIdentity();
        return status();
    }

    /**
     * Returns a client error for an invalid hardware control request.
     *
     * @param exception the validation failure
     * @return an explicit error response
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public ResponseEntity<ErrorResponse> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
    }

    /**
     * User-selected GPIO devices applied when Resonant next starts.
     *
     * @param bme280Enabled whether the BME280 should be opened
     * @param displayEnabled whether the BrainCraft display should be opened
     * @param dotstarEnabled whether the BrainCraft Dotstar LEDs should be opened
     */
    public record DeviceSelection(boolean bme280Enabled, boolean displayEnabled, boolean dotstarEnabled) {
    }

    /**
     * Requested BrainCraft HAT backlight state.
     *
     * @param enabled true to turn the backlight on
     */
    public record BacklightRequest(boolean enabled) {
    }

    /**
     * Requested Dotstar LED brightness.
     *
     * @param brightness APA102 brightness from 0 to 31
     */
    public record LedBrightnessRequest(Integer brightness) {
    }

    /**
     * Saved hardware selections and the devices available in the current process.
     *
     * @param bme280Enabled whether the BME280 is selected for startup
     * @param bme280Available whether the BME280 is currently available
     * @param displayEnabled whether the display is selected for startup
     * @param displayAvailable whether the display is currently available
     * @param dotstarEnabled whether the Dotstar LEDs are selected for startup
     * @param dotstarAvailable whether the Dotstar LEDs are currently available
     * @param backlightEnabled desired saved backlight state
     * @param backlightAvailable whether the backlight is currently controllable
     * @param backlightOn whether the currently available backlight is on
     * @param ledBrightness saved APA102 Dotstar brightness from 0 to 31
     */
    public record HardwareStatus(
            boolean bme280Enabled,
            boolean bme280Available,
            boolean displayEnabled,
            boolean displayAvailable,
            boolean dotstarEnabled,
            boolean dotstarAvailable,
            boolean backlightEnabled,
            boolean backlightAvailable,
            boolean backlightOn,
            int ledBrightness
    ) {
    }

    /**
     * Error response for unavailable hardware controls.
     *
     * @param error explanation of the failed operation
     */
    public record ErrorResponse(String error) {
    }
}
