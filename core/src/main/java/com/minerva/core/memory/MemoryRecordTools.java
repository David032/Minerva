package com.minerva.core.memory;

import com.google.gson.Gson;
import org.springframework.ai.tool.annotation.Tool;

import java.io.IOException;
import java.util.List;

/**
 * Companion tools for reading and writing provenance-aware long-term memory records.
 */
public class MemoryRecordTools {
    private static final Gson GSON = new Gson();
    private final MemoryRecordStore store;

    /**
     * Creates tools backed by the shared typed memory store.
     *
     * @param store persistent typed memory store
     */
    public MemoryRecordTools(MemoryRecordStore store) {
        this.store = store;
    }

    /**
     * Searches typed records without interpreting unclassified legacy AutoMemory entries.
     *
     * @param query words describing a topic
     * @return matching records as JSON, including their provenance
     * @throws IOException if the store cannot be read
     */
    @Tool(description = "Search typed long-term records by topic. Results retain kind, attribution, source, time, confidence, and evidence links. Does not classify legacy AutoMemory files.")
    public String searchMemoryRecords(String query) throws IOException {
        return GSON.toJson(store.search(query));
    }

    /**
     * Records a sourced external claim, not a user's experience or the companion's opinion.
     *
     * @param subject subject of the sourced claim
     * @param claim concise claim supported by the source
     * @param sourceUri absolute HTTP(S) source URI
     * @param sourceTitle title or publisher of the source
     * @param retrievedAt ISO-8601 time the source was consulted
     * @param confidence confidence from zero to one, or null if only uncertainty is supplied
     * @param uncertainty uncertainty note, or null if confidence is supplied
     * @return saved typed record as JSON
     * @throws IOException if the store cannot be read or written
     */
    @Tool(description = "Save external factual knowledge only after consulting a source. Provide the source URI, title, retrieval timestamp, and either confidence from 0 to 1 or an uncertainty note.")
    public String recordKnowledge(String subject, String claim, String sourceUri, String sourceTitle,
                                  String retrievedAt, Double confidence, String uncertainty) throws IOException {
        return GSON.toJson(store.recordKnowledge(subject, claim, sourceUri, sourceTitle,
                retrievedAt, confidence, uncertainty));
    }

    /**
     * Records what the user stated or experienced, separately from external knowledge and opinions.
     *
     * @param subject subject of the user memory
     * @param claim concise user-attributed claim
     * @param origin {@code explicit} for directly stated details or {@code inferred} for an inference
     * @param eventAt ISO-8601 event time, or blank when unknown
     * @return saved typed record as JSON
     * @throws IOException if the store cannot be read or written
     */
    @Tool(description = "Save a user-attributed memory separately from facts and companion opinions. Set origin to explicit or inferred, and supply an ISO-8601 event time only when known; use an empty string when unknown.")
    public String recordUserMemory(String subject, String claim, String origin, String eventAt) throws IOException {
        return GSON.toJson(store.recordUserMemory(subject, claim, origin, eventAt));
    }

    /**
     * Records a revisable companion assessment linked to existing typed evidence.
     *
     * @param subject subject of the assessment
     * @param claim concise current assessment
     * @param evidenceRecordIds identifiers returned by the typed memory tools
     * @param supersedesOpinionId current opinion being revised, or blank for a new assessment
     * @return saved opinion as JSON
     * @throws IOException if the store cannot be read or written
     */
    @Tool(description = "Save a separate, revisable companion opinion only when requested or useful for future conversations. Cite one or more existing typed record IDs; provide the current opinion ID to revise it, or an empty string for a new opinion.")
    public String recordMinervaOpinion(String subject, String claim, List<String> evidenceRecordIds,
                                       String supersedesOpinionId) throws IOException {
        return GSON.toJson(store.recordOpinion(subject, claim, evidenceRecordIds, supersedesOpinionId));
    }
}
