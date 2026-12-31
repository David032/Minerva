package com.minerva.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class DiscordVoiceMessageTests {
    @Test
    void nativeVoicePayloadIncludesWaveformAndPositiveDurationMetadata() {
        var converted = new VoiceMessageConverter.VoiceMessageAudio(
                validOggOpusHeader(), new byte[] {1, 2, 3}, 2.5);

        var message = DiscordService.voiceMessagePayload("<@12345678901234567>\nHello", converted);
        try {
            assertTrue(message.isVoiceMessage());
            assertTrue(message.getAllowedMentions().contains(net.dv8tion.jda.api.entities.Message.MentionType.USER));
            var upload = message.getFiles().getFirst();
            assertTrue(upload.isVoiceMessage());
            String attachment = upload.toAttachmentData(0).toString();
            assertTrue(attachment.contains("\"waveform\""));
            assertTrue(attachment.contains("\"duration_secs\":2.5"));
            assertEquals("minerva.ogg", upload.getName());
        } finally {
            message.close();
        }
    }

    @Test
    void derivesWaveformAndDurationFromDecodedPcm() throws Exception {
        byte[] pcm = {(byte) 0xff, 0x7f, 0, (byte) 0x80};

        var converted = VoiceMessageConverter.audioData(validOggOpusHeader(), pcm);

        assertEquals(256, converted.waveform().length);
        assertEquals(2 / 48_000.0, converted.durationSeconds());
        assertTrue(Byte.toUnsignedInt(converted.waveform()[0]) > 0);
        assertTrue(Byte.toUnsignedInt(converted.waveform()[255]) > 0);
    }

    private static byte[] validOggOpusHeader() {
        byte[] header = new byte[36];
        header[0] = 'O';
        header[1] = 'g';
        header[2] = 'g';
        header[3] = 'S';
        byte[] opusHead = {'O', 'p', 'u', 's', 'H', 'e', 'a', 'd'};
        System.arraycopy(opusHead, 0, header, 8, opusHead.length);
        return header;
    }
}
