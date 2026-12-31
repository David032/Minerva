package com.minerva.core.memory;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.minerva.utils.Directory;
import com.minerva.utils.FileManager;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Persists typed memories separately from legacy AutoMemory files so missing provenance is never guessed.
 */
public class MemoryRecordStore {
    private static final Gson GSON = new Gson();
    private static final Type RECORD_LIST_TYPE = new TypeToken<List<MemoryRecord>>() {}.getType();
    private static final int SEARCH_LIMIT = 50;
    private final Path path;

    /**
     * Creates a record store under the application's memories directory.
     */
    @Autowired
    public MemoryRecordStore(FileManager fileManager) {
        this(Path.of(fileManager.getDirectoryPath(Directory.MEMORIES)));
    }

    /**
     * Creates a record store under an explicit memories root, primarily for isolated tests.
     *
     * @param memoriesRoot directory shared with the existing memory tools
     */
    public MemoryRecordStore(Path memoriesRoot) {
        this.path = memoriesRoot.resolve("typed-memory").resolve("records.json");
    }

    /**
     * Saves externally sourced knowledge with its source, retrieval time, and uncertainty.
     *
     * @param subject subject of the claim
     * @param claim concise externally sourced claim
     * @param sourceUri source URI
     * @param sourceTitle source title
     * @param retrievedAt time the source was consulted
     * @param confidence confidence from zero to one, or {@code null} when uncertainty is supplied
     * @param uncertainty uncertainty note, or {@code null} when confidence is supplied
     * @return the saved record
     * @throws IOException if the store cannot be read or written
     * @throws IllegalArgumentException if required provenance is invalid
     */
    public synchronized MemoryRecord recordKnowledge(String subject, String claim, String sourceUri,
                                                       String sourceTitle, String retrievedAt,
                                                       Double confidence, String uncertainty) throws IOException {
        requireWebUri(sourceUri);
        requireText(sourceTitle, "Source title");
        requireInstant(retrievedAt, "Retrieval time");
        if ((confidence == null) == isBlank(uncertainty)) {
            throw new IllegalArgumentException("Provide a confidence score or an uncertainty note.");
        }
        if (confidence != null && (!Double.isFinite(confidence) || confidence < 0 || confidence > 1)) {
            throw new IllegalArgumentException("Confidence must be between zero and one.");
        }
        if (uncertainty != null && uncertainty.length() > 500) {
            throw new IllegalArgumentException("Uncertainty note must be 500 characters or fewer.");
        }
        MemoryRecord record = new MemoryRecord(UUID.randomUUID().toString(), cleanText(subject, "Subject"),
                cleanText(claim, "Claim"), MemoryRecord.Kind.KNOWLEDGE, sourceTitle, Instant.now().toString(),
                sourceUri, sourceTitle, retrievedAt, confidence, blankToNull(uncertainty), null, null,
                List.of(), null, null);
        return append(record);
    }

