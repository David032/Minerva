package com.minerva.voice;

import com.minerva.core.personality.CustomizationStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Calls SimpleVoice for available voice choices, speech transcription, and selected-voice synthesis.
 */
@Service
public class VoiceService {
    private final RestClient client;
    private final CustomizationStore customizationStore;

    /**
     * Creates the client for the configured SimpleVoice service.
     *
     * @param builder Spring-managed REST client builder
     * @param baseUrl SimpleVoice base URL
     * @param customizationStore persists the user's selected voice
     */
    @Autowired
    public VoiceService(
            RestClient.Builder builder,
            @Value("${minerva.voice.service-url:http://localhost:8000}") String baseUrl,
            CustomizationStore customizationStore
    ) {
        this(builder.baseUrl(baseUrl).build(), customizationStore);
    }

    /**
     * Creates the voice client with an explicit REST client, primarily for tests.
     *
     * @param client configured SimpleVoice client
     * @param customizationStore persists the user's selected voice
     */
    public VoiceService(RestClient client, CustomizationStore customizationStore) {
        this.client = client;
        this.customizationStore = customizationStore;
    }

    /**
     * Returns SimpleVoice's available English voices.
     *
     * @return present and downloadable voice IDs
     */
    public VoiceChoices getVoiceChoices() {
        VoiceChoices choices = client.get().uri("/voices").retrieve().body(VoiceChoices.class);
        if (choices == null) {
            throw new IllegalStateException("SimpleVoice returned an empty voice list.");
        }
        return choices;
    }

    /**
     * Checks whether SimpleVoice currently lists a voice as present or downloadable.
     *
     * @param voice voice identifier to validate
     * @return {@code true} when the ID appears in either advertised list
     */
    public boolean supportsVoice(String voice) {
        if (voice == null || voice.isBlank()) {
            return false;
        }
        VoiceChoices choices = getVoiceChoices();
        return choices.present() != null && choices.present().contains(voice)
                || choices.downloadable() != null && choices.downloadable().contains(voice);
    }

    /**
     * Transcribes an uploaded audio file through SimpleVoice's existing speech endpoint.
     *
     * @param audioPath uploaded audio file
     * @return transcribed text
     */
    public String transcribe(Path audioPath) {
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("file", new FileSystemResource(audioPath));
        String transcript = client.post()
                .uri("/speech")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(String.class);
        if (transcript == null || transcript.isBlank()) {
            throw new IllegalStateException("SimpleVoice returned an empty transcription.");
        }
        return transcript;
    }

    /**
     * Synthesises text using the user's persisted voice selection.
     *
     * @param text text to speak
     * @return generated audio and its media type
     * @throws IOException if the persisted voice cannot be loaded
     */
    public AudioPayload synthesize(String text) throws IOException {
        return synthesize(text, customizationStore.load().voice());
    }

    /**
     * Synthesises text using a specific SimpleVoice voice identifier.
     *
     * @param text text to speak
     * @param voice selected voice ID
     * @return generated audio and its media type
     */
    public AudioPayload synthesize(String text, String voice) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Text to synthesise must not be blank.");
        }
        if (voice == null || !voice.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("A valid voice ID is required.");
        }
        var response = client.post()
                .uri(builder -> builder.path("/text")
                        .queryParam("text", text)
                        .queryParam("voice", voice)
                        .build())
                .retrieve()
                .toEntity(byte[].class);
        byte[] bytes = response.getBody();
        MediaType contentType = response.getHeaders().getContentType();
        if (bytes == null || bytes.length == 0 || contentType == null
                || !contentType.getType().equalsIgnoreCase("audio")) {
            throw new IllegalStateException("SimpleVoice did not return a non-empty audio response.");
        }
        return new AudioPayload(bytes, contentType);
    }

    /**
     * Describes selectable voices returned by SimpleVoice.
     *
     * @param present voices already available for immediate synthesis
     * @param downloadable voices that SimpleVoice can download
     */
    public record VoiceChoices(List<String> present, List<String> downloadable) {
    }

    /**
     * Holds generated audio bytes and the media type returned by SimpleVoice.
     *
     * @param bytes generated audio
     * @param contentType audio media type
     */
    public record AudioPayload(byte[] bytes, MediaType contentType) {
    }
}
