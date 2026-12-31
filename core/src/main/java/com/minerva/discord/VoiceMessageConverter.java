package com.minerva.discord;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * Converts SimpleVoice audio into the Ogg/Opus format required by Discord voice messages.
 */
@Component
public class VoiceMessageConverter {
    private static final long MAX_OUTPUT_BYTES = 10L * 1024 * 1024;
    private static final long MAX_PCM_BYTES = 48_000L * 2 * 120;
    private final String ffmpegCommand;

    /**
     * Creates the converter with the configured FFmpeg executable.
     *
     * @param ffmpegCommand executable or command name used to launch FFmpeg
     */
    public VoiceMessageConverter(
            @Value("${minerva.media.ffmpeg-command:${MINERVA_MEDIA_FFMPEG_COMMAND:ffmpeg}}") String ffmpegCommand
    ) {
        this.ffmpegCommand = ffmpegCommand;
    }

    /**
     * Converts audio to a bounded Ogg/Opus file and derives its waveform and duration metadata.
     *
     * @param audio input audio returned by SimpleVoice
     * @return converted bytes with the metadata required for a native Discord voice message
     * @throws IOException if conversion fails, times out, or produces invalid output
     */
    public VoiceMessageAudio convert(byte[] audio) throws IOException {
        if (audio == null || audio.length == 0) {
            throw new IllegalArgumentException("Audio input must not be empty.");
        }
        Path temporaryDirectory = Files.createTempDirectory("minerva-voice-");
        Path input = temporaryDirectory.resolve("input.audio");
        Path output = temporaryDirectory.resolve("output.ogg");
        Path pcm = temporaryDirectory.resolve("waveform.pcm");
        try {
            Files.write(input, audio);
            Process process = new ProcessBuilder(
                    ffmpegCommand, "-nostdin", "-y", "-i", input.toString(),
                    "-vn", "-map", "0:a:0", "-c:a", "libopus", "-ar", "48000", "-ac", "1",
                    "-f", "ogg", output.toString(), "-map", "0:a:0", "-c:a", "pcm_s16le",
                    "-ar", "48000", "-ac", "1", "-f", "s16le", pcm.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            boolean completed;
            try {
                completed = process.waitFor(60, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Audio conversion was interrupted.", exception);
            }
            if (!completed) {
                process.destroyForcibly();
                try {
                    process.waitFor(5, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Audio conversion shutdown was interrupted.", exception);
                }
                throw new IOException("Audio conversion exceeded 60 seconds.");
            }
            if (process.exitValue() != 0 || Files.size(output) == 0 || Files.size(output) > MAX_OUTPUT_BYTES
                    || Files.size(pcm) == 0 || Files.size(pcm) > MAX_PCM_BYTES || Files.size(pcm) % 2 != 0) {
                throw new IOException("FFmpeg did not produce valid Discord voice audio and metadata.");
            }
            return audioData(Files.readAllBytes(output), Files.readAllBytes(pcm));
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
            Files.deleteIfExists(pcm);
            Files.deleteIfExists(temporaryDirectory);
        }
    }

    /**
     * Builds metadata from decoded 48 kHz mono signed 16-bit PCM.
     *
     * @param oggOpus Ogg/Opus output from FFmpeg
     * @param pcm signed 16-bit little-endian PCM output from FFmpeg
     * @return validated Discord voice-message data
     * @throws IOException if the audio container or decoded PCM is invalid
     */
    static VoiceMessageAudio audioData(byte[] oggOpus, byte[] pcm) throws IOException {
        if (!hasOggOpusHeader(oggOpus) || pcm == null || pcm.length == 0
                || pcm.length > MAX_PCM_BYTES || pcm.length % 2 != 0) {
            throw new IOException("FFmpeg output is not valid bounded Ogg/Opus audio with decoded PCM.");
        }
        int sampleCount = pcm.length / 2;
        return new VoiceMessageAudio(oggOpus, waveform(pcm, sampleCount), sampleCount / 48_000.0);
    }

    private static byte[] waveform(byte[] pcm, int sampleCount) {
        byte[] waveform = new byte[256];
        for (int bucket = 0; bucket < waveform.length; bucket++) {
            int start = (int) ((long) bucket * sampleCount / waveform.length);
            int end = Math.min(sampleCount,
                    Math.max(start + 1, (int) ((long) (bucket + 1) * sampleCount / waveform.length)));
            int peak = 0;
            for (int sample = start; sample < end; sample++) {
                int value = (short) ((pcm[sample * 2 + 1] << 8) | (pcm[sample * 2] & 0xff));
                peak = Math.max(peak, Math.abs(value));
            }
            waveform[bucket] = (byte) Math.min(255, peak * 255 / 32_768);
        }
        return waveform;
    }

    private static boolean hasOggOpusHeader(byte[] audio) {
        if (audio == null || audio.length < 36 || audio[0] != 'O'
                || audio[1] != 'g' || audio[2] != 'g' || audio[3] != 'S') {
            return false;
        }
        for (int index = 0; index <= audio.length - 8; index++) {
            if (audio[index] == 'O' && audio[index + 1] == 'p' && audio[index + 2] == 'u'
                    && audio[index + 3] == 's' && audio[index + 4] == 'H'
                    && audio[index + 5] == 'e' && audio[index + 6] == 'a'
                    && audio[index + 7] == 'd') {
                return true;
            }
        }
        return false;
    }

    /**
     * Converted voice data and its Discord-required audio metadata.
     *
     * @param oggOpus Ogg container holding Opus audio
     * @param waveform 256-byte amplitude waveform
     * @param durationSeconds duration measured from decoded PCM samples
     */
    public record VoiceMessageAudio(byte[] oggOpus, byte[] waveform, double durationSeconds) {
        public VoiceMessageAudio {
            if (oggOpus == null || waveform == null) {
                throw new IllegalArgumentException("Voice message audio data must not be null.");
            }
            oggOpus = Arrays.copyOf(oggOpus, oggOpus.length);
            waveform = Arrays.copyOf(waveform, waveform.length);
            if (!hasOggOpusHeader(oggOpus) || waveform.length == 0 || waveform.length > 256
                    || !Double.isFinite(durationSeconds) || durationSeconds <= 0) {
                throw new IllegalArgumentException("Voice message audio metadata is invalid.");
            }
        }
    }
}
