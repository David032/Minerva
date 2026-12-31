package com.minerva.api;

import com.minerva.core.ConversationContentWorkflow;
import com.minerva.utils.FileManager;
import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("Unit")
class ConversationControllerAudioTests {
    @Test
    void returnsGeneratedAudioBytesInsteadOfSerialisingAFilePath() throws Exception {
        byte[] generatedAudio = {1, 2, 3, 4};
        FileManager fileManager = mock(FileManager.class);
        when(fileManager.UploadFile(eq("question.wav"), any(MultipartFile.class)))
                .thenReturn(Path.of("uploaded-question.wav"));
        var conversation = mock(ConversationController.ConversationOperations.class);
        when(conversation.audioProcessing("uploaded-question.wav"))
                .thenReturn(new VoiceService.AudioPayload(generatedAudio, MediaType.parseMediaType("audio/wav")));
        var controller = new ConversationController(
                conversation, fileManager, mock(ConversationContentWorkflow.class));
        var mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        mockMvc.perform(multipart("/audio").file(new MockMultipartFile(
                        "audio", "question.wav", "audio/wav", new byte[] {5, 6})))
                .andExpect(status().isOk())
                .andExpect(content().contentType("audio/wav"))
                .andExpect(content().bytes(generatedAudio));
    }
}
