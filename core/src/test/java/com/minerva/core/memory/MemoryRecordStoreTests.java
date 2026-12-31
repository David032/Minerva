package com.minerva.core.memory;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class MemoryRecordStoreTests {
    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsEachKindWithProvenanceAndLeavesLegacyMemoriesUnclassified() throws Exception {
        Path legacyMemory = temporaryDirectory.resolve("MEMORY.md");
        String legacyContent = """
                # Existing memory
                The user watched a film and liked it, but the source and attribution are unclear.
                """;
        Files.writeString(legacyMemory, legacyContent);
        MemoryRecordStore store = new MemoryRecordStore(temporaryDirectory);

        MemoryRecord knowledge = store.recordKnowledge("Arrival", "The film was released in 2016.",
                "https://example.com/arrival", "Example Film Guide", "2026-12-31T12:00:00Z", 0.95, null);
        MemoryRecord uncertainKnowledge = store.recordKnowledge("Arrival", "The production budget is disputed.",
                "https://example.com/production", "Example Production Guide", "2026-12-31T12:00:00Z",
                null, "Public estimates differ.");
        MemoryRecord watched = store.recordUserMemory("Arrival", "The user watched the film.",
                "explicit", "2026-12-30T20:00:00Z");
        MemoryRecord inferredMemory = store.recordUserMemory("Arrival", "The user may enjoy similar films.",
                "inferred", "");
        MemoryRecord opinion = store.recordOpinion("Arrival", "The film is thoughtful and restrained.",
                List.of(knowledge.id(), watched.id()), "");

        List<MemoryRecord> loaded = new MemoryRecordStore(temporaryDirectory).search("arrival");

        assertEquals(5, loaded.size());
        assertTrue(loaded.contains(knowledge));
        assertTrue(loaded.contains(uncertainKnowledge));
        assertTrue(loaded.contains(watched));
        assertTrue(loaded.contains(inferredMemory));
        assertTrue(loaded.contains(opinion));
        assertEquals(MemoryRecord.Kind.KNOWLEDGE, knowledge.kind());
        assertEquals("Example Film Guide", knowledge.attribution());
        assertEquals(0.95, knowledge.confidence().doubleValue(), 0.0001);
        assertEquals("Public estimates differ.", uncertainKnowledge.uncertainty());
        assertEquals(MemoryRecord.UserMemoryOrigin.EXPLICIT, watched.userMemoryOrigin());
        assertEquals(MemoryRecord.UserMemoryOrigin.INFERRED, inferredMemory.userMemoryOrigin());
        assertEquals("user", watched.attribution());
        assertEquals("companion", opinion.attribution());
        assertEquals(List.of(knowledge.id(), watched.id()), opinion.evidenceRecordIds());
        Path recordsPath = temporaryDirectory.resolve("typed-memory").resolve("records.json");
        String persisted = Files.readString(recordsPath);
        assertTrue(persisted.contains("\"kind\":\"knowledge\""));
        assertTrue(persisted.contains("\"kind\":\"user_memory\""));
        assertTrue(persisted.contains("\"kind\":\"minerva_opinion\""));
        assertEquals(legacyContent, Files.readString(legacyMemory));
        assertFalse(Files.readString(legacyMemory).contains("knowledge"));

        Files.writeString(recordsPath, persisted.replace("\"attribution\":\"companion\"",
                "\"attribution\":\"assistant\""));
        assertTrue(new MemoryRecordStore(temporaryDirectory).search("arrival").contains(opinion));
    }

    @Test
    void rejectsMissingOrInvalidKnowledgeAndUserProvenance() {
        MemoryRecordStore store = new MemoryRecordStore(temporaryDirectory);

        assertThrows(IllegalArgumentException.class, () -> store.recordKnowledge("Film", "Claim",
                "not-a-uri", "Source", "2026-12-31T12:00:00Z", 0.8, null));
        assertThrows(IllegalArgumentException.class, () -> store.recordKnowledge("Film", "Claim",
                "https://example.com", "Source", "2026-12-31T12:00:00Z", null, null));
        assertThrows(IllegalArgumentException.class, () -> store.recordKnowledge("Film", "Claim",
                "https://example.com", "Source", "not-a-time", null, "Not fully verified."));
        assertThrows(IllegalArgumentException.class, () -> store.recordKnowledge("Film", "Claim",
                "https://example.com", "Source", "2026-12-31T12:00:00Z", 1.1, null));
        assertThrows(IllegalArgumentException.class,
                () -> store.recordUserMemory("Film", "User watched it.", "assumed", ""));
        assertThrows(IllegalArgumentException.class,
                () -> store.recordUserMemory("Film", "User watched it.", "explicit", "last week"));
    }

    @Test
    void requiresExistingEvidenceAndKeepsOpinionRevisionHistory() throws Exception {
        MemoryRecordStore store = new MemoryRecordStore(temporaryDirectory);
        MemoryRecord evidence = store.recordUserMemory("Film", "The user enjoyed the film.", "explicit", "");

        assertThrows(IllegalArgumentException.class,
                () -> store.recordOpinion("Film", "An opinion.", List.of("unknown-id"), ""));
        MemoryRecord original = store.recordOpinion("Film", "The film is well paced.",
                List.of(evidence.id()), "");
        MemoryRecord revised = store.recordOpinion("Film", "The film is deliberately paced.",
                List.of(evidence.id()), original.id());
        List<MemoryRecord> records = new MemoryRecordStore(temporaryDirectory).search("film");

        assertEquals(revised.id(), records.stream().filter(record -> record.id().equals(original.id()))
                .findFirst().orElseThrow().supersededByOpinionId());
        assertEquals(original.id(), records.stream().filter(record -> record.id().equals(revised.id()))
                .findFirst().orElseThrow().supersedesOpinionId());
        assertThrows(IllegalArgumentException.class,
                () -> store.recordOpinion("Film", "Branch from an old opinion.", List.of(evidence.id()), original.id()));
    }

    @Test
    void rejectsMalformedPersistedRecordsInsteadOfGuessingProvenance() throws IOException {
        Path records = temporaryDirectory.resolve("typed-memory").resolve("records.json");
        Files.createDirectories(records.getParent());
        Files.writeString(records, """
                [{"id":"legacy","subject":"Film","claim":"Unknown","kind":"USER_MEMORY","recordedAt":"2026-12-31T12:00:00Z"}]
                """);

        assertThrows(IOException.class, () -> new MemoryRecordStore(temporaryDirectory).search("film"));
    }
}
