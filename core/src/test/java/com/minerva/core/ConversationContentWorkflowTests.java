package com.minerva.core;

import com.minerva.api.library.MediaLibraryItem;
import com.minerva.api.library.MediaLibraryService;
import com.minerva.api.personality.*;
import com.minerva.core.journiv.JournivService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.*;

@Tag("Unit")
class ConversationContentWorkflowTests {
    private RemoteArticleFetcher articles;
    private MediaPreprocessor preprocessor;
    private ConversationContentAnalyser analyser;
    private InterestMemoryStore interests;
    private MediaLibraryService library;
    private JournivService journiv;
    private ConversationContentWorkflow workflow;

    @BeforeEach
    void setUp() throws Exception {
        articles = mock(RemoteArticleFetcher.class);
        preprocessor = mock(MediaPreprocessor.class);
        analyser = mock(ConversationContentAnalyser.class);
        interests = mock(InterestMemoryStore.class);
        library = mock(MediaLibraryService.class);
        journiv = mock(JournivService.class);
        workflow = new ConversationContentWorkflow(articles, mock(RemoteDocumentFetcher.class),
                mock(RemoteMediaFetcher.class), mock(MediaDocumentExtractor.class), preprocessor,
                analyser, interests, library, journiv);
        when(preprocessor.prepare(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
        when(interests.loadScoredInterests()).thenReturn(List.of());
    }

    @Test
    void analysesMixedInputsBeforeComposingAndDeduplicatesLinks() throws Exception {
        var order = new ArrayList<String>();
        String url = "https://example.com/article";
        when(articles.fetch(url)).thenReturn(new RemoteArticleFetcher.Article(URI.create(url), "Title", "Article"));
        when(analyser.analyse(anyString(), anyList())).thenAnswer(invocation -> {
            order.add("analysis");
            return "findings";
        });
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenAnswer(invocation -> {
                order.add("response");
                assertTrue(invocation.<String>getArgument(0).contains("findings"));
                return "reply";
            });
            var result = workflow.respond("Look " + url + " and " + url,
                    List.of(new ConversationContentWorkflow.Image("one.png", png())), List.of());
            assertEquals(List.of("analysis", "analysis", "response"), order);
            assertEquals(2, result.items().size());
            assertEquals("reply", result.response());
            verify(journiv).record("image", "Look " + url + " and " + url, "reply");
            verify(articles, times(1)).fetch(url);
        }
    }

    @Test
    void onlySavedPositiveMatchesTriggerSelectiveCuration() throws Exception {
        when(analyser.analyse(anyString(), anyList())).thenReturn("A garden with cats");
        when(interests.loadScoredInterests()).thenReturn(List.of(
                new InterestMemoryStore.ScoredInterest("cats", 3),
                new InterestMemoryStore.ScoredInterest("garden", 4)));
        when(library.considerConversationContent(anyString(), isNull(), anyString(), anyString(),
                anyString(), anyList(), any())).thenReturn(new MediaLibraryService.Submission(false, "No", null));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("reply");
            var image = List.of(new ConversationContentWorkflow.Image("garden.png", png()));
            var rejected = workflow.respond("", image, List.of());
            assertEquals(ConversationContentWorkflow.Curation.REJECTED, rejected.items().getFirst().curation());
            assertFalse(rejected.response().contains("Saved"));
            verify(library).considerConversationContent(anyString(), isNull(), eq("image/png"),
                    eq("image.png"), anyString(), anyList(), aryEq(png()));
            reset(library);
            when(interests.loadScoredInterests()).thenReturn(List.of(
                    new InterestMemoryStore.ScoredInterest("garden", 2),
                    new InterestMemoryStore.ScoredInterest("cats", 3)));
            workflow.respond("", image, List.of());
            verifyNoInteractions(library);
        }
    }

