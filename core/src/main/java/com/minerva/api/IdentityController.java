package com.minerva.api;

import com.minerva.core.personality.IdentityStore;
import com.minerva.devices.IdentityService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Objects;

/**
 * Exposes the AI's separately persisted personal identity to the settings page.
 */
@RestController
public class IdentityController {
    private final IdentityStore identityStore;
    private final IdentityService identityService;

    /**
     * Creates the identity endpoint.
     *
     * @param identityStore loads the saved identity
     * @param identityService persists changes and applies the identity colour to available LEDs
     */
    public IdentityController(IdentityStore identityStore, IdentityService identityService) {
        this.identityStore = Objects.requireNonNull(identityStore, "identityStore");
        this.identityService = Objects.requireNonNull(identityService, "identityService");
    }

    /**
     * Returns the saved identity, including the required placeholder when no name is selected.
     *
     * @return the current personal identity
     * @throws IOException if saved identity settings cannot be read
     */
    @GetMapping("/api/identity")
    public IdentityStore.Identity identity() throws IOException {
        return identityStore.load();
    }

    /**
     * Saves user-edited identity fields and applies the identity colour immediately when LEDs are available.
     *
     * @param request requested identity values
     * @return the saved identity
     * @throws IOException if identity settings cannot be saved
     */
    @PostMapping("/api/identity")
    public IdentityStore.Identity save(@RequestBody IdentityRequest request) throws IOException {
        if (request == null) {
            throw new IllegalArgumentException("Identity settings are required.");
        }
        return identityService.save(request.name(), request.pronouns(), request.colour());
    }

    /**
     * Clears the selected name and pronouns and restores the default identity colour.
     *
     * @return the reset identity
     * @throws IOException if identity settings cannot be saved
     */
    @PostMapping("/api/identity/reset")
    public IdentityStore.Identity reset() throws IOException {
        return identityService.reset();
    }

    /**
     * Returns a client error for an invalid identity request.
     *
     * @param exception validation failure
     * @return explicit error response
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(exception.getMessage()));
    }

    /**
     * Requested identity values.
     *
     * @param name personal name or blank when unset
     * @param pronouns standard/custom pronouns or blank when unset
     * @param colour six-digit RGB identity colour
     */
    public record IdentityRequest(String name, String pronouns, String colour) {
    }

    /**
     * Error response for invalid identity settings.
     *
     * @param error explanation of the failed request
     */
    public record ErrorResponse(String error) {
    }
}
