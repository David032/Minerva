package com.minerva.utils;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class FileManagerTests {
    @TempDir
    Path tempDirectory;

    @Test
    void createsExpectedDirectoriesUnderConfiguredRoot() {
        var manager = new FileManager(tempDirectory.resolve("MinervaOS"));

        assertTrue(Files.isDirectory(Path.of(manager.getDirectoryPath(Directory.UPLOADS))));
        assertTrue(Files.isDirectory(Path.of(manager.getDirectoryPath(Directory.LIBRARY))));
        assertTrue(Files.isDirectory(Path.of(manager.getDirectoryPath(Directory.SKILLS))));
        assertTrue(Files.isDirectory(Path.of(manager.getDirectoryPath(Directory.MEMORIES))));
        assertTrue(Files.isDirectory(Path.of(manager.getDirectoryPath(Directory.LOGS))));
    }

    @Test
    void locatesHeartbeatFileInDataRoot() {
        Path root = tempDirectory.resolve("MinervaOS");
        var manager = new FileManager(root);

        assertEquals(root.resolve("heartbeat.md"), manager.getHeartbeatFilePath());
        assertEquals(root.resolve("memories/heartbeat-memories.json"), manager.getHeartbeatMemoriesPath());
    }

    @Test
    void createsDefaultHeartbeatAfterPersonalityAndInterestsExist() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        var manager = new FileManager(root);
        Files.writeString(root.resolve("personality.md"), "I enjoy science.", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("memories/memories.md"),
                "<!-- minerva-scored-interests:start -->\n- 5 | Science\n"
                        + "<!-- minerva-scored-interests:end -->\n",
                StandardCharsets.UTF_8);

        manager.ensureDefaultHeartbeatFile();

        Path heartbeat = root.resolve("heartbeat.md");
        assertTrue(Files.isRegularFile(heartbeat));
        assertTrue(Files.readString(heartbeat, StandardCharsets.UTF_8).contains("Resonant hourly heartbeat"));
    }

    @Test
    void doesNotCreateDefaultHeartbeatWithoutPrerequisites() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        var manager = new FileManager(root);

        manager.ensureDefaultHeartbeatFile();

        assertTrue(Files.notExists(root.resolve("heartbeat.md")));
    }

    @Test
    void preservesExistingHeartbeatFile() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        var manager = new FileManager(root);
        Files.writeString(root.resolve("personality.md"), "I enjoy science.", StandardCharsets.UTF_8);
        Files.writeString(root.resolve("memories/memories.md"),
                "<!-- minerva-media-interests:start -->\n- Astronomy\n"
                        + "<!-- minerva-media-interests:end -->\n",
                StandardCharsets.UTF_8);
        Files.writeString(root.resolve("heartbeat.md"), "Custom instructions", StandardCharsets.UTF_8);

        manager.ensureDefaultHeartbeatFile();

        assertEquals("Custom instructions",
                Files.readString(root.resolve("heartbeat.md"), StandardCharsets.UTF_8));
    }

    @Test
    void suggestsUpdatedHeartbeatBesideOutdatedFileWithoutReplacingIt() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        var manager = new FileManager(root);
        Files.writeString(root.resolve("heartbeat.md"), "Old instructions", StandardCharsets.UTF_8);

        manager.ensureDefaultHeartbeatFile();

        assertEquals("Old instructions", Files.readString(root.resolve("heartbeat.md"), StandardCharsets.UTF_8));
        String suggestion = Files.readString(root.resolve("heartbeat.md.new"), StandardCharsets.UTF_8);
        assertTrue(suggestion.contains("considerMediaUrl"));
        assertTrue(suggestion.contains("customize"));
    }

    @Test
    void migratesExistingDataFromThePreviousHomeVolumeLayout() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        Path legacySkill = root.resolve("app/MinervaOS/skills/example/SKILL.md");
        Files.createDirectories(legacySkill.getParent());
        Files.writeString(legacySkill, "legacy skill");

        new FileManager(root);

        assertEquals("legacy skill", Files.readString(root.resolve("skills/example/SKILL.md")));
        assertTrue(Files.exists(legacySkill));
    }

    @Test
    void preservesCurrentDataWhenThePreviousVolumeAlsoContainsThatDirectory() throws IOException {
        Path root = tempDirectory.resolve("MinervaOS");
        Path currentSkill = root.resolve("skills/example/SKILL.md");
        Path legacySkill = root.resolve("app/MinervaOS/skills/example/SKILL.md");
        Files.createDirectories(currentSkill.getParent());
        Files.createDirectories(legacySkill.getParent());
        Files.writeString(currentSkill, "current");
        Files.writeString(legacySkill, "legacy");

        new FileManager(root);

        assertEquals("current", Files.readString(currentSkill));
        assertEquals("legacy", Files.readString(legacySkill));
    }

    @Test
    void failsClearlyWhenARequiredDirectoryCannotBeCreated() throws IOException {
        Path root = tempDirectory.resolve("not-a-directory");
        Files.writeString(root, "file");

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> new FileManager(root));

        assertTrue(error.getMessage().contains(root.toAbsolutePath().toString()));
    }

    @Test
    void writesReadsAndDeletesUploadedFile() throws IOException {
        var manager = new FileManager(tempDirectory.resolve("MinervaOS"));
        var contents = new byte[] {1, 2, 3, 4};
        var upload = new MockMultipartFile("upload", "sample.bin", "application/octet-stream", contents);

        Path savedPath = manager.UploadFile(upload.getOriginalFilename(), upload);

        assertArrayEquals(contents, Files.readAllBytes(savedPath));
        assertEquals(savedPath.toFile(), manager.GetFile(savedPath));

        manager.DeleteFile(upload.getOriginalFilename());

        assertFalse(Files.exists(savedPath));
    }

    @Test
    void propagatesUploadFailures() {
        var manager = new FileManager(tempDirectory.resolve("MinervaOS"));
        var upload = new MockMultipartFile("upload", "sample.bin", "application/octet-stream", new byte[] {1});

        assertThrows(IOException.class, () -> manager.UploadFile("missing/sample.bin", upload));
    }

    @Test
    void addsRssFeedsToMemoriesFile() throws IOException {
        var manager = new FileManager(tempDirectory.resolve("MinervaOS"));
        var firstFeed = new RssData();
        firstFeed.setTitle("First feed");
        firstFeed.setLink("https://example.com/first");
        firstFeed.setDescription("First description");
        var secondFeed = new RssData();
        secondFeed.setTitle("Second feed");
        secondFeed.setLink("https://example.com/second");
        secondFeed.setDescription("Second description");

        manager.AddToRssFeeds(firstFeed);
        manager.AddToRssFeeds(secondFeed);

        Path feedsFile = Path.of(manager.getDirectoryPath(Directory.MEMORIES)).resolve("feeds.json");
        var feeds = JsonParser.parseString(Files.readString(feedsFile)).getAsJsonArray();
        assertEquals(2, feeds.size());
        assertEquals("First feed", feeds.get(0).getAsJsonObject().get("title").getAsString());
        assertEquals("https://example.com/second", feeds.get(1).getAsJsonObject().get("link").getAsString());
    }

    @Test
    void getsAndDeletesRssFeedsByNameOrUrl() throws IOException {
        var manager = new FileManager(tempDirectory.resolve("MinervaOS"));
        var firstFeed = new RssData();
        firstFeed.setTitle("First feed");
        firstFeed.setLink("https://example.com/first");
        var secondFeed = new RssData();
        secondFeed.setTitle("Second feed");
        secondFeed.setLink("https://example.com/second");
        manager.AddToRssFeeds(firstFeed);
        manager.AddToRssFeeds(secondFeed);

        assertEquals(2, manager.GetRssFeeds().size());
        assertEquals(1, manager.GetRssFeedsByName("first feed").size());
        assertEquals(2, manager.GetRssFeedsByName("feed").size());
        assertTrue(manager.GetRssFeedsByName("missing").isEmpty());

        manager.DeleteRssFeedByName("First feed");
        assertEquals(1, manager.GetRssFeeds().size());
        assertEquals("Second feed", manager.GetRssFeeds().get(0).getTitle());

        manager.DeleteRssFeedByUrl("https://example.com/second");
        assertTrue(manager.GetRssFeeds().isEmpty());
    }
}
