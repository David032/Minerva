package com.minerva.core;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import com.minerva.core.journiv.JournivService;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import java.time.Duration;

import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(MinervaTestConfiguration.class)
@Tag("ContinuousIntegration")
public class MinervaApiTests {
    @Autowired
    private HeartbeatScheduler heartbeatScheduler;

    @MockitoBean
    private HeartbeatService heartbeatService;

    @MockitoBean
    private JournivService journivService;

    @Autowired
    private PostgreSQLContainer postgresContainer;

    @Autowired
    private OllamaContainer ollamaContainer;

    @LocalServerPort
    private int port;

    private RestTestClient restTestClient;


    @BeforeEach
    void configureRestTestClient() {
        var requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(Duration.ofSeconds(30000));

        restTestClient = RestTestClient.bindToServer(requestFactory)
                .baseUrl("http://localhost:" + port)
                .build();
    }

    @Test
    void BasicInteraction() {
        restTestClient.post().uri("/message")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("message=Hello+there")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class);
        verify(journivService).record(eq("text"), eq("Hello there"), anyString());
    }

    @Test
    void scheduledHeartbeatDelegatesToHeartbeatService() {
        heartbeatScheduler.runHourlyHeartbeat();

        verify(heartbeatService).runIfIdle();
    }

    @Test
    void ChatPageAndClientAssetsAreServed() {
        restTestClient.get().uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assert body != null;
                    Assertions.assertTrue(body.contains("What can I help you with?"));
                    Assertions.assertTrue(body.contains("id=\"message-form\""));
                    Assertions.assertTrue(body.contains("id=\"message-input\""));
                    Assertions.assertTrue(body.contains("href=\"/personality\""));
                    Assertions.assertTrue(body.contains("href=\"/generation-settings\""));
                    Assertions.assertTrue(body.contains("/about"));
                    Assertions.assertTrue(body.contains("/chat.css"));
                    Assertions.assertTrue(body.contains("/chat.js"));
                    Assertions.assertTrue(body.contains("/customization.js"));
                });

        restTestClient.get().uri("/chat.js")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assert body != null;
                    Assertions.assertTrue(body.contains("fetch(\"/message\""));
                });

        restTestClient.get().uri("/chat.css")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assert body != null;
                    Assertions.assertTrue(body.contains(".message.user"));
                });
    }

    @Test
    void generationSettingsPageAndApiAreServed() {
        restTestClient.get().uri("/generation-settings")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assert body != null;
                    Assertions.assertTrue(body.contains("generation-top-k"));
                    Assertions.assertTrue(body.contains("generation-top-p"));
                    Assertions.assertTrue(body.contains("Reset to Ollama defaults"));
                });

        restTestClient.get().uri("/api/generation-settings")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.topK").isNumber()
                .jsonPath("$.topP").isNumber();

        restTestClient.get().uri("/generation-settings.js")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> Assertions.assertTrue(body.contains("PATCH")));
    }

    @Test
    void PersonalityPageIsRenderedWithThymeleaf() {
        restTestClient.get().uri("/personality")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> {
                    assert body != null;
                    Assertions.assertTrue(body.contains("Shape the assistant&#39;s personality")
                            || body.contains("Shape the assistant's personality"));
                    Assertions.assertTrue(body.contains("multipart/form-data"));
                    Assertions.assertTrue(body.contains("/personality/upload"));
                    Assertions.assertTrue(body.contains("Personality prompt"));
                });
    }

    @Test
    void ImageInteraction() {
        var multipartData = new LinkedMultiValueMap<String, Object>();
        multipartData.add("message", "What do you think about this image?");
        multipartData.add("image", new ClassPathResource("TestImage.jpg"));

        restTestClient.post().uri("/image")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(multipartData)
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(response -> {
                    assert response != null;
                    Assertions.assertFalse(response.isBlank());
                });
        verify(journivService).record(eq("image"), eq("What do you think about this image?"), anyString());
    }

    @Test
    void AlarmInteraction() {
        restTestClient
                .post().uri(
                        uriBuilder ->
                                uriBuilder.host("localhost").port(port).path("/message")
                                        .queryParam("message","Set an alarm for 7 AM tomorrow")
                                        .build())
                .exchange()
                .expectBody(String.class);
    }

    @Test
    @Disabled("Audio needs more thinking")
    void AudioInteraction() {
        restTestClient
                .post().uri(
                        uriBuilder ->
                                uriBuilder.host("localhost").port(port).path("/audio")
                                        .queryParam("message","Process this audio file")
                                        .queryParam("audioPath", "src/test/resources/test_audio.wav")
                                        .build())
                .exchange()
                .expectBody(String.class);
    }

    @Test
    void RssInteraction() {
        restTestClient.post().uri(uriBuilder -> uriBuilder.host("localhost").port(port).path("/rss/addRssFeed")
                                        .queryParam("title","BBC News").queryParam("url","https://feeds.bbci.co.uk/news/uk/rss.xml")
                                        .build())
                .exchange()
                .expectStatus().isOk();

        restTestClient
                .post().uri(
                        uriBuilder ->
                                uriBuilder.host("localhost").port(port).path("/message")
                                        .queryParam("message","What are the current BBC news headlines")
                                        .build())
                .exchange()
                .expectBody(String.class);
    }

}