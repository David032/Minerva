package com.minerva.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("ContinuousIntegration")
class VoiceMessageConverterIntegrationTests {
    @Test
    void ffmpegProducesValidOggOpusAndJdaVoiceMetadata() throws Exception {
        assumeTrue(ffmpegAvailable(), "FFmpeg is required for this conversion integration test.");
        byte[] wav = sampleWaveFile();
        var converted = new VoiceMessageConverter("ffmpeg").convert(wav);

        assertEquals(256, converted.waveform().length);
        assertTrue(converted.durationSeconds() > 0.45 && converted.durationSeconds() <= 0.5);
        var message = DiscordService.voiceMessagePayload("<@12345678901234567>\nA short voice note.", converted);
        try {
            assertTrue(message.isVoiceMessage());
            assertTrue(message.getFiles().getFirst().isVoiceMessage());
            String metadata = message.getFiles().getFirst().toAttachmentData(0).toString();
            assertTrue(metadata.contains("\"waveform\""));
            assertTrue(metadata.contains("\"duration_secs\""));
            assertEquals("minerva.ogg", message.getFiles().getFirst().getName());
        } finally {
            message.close();
        }
    }

    private static boolean ffmpegAvailable() {
        try {
            Process process = new ProcessBuilder("ffmpeg", "-version")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException exception) {
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static byte[] sampleWaveFile() throws Exception {
        int sampleRate = 48_000;
        int sampleCount = sampleRate / 2;
        byte[] samples = new byte[sampleCount * 2];
        for (int index = 0; index < sampleCount; index++) {
            short sample = (short) (Math.sin(2 * Math.PI * 440 * index / sampleRate) * 12_000);
            samples[index * 2] = (byte) sample;
            samples[index * 2 + 1] = (byte) (sample >> 8);
        }
        AudioFormat format = new AudioFormat(sampleRate, 16, 1, true, false);
        try (var input = new AudioInputStream(new ByteArrayInputStream(samples), format, sampleCount);
             var output = new ByteArrayOutputStream()) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, output);
            return output.toByteArray();
        }
    }
}
