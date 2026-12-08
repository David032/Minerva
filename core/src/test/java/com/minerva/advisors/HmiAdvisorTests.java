package com.minerva.advisors;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@Tag("Unit")
class HmiAdvisorTests {
    private static final String BASE_URL = "http://hmi.test";

    @Test
    void setsThinkingStateAndClearsItAroundARegularConversation() {
        var builder = RestClient.builder().baseUrl(BASE_URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        expectConnection(server);
        server.expect(requestTo(BASE_URL + "/LEDS"))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("THINKING"))
                .andRespond(withSuccess());
        server.expect(requestTo(BASE_URL + "/DISPLAY"))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("THINKING"))
                .andRespond(withSuccess());
        server.expect(requestTo(BASE_URL + "/LEDS"))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("CLEAR"))
                .andRespond(withSuccess());
        server.expect(requestTo(BASE_URL + "/DISPLAY"))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("CLEAR"))
                .andRespond(withSuccess());
        var advisor = new HmiAdvisor(builder.build());
        var request = request("session-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(request, advisor.before(request, null));
        assertSame(response, advisor.adviseCall(request, chain));
        assertSame(response, advisor.after(response, null));
        verify(chain).nextCall(request);
        server.verify();
    }

    @Test
    void usesHeartbeatDisplayForHeartbeatSessions() {
        var builder = RestClient.builder().baseUrl(BASE_URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        expectConnection(server);
        server.expect(requestTo(BASE_URL + "/DISPLAY"))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("HEARTBEAT"))
                .andRespond(withSuccess());
        var advisor = new HmiAdvisor(builder.build());
        var request = request("minerva-heartbeat-run-123");
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(response, advisor.adviseCall(request, chain));
        server.verify();
    }

    @Test
    void leavesConversationUnaffectedWhenHmiCannotBeReached() {
        var builder = RestClient.builder().baseUrl(BASE_URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(BASE_URL + "/ping"))
                .andExpect(method(GET))
                .andRespond(request -> {
                    throw new ResourceAccessException("HMI unavailable");
                });
        var advisor = new HmiAdvisor(builder.build());
        var request = new ChatClientRequest(new Prompt("hello"), Map.of());
        var response = new ChatClientResponse(null, Map.of());
        var chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request)).thenReturn(response);

        assertSame(request, advisor.before(request, null));
        assertSame(response, advisor.adviseCall(request, chain));
        assertSame(response, advisor.after(response, null));
        verify(chain).nextCall(request);
        server.verify();
    }

    private static void expectConnection(MockRestServiceServer server) {
        server.expect(requestTo(BASE_URL + "/ping"))
                .andExpect(method(GET))
                .andRespond(withSuccess());
    }

    private static ChatClientRequest request(String sessionId) {
        return new ChatClientRequest(new Prompt("hello"),
                Map.of(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, sessionId));
    }
}
