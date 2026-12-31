package com.minerva.api.personality;

import com.minerva.core.personality.PersonalityPromptStore;
import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@Tag("ContinuousIntegration")
class MediaPersonalityWorkflowIntegrationTests {
    private static final List<String> SAMPLE_PAGES = List.of(
            "639943991806279680.html",
            "640880051192217600.html",
            "731717751510581249.html",
            "806031500234620928.html"
    );
    private static final List<ImageFixture> IMAGE_FIXTURES = List.of(
            new ImageFixture("779224415611256832_0.jpg", "image/jpeg", "image/jpeg"),
            new ImageFixture("774972759111532544_0.png", "image/png", "image/png"),
            new ImageFixture("785559147821367296_0.webp", "image/webp", "image/webp"),
            new ImageFixture("682436876519473152_0.gif", "image/gif", "image/png")
    );
    private static final String VIDEO_FIXTURE = "731543319053778944_0.mp4";

    @TempDir
    Path tempDirectory;

    private MockMvc mockMvc;
    private PersonalityPromptStore promptStore;
    private InterestMemoryStore memoryStore;
    private MediaDocumentExtractor extractor;
    private RemoteMediaFetcher fetcher;
    private VideoFrameExtractor videoFrameExtractor;
    private PersonalityAnalyzer analyzer;
    private PersonalityImageOpinionService imageOpinionService;
    private RemoteArticleFetcher articleFetcher;
    private List<java.net.URI> fetchedMedia;
    private List<RemoteMediaFetcher.MediaAsset> analyzedMedia;
    private RemoteMediaFetcher.MediaAsset imageSentForOpinion;