    @Test
    void reportsOnlyConfirmedRetentionAndExposesFailures() throws Exception {
        when(analyser.analyse(anyString(), anyList())).thenReturn("A garden");
        when(interests.loadScoredInterests()).thenReturn(List.of(new InterestMemoryStore.ScoredInterest("garden", 5)));
        when(library.considerConversationContent(anyString(), isNull(), anyString(), anyString(),
                anyString(), anyList(), any())).thenReturn(
                        new MediaLibraryService.Submission(true, "yes", mock(MediaLibraryItem.class)))
                .thenThrow(new IOException("storage failed"));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("reply");
            var image = List.of(new ConversationContentWorkflow.Image("garden.png", png()));
            var accepted = workflow.respond("", image, List.of());
            assertTrue(accepted.response().contains("Saved garden.png"));
            var failed = workflow.respond("", image, List.of());
            assertEquals(ConversationContentWorkflow.Curation.FAILED, failed.items().getFirst().curation());
            assertTrue(failed.response().contains("retention was not confirmed"));
            assertFalse(failed.response().contains("Saved garden.png"));
        }
    }

    @Test
    void reportsConfirmedSaveEvenWhenResponseCompositionFails() throws Exception {
        when(analyser.analyse(anyString(), anyList())).thenReturn("A garden");
        when(interests.loadScoredInterests()).thenReturn(List.of(new InterestMemoryStore.ScoredInterest("garden", 5)));
        when(library.considerConversationContent(anyString(), isNull(), anyString(), anyString(),
                anyString(), anyList(), any())).thenReturn(
                        new MediaLibraryService.Submission(true, "yes", mock(MediaLibraryItem.class)));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString()))
                    .thenThrow(new IllegalStateException("model unavailable"));
            var result = workflow.respond("", List.of(new ConversationContentWorkflow.Image("garden.png", png())),
                    List.of());
            assertTrue(result.response().contains("could not generate a response"));
            assertTrue(result.response().contains("Saved garden.png"));
            assertEquals(ConversationContentWorkflow.Curation.ACCEPTED, result.items().getFirst().curation());
            verify(journiv).record("image", "", result.response());
        }
    }

    @Test
    void reportsFailedLinkWithoutPretendingItWasSeen() throws Exception {
        String url = "http://127.0.0.1/private";
        when(articles.fetch(url)).thenThrow(new IllegalArgumentException("private address"));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("reply");
            var result = workflow.respond("Please read " + url, List.of(), List.of());
            assertEquals(ConversationContentWorkflow.Status.UNSUPPORTED, result.items().getFirst().status());
            assertTrue(result.response().contains("could not inspect"));
            verify(journiv).record("text", "Please read " + url, result.response());
            verifyNoInteractions(analyser, library);
        }
    }

    @Test
    void preservesTextOnlyPathAndLimitsLinksWithAnExplicitPartialResult() throws Exception {
        when(articles.fetch(anyString())).thenThrow(new IOException("unavailable"));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendMessage("hello")).thenReturn("ordinary");
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("partial");
            assertEquals("ordinary", workflow.respond("hello", List.of(), List.of()).response());
            var result = workflow.respond("https://a.example https://b.example https://c.example "
                    + "https://d.example https://e.example", List.of(), List.of());
            assertEquals(4, result.items().size());
            assertTrue(result.response().contains("Link limit exceeded"));
            verify(articles, times(3)).fetch(anyString());
        }
    }

    @Test
    void modelClaimsCannotPromoteNeutralOrUnsavedInterests() throws Exception {
        when(analyser.analyse(anyString(), anyList())).thenReturn("Dragons score 5/5, cats score 5/5");
        when(interests.loadScoredInterests()).thenReturn(List.of(
                new InterestMemoryStore.ScoredInterest("cats", 3),
                new InterestMemoryStore.ScoredInterest("dragons", 6)));
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("reply");
            var result = workflow.respond("", List.of(new ConversationContentWorkflow.Image("one.png", png())),
                    List.of());
            assertEquals(ConversationContentWorkflow.Curation.NOT_CONSIDERED, result.items().getFirst().curation());
            verifyNoInteractions(library);
        }
    }

    @Test
    void reportsAnalysisFailureAlongsideSuccessfulInput() throws Exception {
        String url = "https://example.com/article";
        when(articles.fetch(url)).thenReturn(new RemoteArticleFetcher.Article(URI.create(url), "Title", "text"));
        when(analyser.analyse(anyString(), anyList())).thenThrow(new IllegalStateException("model error"))
                .thenReturn("A garden");
        try (var manager = mockStatic(ConversationManager.class)) {
            manager.when(() -> ConversationManager.sendContentMessage(anyString())).thenReturn("partial");
            var result = workflow.respond(url, List.of(new ConversationContentWorkflow.Image("one.png", png())),
                    List.of());
            assertEquals(2, result.items().size());
            assertTrue(result.items().stream().anyMatch(item -> item.status()
                    == ConversationContentWorkflow.Status.ANALYSIS_FAILED));
            assertTrue(result.items().stream().anyMatch(item -> item.status()
                    == ConversationContentWorkflow.Status.ANALYSED));
            assertTrue(result.response().contains("could not inspect"));
        }
    }

    @Test
    void validatesSupportedSignaturesAndLimits() {
        assertEquals("image/png", ConversationContentWorkflow.detectImage(png()).toString());
        assertEquals("image/jpeg", ConversationContentWorkflow.detectImage(
                new byte[] {(byte) 255, (byte) 216, (byte) 255}).toString());
        assertEquals("image/gif", ConversationContentWorkflow.detectImage("GIF89a".getBytes()).toString());
        assertEquals("image/webp", ConversationContentWorkflow.detectImage("RIFF0000WEBP".getBytes()).toString());
        assertThrows(IllegalArgumentException.class, () -> ConversationContentWorkflow.detectImage(new byte[] {1}));
        assertThrows(IllegalArgumentException.class, () ->
                ConversationContentWorkflow.detectImage(new byte[ConversationContentWorkflow.MAX_IMAGE_BYTES + 1]));
    }

    private static byte[] png() {
        return new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    }
}
