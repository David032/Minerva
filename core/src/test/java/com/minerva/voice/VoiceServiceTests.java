package com.minerva.voice;

import com.minerva.core.personality.CustomizationStore;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class VoiceServiceTests {
    private static final byte[] WAV_BYTES = {1, 2, 3, 4};
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;

    @TempDir
    Path temporaryDirectory;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void readsPresentAndDownloadableVoicesFromSimpleVoice() throws IOException {
        startServer();

        var choices = service().getVoiceChoices();

        assertEquals(List.of("zipvoice_new_zealand_female", "english_voice"), choices.present());
        assertEquals(List.of("downloadable_voice"), choices.downloadable());
        assertTrue(service().supportsVoice("downloadable_voice"));
        org.junit.jupiter.api.Assertions.assertFalse(service().supportsVoice("unknown_voice"));
    }

    @Test
    void synthesisesWithThePersistedVoiceAndReturnsTheAudioBytes() throws IOException {
        startServer();
        var store = new CustomizationStore(temporaryDirectory.resolve("customization.json"));
        store.saveSettings("forest", "comfortable", "system", "warm", "english_voice");

        var audio = service(store).synthesize("A garden & a path");

        assertArrayEquals(WAV_BYTES, audio.bytes());
        assertEquals("audio/wav", audio.contentType().toString());
        assertTrue(URLDecoder.decode(requests.getFirst(), StandardCharsets.UTF_8)
                .contains("text=A garden & a path&voice=english_voice"));
    }

    @Test
    void preservesSimpleVoiceUnsupportedVoiceResponses() throws IOException {
        startServer();

        assertThrows(RestClientResponseException.class,
                () -> service().synthesize("Hello", "unsupported_voice"));
    }

    private VoiceService service() {
        return service(new CustomizationStore(temporaryDirectory.resolve("customization.json")));
    }

    private VoiceService service(CustomizationStore store) {
        return new VoiceService(
                RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build(),
                store);
    }

    private void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/voices")) {
                respond(exchange, 200, "application/json",
                        ("{\"present\":[\"zipvoice_new_zealand_female\",\"english_voice\"],"
                                + "\"downloadable\":[\"downloadable_voice\"]}").getBytes(StandardCharsets.UTF_8));
            } else if (path.equals("/text")) {
                String query = exchange.getRequestURI().getRawQuery();
                requests.add(query == null ? "" : query);
                if (query != null && query.contains("voice=unsupported_voice")) {
                    respond(exchange, 422, "application/json", "{}".getBytes(StandardCharsets.UTF_8));
                } else {
                    respond(exchange, 200, "audio/wav", WAV_BYTES);
                }
            } else {
                respond(exchange, 404, "text/plain", new byte[0]);
            }
        });
        server.start();
    }

    private static void respond(
            com.sun.net.httpserver.HttpExchange exchange, int status, String contentType, byte[] body
    ) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