    @BeforeEach
    void setUp() throws Exception {
        promptStore = new PersonalityPromptStore(tempDirectory.resolve("personality.md"));
        memoryStore = new InterestMemoryStore(tempDirectory.resolve("memories.md"));
        extractor = new MediaDocumentExtractor();
        fetchedMedia = new ArrayList<>();

        fetcher = mock(RemoteMediaFetcher.class);
        when(fetcher.fetch(anyList())).thenAnswer(invocation -> {
            List<java.net.URI> references = invocation.getArgument(0);
            if (references.size() > 50) {
                throw new IllegalArgumentException("The HTML file references more than 50 media items.");
            }
            fetchedMedia.addAll(references);
            return references.stream()
                    .map(uri -> new RemoteMediaFetcher.MediaAsset(uri, "image/png", new byte[] {1, 2, 3}))
                    .toList();
        });

        videoFrameExtractor = mock(VideoFrameExtractor.class);
        when(videoFrameExtractor.extract(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(new byte[] {1, 2, 3}));
        analyzer = mock(PersonalityAnalyzer.class);
        when(analyzer.compact(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(analyzer.generateLongTermGoals(anyString(), anyList()))
                .thenReturn(List.of("Learn about the world", "Explore useful skills", "Create something meaningful"));
        analyzedMedia = new ArrayList<>();
        when(analyzer.analyze(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString()
        )).thenAnswer(invocation -> {
            MediaDocumentExtractor.Extraction extraction = invocation.getArgument(0);
            List<RemoteMediaFetcher.MediaAsset> media = invocation.getArgument(1);
            analyzedMedia.clear();
            analyzedMedia.addAll(media);
            String guidance = invocation.getArgument(3);
            return "Updated from " + extraction.tags().size() + " interest tags with guidance: " + guidance;
        });
        imageOpinionService = mock(PersonalityImageOpinionService.class);
        when(imageOpinionService.analyze(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()
        )).thenAnswer(invocation -> {
            imageSentForOpinion = invocation.getArgument(0);
            return "A description of the uploaded image.";
        });
        articleFetcher = mock(RemoteArticleFetcher.class);

        var service = new MediaPersonalityService(
                extractor,
                fetcher,
                new MediaPreprocessor(videoFrameExtractor),
                analyzer,
                imageOpinionService,
                promptStore,
                memoryStore
        );
        ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setSuffix(".html");
        templateResolver.setTemplateMode(TemplateMode.HTML);
        templateResolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
        viewResolver.setTemplateEngine(templateEngine);
        mockMvc = MockMvcBuilders.standaloneSetup(new PersonalityController(
                        service, articleFetcher, new CustomizationStore(tempDirectory.resolve("customization.json")),
                        mock(VoiceService.class)))
                .setViewResolvers(viewResolver)
                .build();
    }

    @Test
    void editsPromptWhileAnUploadIsPreparingAndRetainsTheEdit() throws Exception {
        var preparing = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            preparing.countDown();
            if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new java.io.IOException("Timed out waiting for test release.");
            }
            return List.of();
        }).when(fetcher).fetch(anyList());
        org.mockito.Mockito.doAnswer(invocation -> invocation.<String>getArgument(2) + " Analysed.")
                .when(analyzer).analyze(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        var file = new MockMultipartFile("file", "page.html", "text/html", "<p>Example</p>".getBytes());
        try (var callers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var upload = callers.submit(() -> mockMvc.perform(multipart("/personality/upload")
                    .file(file).param("guidance", "")).andExpect(status().isOk()).andReturn());
            try {
                assertTrue(preparing.await(5, java.util.concurrent.TimeUnit.SECONDS));
                callers.submit(() -> mockMvc.perform(post("/personality/prompt")
                        .param("personalityPrompt", "Edited.")).andExpect(status().isOk()).andReturn())
                        .get(5, java.util.concurrent.TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            upload.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("Edited. Analysed.", promptStore.load());
        }
    }

    @Test
    void uploadsSevenHundredHtmlPagesInOneZip() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(bytes)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("/style.css"));
            zip.write("body { color: red; }".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            for (int index = 0; index < 700; index++) {
                zip.putNextEntry(new java.util.zip.ZipEntry("pages/" + index + ".html"));
                zip.write("<p>Gardens</p>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }

        var result = mockMvc.perform(multipart("/personality/upload")
                        .file(new MockMultipartFile("zipFile", "pages.zip", "application/zip", bytes.toByteArray()))
                        .param("guidance", "I like these"))
                .andExpect(status().isOk())
                .andReturn();

        assertTrue(result.getModelAndView().getModel().get("success").toString().contains("Processed 700 ZIP file"));
        assertFalse(result.getModelAndView().getModel().containsKey("error"));
        assertEquals("Updated from 0 interest tags with guidance: I like these", promptStore.load());
    }

    @Test
    void uploadsMixedZipWithGuidanceAndReportsUnsupportedEntries() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(bytes)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("folder/page.html"));
            zip.write("<span class=\"tag\">Gardens</span>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new java.util.zip.ZipEntry("folder/image.png"));
            zip.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
            zip.closeEntry();
            zip.putNextEntry(new java.util.zip.ZipEntry("folder/notes.txt"));
            zip.write(new byte[] {1});
            zip.closeEntry();
        }

        var result = mockMvc.perform(multipart("/personality/upload")
                        .file(new MockMultipartFile("zipFile", "pages.zip", "application/zip", bytes.toByteArray()))
                        .param("guidance", "I like these"))
                .andExpect(status().isOk())
                .andExpect(view().name("personality"))
                .andReturn();

        assertTrue(result.getModelAndView().getModel().get("success").toString().contains("Processed 2 ZIP file"));
        assertTrue(result.getModelAndView().getModel().get("error").toString().contains("folder/notes.txt"));
        assertEquals("Updated from 0 interest tags with guidance: I like these", promptStore.load());
        assertTrue(Files.readString(tempDirectory.resolve("memories.md")).contains("Gardens"));
    }

    @Test
    void updatesPersonalityFromArticleAndUserComment() throws Exception {
        String articleUrl = "https://news.example.test/story";
        when(articleFetcher.fetch(articleUrl)).thenReturn(new RemoteArticleFetcher.Article(
                java.net.URI.create(articleUrl), "A thoughtful story", "The article discusses quiet gardens."));

        var result = mockMvc.perform(multipart("/personality/upload")
                        .param("articleUrl", articleUrl)
                        .param("articleComment", "I enjoy its calm perspective."))
                .andExpect(status().isOk())
                .andExpect(view().name("personality"))
                .andReturn();

        assertEquals("Updated from 0 interest tags with guidance: I enjoy its calm perspective.",
                promptStore.load());
        assertTrue(result.getModelAndView().getModel().get("success")
                .toString().contains("Article analysis complete"));
        org.mockito.Mockito.verify(articleFetcher).fetch(articleUrl);
    }

    @Test
    void uploadsAllSamplePagesThroughThePersonalityWorkflow() throws Exception {
        var expectedTags = new LinkedHashSet<String>();
        int expectedMediaCount = 0;
        int lastSuccessfulPageTagCount = 0;

        for (var samplePage : samplePages()) {
            var upload = new MockMultipartFile("file", samplePage.filename(), "text/html", samplePage.html());
            var extracted = extractor.extract(upload);
            String previousPrompt = promptStore.load();
            Path memoriesPath = tempDirectory.resolve("memories.md");
            String previousMemories = Files.exists(memoriesPath) ? Files.readString(memoriesPath) : null;

            var result = mockMvc.perform(multipart("/personality/upload")
                            .file(upload)
                            .param("guidance", "I enjoy this kind of art."))
                    .andExpect(status().isOk())
                    .andExpect(view().name("personality"))
                    .andReturn();

            var resultModel = result.getModelAndView().getModel();
            if (extracted.mediaUrls().size() > 50) {
                assertTrue(resultModel.containsKey("error"), resultModel.toString());
                assertTrue(((String) resultModel.get("error")).contains("more than 50 media items"));
                assertFalse(resultModel.containsKey("success"));
                assertEquals(previousPrompt, promptStore.load());
                String memoriesAfter = Files.exists(memoriesPath) ? Files.readString(memoriesPath) : null;
                assertEquals(previousMemories, memoriesAfter);
            } else {
                expectedTags.addAll(extracted.tags());
                expectedMediaCount += extracted.mediaUrls().size();
                lastSuccessfulPageTagCount = extracted.tags().size();
                assertFalse(resultModel.containsKey("error"), resultModel.toString());
                assertTrue(((String) resultModel.get("success")).contains("Analysis complete"));
                assertTrue(promptStore.load().startsWith("Updated from "));
                assertTrue(promptStore.load().contains("I enjoy this kind of art."));
            }
        }

        assertEquals(expectedMediaCount, fetchedMedia.size());
        assertFalse(fetchedMedia.isEmpty(), "The sample pages should exercise referenced media retrieval.");
        assertTrue(fetchedMedia.stream().allMatch(uri ->
                uri.getScheme().equalsIgnoreCase("https")
                        && (uri.getHost().endsWith("tumblr.com") || uri.getHost().equals("media.example.test"))));

        String persistedMemories = Files.readString(tempDirectory.resolve("memories.md"));
        for (String tag : expectedTags) {
            assertTrue(persistedMemories.contains("- 3 | " + tag), "Missing persisted interest tag: " + tag);
        }
        assertTrue(expectedTags.size() >= 10, "The sample pages should cover multiple interest tags.");
        assertTrue(promptStore.load().contains(lastSuccessfulPageTagCount + " interest tags"));
    }

    @Test
    void processesHtmlBatchesAndIdentifiesUnsupportedFiles() throws Exception {
        var result = mockMvc.perform(multipart("/personality/upload")
                        .file(new MockMultipartFile("htmlFiles", "good.html", "text/html",
                                "<span class=\"tag\">Watercolor</span>".getBytes()))
                        .file(new MockMultipartFile("htmlFiles", "wrong.pdf", "application/pdf",
                                "%PDF-1.7".getBytes()))
                        .param("guidance", "I enjoy these pages."))
                .andExpect(status().isOk())
                .andExpect(view().name("personality"))
                .andReturn();

        var resultModel = result.getModelAndView().getModel();
        assertTrue(((String) resultModel.get("success")).contains("Processed 1 HTML file"));
        assertTrue(((String) resultModel.get("error")).contains("wrong.pdf"));
        assertTrue(Files.readString(tempDirectory.resolve("memories.md")).contains("- 3 | Watercolor"));
        assertTrue(promptStore.load().contains("I enjoy these pages."));
    }

    @Test
    void addsReviewsAndUpdatesScoredPreferencesThroughThePage() throws Exception {
        mockMvc.perform(get("/personality/interests"))
                .andExpect(status().isOk())
                .andExpect(view().name("interests"));

        mockMvc.perform(multipart("/personality/interests")
                        .param("keyword", "Watercolor")
                        .param("score", "2"))
                .andExpect(status().isOk())
                .andExpect(view().name("interests"));
        assertEquals(List.of(new InterestMemoryStore.ScoredInterest("Watercolor", 2)),
                memoryStore.loadScoredInterests());

        mockMvc.perform(multipart("/personality/interests")
                        .param("keyword", "Watercolor")
                        .param("score", "5"))
                .andExpect(status().isOk())
                .andExpect(view().name("interests"));
        assertEquals(List.of(new InterestMemoryStore.ScoredInterest("Watercolor", 5)),
                memoryStore.loadScoredInterests());

        var invalidUpdate = mockMvc.perform(multipart("/personality/interests")
                        .param("keyword", "Watercolor")
                        .param("score", "6"))
                .andExpect(status().isOk())
                .andExpect(view().name("interests"))
                .andReturn();
        assertTrue(invalidUpdate.getModelAndView().getModel().containsKey("error"));
        assertEquals(List.of(new InterestMemoryStore.ScoredInterest("Watercolor", 5)),
                memoryStore.loadScoredInterests());
        assertTrue(memoryStore.appendScoredPreferences("Unchanged base prompt.")
                .contains("- 5/5: Watercolor"));
    }

    @Test
    void uploadsSupportedImageFixturesThroughThePersonalityWorkflow() throws Exception {
        for (ImageFixture fixture : IMAGE_FIXTURES) {
            byte[] content = resourceBytes(fixture.filename());
            var result = mockMvc.perform(multipart("/personality/upload")
                            .file(new MockMultipartFile("file", fixture.filename(), fixture.uploadContentType(), content))
                            .param("comment", "I like this image."))
                    .andExpect(status().isOk())
                    .andExpect(view().name("personality"))
                    .andReturn();

            var resultModel = result.getModelAndView().getModel();
            assertFalse(resultModel.containsKey("error"), resultModel.toString());
            assertTrue(((String) resultModel.get("success")).contains("1 media item"));
            assertTrue(promptStore.load().startsWith("Updated from 0 interest tags"));
            assertEquals(fixture.processedContentType(), imageSentForOpinion.contentType(), fixture.filename());
            if (fixture.filename().endsWith(".gif")) {
                assertTrue(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(imageSentForOpinion.content())) != null);
            } else {
                assertTrue(java.util.Arrays.equals(content, imageSentForOpinion.content()), fixture.filename());
            }
        }
    }

    @Test
    void processesReferencedVideoFramesThroughThePersonalityWorkflow() throws Exception {
        byte[] video = resourceBytes(VIDEO_FIXTURE);
        byte[] extractedFrame = resourceBytes("774972759111532544_0.png");
        var uri = java.net.URI.create("https://media.example.test/" + VIDEO_FIXTURE);
        org.mockito.Mockito.doAnswer(invocation -> List.of(
                new RemoteMediaFetcher.MediaAsset(uri, "video/mp4", video)
        )).when(fetcher).fetch(anyList());
        when(videoFrameExtractor.extract(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(extractedFrame));
        var html = new MockMultipartFile("file", "video.html", "text/html",
                ("<video src=\"" + uri + "\"></video>").getBytes(java.nio.charset.StandardCharsets.UTF_8));

        var result = mockMvc.perform(multipart("/personality/upload")
                        .file(html)
                        .param("guidance", "I enjoy these videos."))
                .andExpect(status().isOk())
                .andExpect(view().name("personality"))
                .andReturn();

        var resultModel = result.getModelAndView().getModel();
        assertFalse(resultModel.containsKey("error"), resultModel.toString());
        assertTrue(promptStore.load().contains("I enjoy these videos."));
        assertEquals(1, analyzedMedia.size());
        assertEquals("image/png", analyzedMedia.getFirst().contentType());
        assertTrue(java.util.Arrays.equals(extractedFrame, analyzedMedia.getFirst().content()));
    }

    private static List<SamplePage> samplePages() throws Exception {
        List<SamplePage> pages = new ArrayList<>();
        for (String filename : SAMPLE_PAGES) {
            var resource = new ClassPathResource(filename);
            if (resource.exists()) {
                try (var input = resource.getInputStream()) {
                    pages.add(new SamplePage(filename, input.readAllBytes()));
                }
            } else {
                pages.add(new SamplePage(filename, fallbackHtml(filename)));
            }
        }
        return List.copyOf(pages);
    }

    private static byte[] fallbackHtml(String filename) {
        StringBuilder html = new StringBuilder("<html><body><p>Example local preference page.</p>");
        List<String> tags = switch (filename) {
            case "639943991806279680.html" -> List.of(
                    "x-men", "krakoa", "marvel", "marvel comics", "the five", "hope summers",
                    "tempest", "proteus", "egg", "elixir", "mutants", "family");
            case "640880051192217600.html" -> List.of(
                    "warhammer", "warhammer age of sigmar", "age of sigmar", "vampires", "soulblight");
            default -> List.of();
        };
        for (String tag : tags) {
            html.append("<span class=\"tag\">").append(tag).append("</span>");
        }
        int imageCount = filename.equals("731717751510581249.html") ? 9 : 1;
        for (int i = 0; i < imageCount; i++) {
            html.append("<img src=\"https://media.example.test/")
                    .append(filename).append("-").append(i).append(".png\">");
        }
        return html.append("</body></html>").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] resourceBytes(String filename) throws Exception {
        try (var input = new ClassPathResource(filename).getInputStream()) {
            return input.readAllBytes();
        }
    }

    private record SamplePage(String filename, byte[] html) {
    }

    private record ImageFixture(String filename, String uploadContentType, String processedContentType) {
    }
}
