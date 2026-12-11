package com.minerva.api;

import com.minerva.core.ConversationContentWorkflow;
import com.minerva.utils.FileManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("ContinuousIntegration")
class ConversationImageWorkflowIntegrationTests {
    @Test
    void forwardsMultipartImageAndTextToSharedWorkflow() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        when(workflow.respond(any(), anyList(), anyList()))
                .thenReturn(new ConversationContentWorkflow.Result("A green garden.", List.of()));
        var controller = new ConversationController(mock(ConversationController.ConversationOperations.class),
                mock(FileManager.class), workflow);
        var image = new MockMultipartFile("image", "garden.png", "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0});
        MockMvcBuilders.standaloneSetup(controller).build().perform(multipart("/image")
                        .file(image).param("message", "Describe this garden."))
                .andExpect(status().isOk()).andExpect(content().string("A green garden."));
        verify(workflow).respond(eq("Describe this garden."), argThat(images ->
                images.size() == 1 && images.getFirst().name().equals("garden.png")), eq(List.of()));
    }
}
