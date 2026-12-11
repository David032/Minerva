package com.minerva.advisors;

import com.minerva.devices.BraincraftHat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class BraincraftHatAdvisorTests {

    @Test
    void showsActivityOnEveryConfiguredLedAndClearsAfterTheModelCall() throws IOException {
        var dotstar = new RecordingDotstar(2);
        var advisor = new BraincraftHatAdvisor(hat(dotstar), 2);
        var request = request("session-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(response, advisor.adviseCall(request, chain));

        assertEquals(List.of(
                List.of(new Pixel(12, 0, 64, 255), new Pixel(12, 0, 64, 255)),
                List.of(new Pixel(0, 0, 0, 0), new Pixel(0, 0, 0, 0))
        ), dotstar.frames);
        verify(chain).nextCall(request);
    }

    @Test
    void heartbeatCallsUseTheSameDirectLedLifecycle() throws IOException {
        var dotstar = new RecordingDotstar(1);
        var advisor = new BraincraftHatAdvisor(hat(dotstar), 1);
        var request = request("minerva-heartbeat-run-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(response, advisor.adviseCall(request, chain));

        assertEquals(List.of(
                List.of(new Pixel(12, 0, 64, 255)),
                List.of(new Pixel(0, 0, 0, 0))
        ), dotstar.frames);
    }

    @Test
    void unavailableDotstarsDoNotAffectTheConversation() {
        var advisor = new BraincraftHatAdvisor(
                new BraincraftHat(Optional.empty(), Optional.empty()), 3);
        var request = request("session-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(response, advisor.adviseCall(request, chain));

        verify(chain).nextCall(request);
    }

    @Test
    void dotstarWriteFailureDoesNotPreventTheModelCallOrResponse() throws IOException {
        var dotstar = new RecordingDotstar(1);
        dotstar.failOnShow = true;
        var advisor = new BraincraftHatAdvisor(hat(dotstar), 1);
        var request = request("session-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(response, advisor.adviseCall(request, chain));

        verify(chain).nextCall(request);
        assertEquals(2, dotstar.showCalls);
    }

    @Test
    void clearsTheLedsWhenTheModelCallFails() throws IOException {
        var dotstar = new RecordingDotstar(1);
        var advisor = new BraincraftHatAdvisor(hat(dotstar), 1);
        var request = request("session-123");
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenThrow(new IllegalStateException("Model call failed"));

        assertThrows(IllegalStateException.class, () -> advisor.adviseCall(request, chain));

        assertEquals(List.of(
                List.of(new Pixel(12, 0, 64, 255)),
                List.of(new Pixel(0, 0, 0, 0))
        ), dotstar.frames);
    }

    @Test
    void rejectsANonPositiveLedCount() {
        assertThrows(IllegalArgumentException.class, () -> new BraincraftHatAdvisor(
                new BraincraftHat(Optional.empty(), Optional.empty()), 0));
    }

    private static BraincraftHat hat(RecordingDotstar dotstar) {
        return new BraincraftHat(Optional.empty(), Optional.of(dotstar));
    }

    private static ChatClientRequest request(String sessionId) {
        return new ChatClientRequest(new Prompt("hello"),
                Map.of(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, sessionId));
    }

    private record Pixel(int brightness, int red, int green, int blue) {}

    private static class RecordingDotstar implements BraincraftHat.Dotstar {
        private final List<Pixel> current;
        private final List<List<Pixel>> frames = new ArrayList<>();
        private boolean failOnShow;
        private int showCalls;

        private RecordingDotstar(int ledCount) {
            current = new ArrayList<>(java.util.Collections.nCopies(ledCount, null));
        }

        @Override
        public void setPixel(int index, int brightness, int red, int green, int blue) {
            current.set(index, new Pixel(brightness, red, green, blue));
        }

        @Override
        public void show() throws IOException {
            showCalls++;
            if (failOnShow) {
                throw new IOException("Dotstar write failed");
            }
            frames.add(List.copyOf(current));
        }
    }
}