    /**
     * Saves a claim about the user while preserving whether it was stated or inferred.
     *
     * @param subject subject of the remembered detail
     * @param claim concise claim about what the user said or experienced
     * @param origin either {@code explicit} or {@code inferred}
     * @param eventAt time of the event, or blank if unknown
     * @return the saved record
     * @throws IOException if the store cannot be read or written
     * @throws IllegalArgumentException if user-memory provenance is invalid
     */
    public synchronized MemoryRecord recordUserMemory(String subject, String claim, String origin, String eventAt)
            throws IOException {
        MemoryRecord.UserMemoryOrigin memoryOrigin;
        try {
            memoryOrigin = MemoryRecord.UserMemoryOrigin.valueOf(origin.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("User memory origin must be explicit or inferred.", e);
        }
        String eventTime = blankToNull(eventAt);
        if (eventTime != null) {
            requireInstant(eventTime, "Event time");
        }
        MemoryRecord record = new MemoryRecord(UUID.randomUUID().toString(), cleanText(subject, "Subject"),
                cleanText(claim, "Claim"), MemoryRecord.Kind.USER_MEMORY, "user", Instant.now().toString(),
                null, null, null, null, null, memoryOrigin, eventTime, List.of(), null, null);
        return append(record);
    }

    /**
     * Saves a revisable companion assessment linked to existing typed evidence.
     *
     * @param subject subject of the assessment
     * @param claim concise current assessment
     * @param evidenceRecordIds identifiers of supporting typed records
     * @param supersedesOpinionId prior opinion identifier, or blank for a new assessment
     * @return the saved opinion
     * @throws IOException if the store cannot be read or written
     * @throws IllegalArgumentException if evidence or revision provenance is invalid
     */
    public synchronized MemoryRecord recordOpinion(String subject, String claim, List<String> evidenceRecordIds,
                                                    String supersedesOpinionId) throws IOException {
        String cleanSubject = cleanText(subject, "Subject");
        String cleanClaim = cleanText(claim, "Claim");
        if (evidenceRecordIds == null || evidenceRecordIds.isEmpty()
                || evidenceRecordIds.stream().anyMatch(MemoryRecordStore::isBlank)
                || new HashSet<>(evidenceRecordIds).size() != evidenceRecordIds.size()) {
            throw new IllegalArgumentException("A companion opinion must cite one or more distinct evidence record IDs.");
        }
        List<MemoryRecord> records = new ArrayList<>(readRecords());
        Set<String> knownIds = new HashSet<>();
        records.forEach(record -> knownIds.add(record.id()));
        if (!knownIds.containsAll(evidenceRecordIds)) {
            throw new IllegalArgumentException("Every evidence ID must refer to an existing typed memory record.");
        }
        String previousId = blankToNull(supersedesOpinionId);
        if (previousId != null) {
            int previousIndex = findIndex(records, previousId);
            if (previousIndex < 0) {
                throw new IllegalArgumentException("The opinion being revised does not exist.");
            }
            MemoryRecord previous = records.get(previousIndex);
            if (previous.kind() != MemoryRecord.Kind.MINERVA_OPINION
                    || !previous.subject().equalsIgnoreCase(cleanSubject)
                    || previous.supersededByOpinionId() != null) {
                throw new IllegalArgumentException("Only the current opinion for the same subject can be revised.");
            }
        }
        MemoryRecord opinion = new MemoryRecord(UUID.randomUUID().toString(), cleanSubject, cleanClaim,
                MemoryRecord.Kind.MINERVA_OPINION, "companion", Instant.now().toString(),
                null, null, null, null, null, null, null, List.copyOf(evidenceRecordIds), previousId, null);
        validate(opinion);
        if (previousId != null) {
            int previousIndex = findIndex(records, previousId);
            records.set(previousIndex, records.get(previousIndex).supersededBy(opinion.id()));
        }
        records.add(opinion);
        write(records);
        return opinion;
    }

    /**
     * Finds recent typed records whose subject, claim, or provenance matches every query term.
     *
     * @param query one or more words describing the subject
     * @return up to fifty matching records, newest first
     * @throws IOException if the store cannot be read
     * @throws IllegalArgumentException if the query is blank
     */
    public synchronized List<MemoryRecord> search(String query) throws IOException {
        String cleanQuery = cleanText(query, "Search query").toLowerCase(Locale.ROOT);
        String[] terms = cleanQuery.split("\\s+");
        List<MemoryRecord> records = readRecords();
        return records.stream()
                .filter(record -> Arrays.stream(terms).allMatch(searchableText(record)::contains))
                .sorted((left, right) -> Instant.parse(right.recordedAt()).compareTo(Instant.parse(left.recordedAt())))
                .limit(SEARCH_LIMIT)
                .toList();
    }

    private synchronized MemoryRecord append(MemoryRecord record) throws IOException {
        validate(record);
        List<MemoryRecord> records = new ArrayList<>(readRecords());
        records.add(record);
        write(records);
        return record;
    }

    private List<MemoryRecord> readRecords() throws IOException {
        if (Files.notExists(path)) {
            return List.of();
        }
        try {
            List<MemoryRecord> records = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8),
                    RECORD_LIST_TYPE);
            if (records == null) {
                throw new IOException("Typed memory record file is empty or invalid.");
            }
            Set<String> ids = new HashSet<>();
            for (MemoryRecord record : records) {
                validate(record);
                if (!ids.add(record.id())) {
                    throw new IOException("Typed memory records contain duplicate IDs.");
                }
            }
            validateRelationships(records, ids);
            return records;
        } catch (JsonParseException e) {
            throw new IOException("Could not read typed memory records.", e);
        } catch (IllegalArgumentException e) {
            throw new IOException("Typed memory records contain invalid provenance.", e);
        }
    }

    private void write(List<MemoryRecord> records) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "typed-memory-", ".tmp");
        try {
            Files.writeString(temporary, GSON.toJson(records), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void validate(MemoryRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("Typed memory record is missing.");
        }
        cleanText(record.id(), "Record ID");
        cleanText(record.subject(), "Subject");
        cleanText(record.claim(), "Claim");
        cleanText(record.attribution(), "Attribution");
        requireInstant(record.recordedAt(), "Recorded time");
        if (record.kind() == null || record.evidenceRecordIds() == null) {
            throw new IllegalArgumentException("Typed memory record kind and evidence list are required.");
        }
        switch (record.kind()) {
            case KNOWLEDGE -> {
                requireWebUri(record.sourceUri());
                requireText(record.sourceTitle(), "Source title");
                requireInstant(record.retrievedAt(), "Retrieval time");
                if ((record.confidence() == null) == isBlank(record.uncertainty())) {
                    throw new IllegalArgumentException("Knowledge needs confidence or an uncertainty note.");
                }
                if (record.confidence() != null
                        && (!Double.isFinite(record.confidence()) || record.confidence() < 0
                        || record.confidence() > 1)) {
                    throw new IllegalArgumentException("Knowledge confidence must be between zero and one.");
                }
                if (!record.attribution().equals(record.sourceTitle())
                        || record.userMemoryOrigin() != null || record.eventAt() != null
                        || !isBlank(record.supersedesOpinionId()) || !isBlank(record.supersededByOpinionId())) {
                    throw new IllegalArgumentException("Knowledge attribution or provenance fields are inconsistent.");
                }
            }
            case USER_MEMORY -> {
                if (record.userMemoryOrigin() == null || !record.attribution().equals("user")) {
                    throw new IllegalArgumentException("User memories require user attribution and explicit/inferred origin.");
                }
                if (record.eventAt() != null) {
                    requireInstant(record.eventAt(), "Event time");
                }
                if (record.sourceUri() != null || record.sourceTitle() != null || record.retrievedAt() != null
                        || record.confidence() != null || !isBlank(record.uncertainty())
                        || !record.evidenceRecordIds().isEmpty()
                        || !isBlank(record.supersedesOpinionId()) || !isBlank(record.supersededByOpinionId())) {
                    throw new IllegalArgumentException("User memory has unrelated provenance fields.");
                }
            }
            case MINERVA_OPINION -> {
                if (!record.attribution().equals("companion") && !record.attribution().equals("assistant")
                        && !record.attribution().equals("Minerva")
                        || record.evidenceRecordIds() == null
                        || record.evidenceRecordIds().isEmpty()) {
                    throw new IllegalArgumentException("Companion opinions require compatible attribution and linked evidence.");
                }
                if (record.sourceUri() != null || record.sourceTitle() != null || record.retrievedAt() != null
                        || record.confidence() != null || !isBlank(record.uncertainty())
                        || record.userMemoryOrigin() != null || record.eventAt() != null) {
                    throw new IllegalArgumentException("Companion opinion has unrelated provenance fields.");
                }
            }
        }
    }

    private static String searchableText(MemoryRecord record) {
        return String.join(" ", record.subject(), record.claim(),
                record.sourceTitle() == null ? "" : record.sourceTitle(),
                record.uncertainty() == null ? "" : record.uncertainty()).toLowerCase(Locale.ROOT);
    }

    private static int findIndex(List<MemoryRecord> records, String id) {
        for (int index = 0; index < records.size(); index++) {
            if (records.get(index).id().equals(id)) {
                return index;
            }
        }
        return -1;
    }

    private static void validateRelationships(List<MemoryRecord> records, Set<String> ids) throws IOException {
        for (MemoryRecord record : records) {
            if (record.kind() != MemoryRecord.Kind.MINERVA_OPINION) {
                continue;
            }
            if (record.evidenceRecordIds().stream().anyMatch(id -> !ids.contains(id) || id.equals(record.id()))) {
                throw new IOException("Companion opinion refers to missing or self-referential evidence.");
            }
            if (record.supersedesOpinionId() != null) {
                int previousIndex = findIndex(records, record.supersedesOpinionId());
                if (previousIndex < 0) {
                    throw new IOException("Superseded companion opinion does not exist.");
                }
                MemoryRecord previous = records.get(previousIndex);
                if (previous.kind() != MemoryRecord.Kind.MINERVA_OPINION
                        || !previous.subject().equalsIgnoreCase(record.subject())
                        || !record.id().equals(previous.supersededByOpinionId())) {
                    throw new IOException("Companion opinion revision links are inconsistent.");
                }
            }
            if (record.supersededByOpinionId() != null) {
                int newerIndex = findIndex(records, record.supersededByOpinionId());
                if (newerIndex < 0) {
                    throw new IOException("Superseding companion opinion does not exist.");
                }
                MemoryRecord newer = records.get(newerIndex);
                if (newer.kind() != MemoryRecord.Kind.MINERVA_OPINION
                        || !record.id().equals(newer.supersedesOpinionId())) {
                    throw new IOException("Companion opinion revision links are inconsistent.");
                }
            }
        }
    }

    private static String cleanText(String text, String field) {
        if (isBlank(text) || text.length() > 2_000) {
            throw new IllegalArgumentException(field + " must be non-blank and no longer than 2,000 characters.");
        }
        return text.trim();
    }

    private static void requireText(String text, String field) {
        if (isBlank(text) || text.length() > 500) {
            throw new IllegalArgumentException(field + " must be non-blank and no longer than 500 characters.");
        }
    }

    private static void requireWebUri(String value) {
        try {
            URI uri = URI.create(value);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new IllegalArgumentException("Knowledge source must be an absolute HTTP(S) URI.");
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Knowledge source must be an absolute HTTP(S) URI.", e);
        }
    }

    private static void requireInstant(String value, String field) {
        try {
            Instant.parse(value);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException(field + " must be an ISO-8601 timestamp.", e);
        }
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
