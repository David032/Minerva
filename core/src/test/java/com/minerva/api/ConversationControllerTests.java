package com.minerva.api;

import com.minerva.core.ConversationContentWorkflow;
import com.minerva.utils.FileManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("Unit")
class ConversationControllerTests {
    @Test
    void forwardsTextAndImageToSharedWorkflow() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        when(workflow.respond(any(), anyList(), anyList()))
                .thenReturn(new ConversationContentWorkflow.Result("Saved photo.jpg to the media library.", List.of()));
        var controller = new ConversationController(mock(ConversationController.ConversationOperations.class),
                mock(FileManager.class), workflow);
        assertEquals("Saved photo.jpg to the media library.", controller.message("hello https://example.com"));
        verify(workflow).respond("hello https://example.com", List.of(), List.of());

        var image = new MockMultipartFile("image", "photo.jpg", "image/png",
                new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0});
        MockMvcBuilders.standaloneSetup(controller).build().perform(multipart("/image")
                        .file(image).param("message", "describe"))
                .andExpect(status().isOk()).andExpect(content().string("Saved photo.jpg to the media library."));
        verify(workflow).respond(eq("describe"), argThat(images -> images.size() == 1
                && images.getFirst().name().equals("photo.jpg")
                && images.getFirst().bytes()[0] == (byte) 0xff), eq(List.of()));
    }

    @Test
    void rejectsUnsupportedOrOversizedImageBeforeWorkflow() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        var controller = new ConversationController(mock(ConversationController.ConversationOperations.class),
                mock(FileManager.class), workflow);
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(multipart("/image").file(new MockMultipartFile("image", "bad.png", "image/png",
                        new byte[] {1, 2, 3}))).andExpect(status().isBadRequest());
        mvc.perform(multipart("/image").file(new MockMultipartFile("image", "large.jpg", "image/jpeg",
                        new byte[ConversationContentWorkflow.MAX_IMAGE_BYTES + 1])))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(workflow);
    }
}
