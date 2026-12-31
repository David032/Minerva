package com.minerva.core.memory;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * A typed, provenance-preserving long-term memory record.
 *
 * @param id stable record identifier
 * @param subject subject the claim concerns
 * @param claim concise stored claim
 * @param kind epistemic kind of the claim
 * @param attribution who or what the claim is attributed to
 * @param recordedAt time the record was saved
 * @param sourceUri source URI for external knowledge
 * @param sourceTitle source title for external knowledge
 * @param retrievedAt time the external source was consulted
 * @param confidence confidence in external knowledge, from zero to one
 * @param uncertainty uncertainty note for external knowledge
 * @param userMemoryOrigin whether a user memory is explicit or inferred
 * @param eventAt time of the remembered event, when known
 * @param evidenceRecordIds typed records supporting an companion opinion
 * @param supersedesOpinionId prior opinion revised by this opinion
 * @param supersededByOpinionId newer opinion that supersedes this opinion
 */
public record MemoryRecord(
        String id,
        String subject,
        String claim,
        Kind kind,
        String attribution,
        String recordedAt,
        String sourceUri,
        String sourceTitle,
        String retrievedAt,
        Double confidence,
        String uncertainty,
        UserMemoryOrigin userMemoryOrigin,
        String eventAt,
        List<String> evidenceRecordIds,
        String supersedesOpinionId,
        String supersededByOpinionId) {

    /** The supported epistemic kinds for typed memory records. */
    public enum Kind {
        @SerializedName("knowledge")
        KNOWLEDGE,
        @SerializedName("user_memory")
        USER_MEMORY,
        @SerializedName("minerva_opinion")
        MINERVA_OPINION
    }

    /** Provenance of a memory about the user. */
    public enum UserMemoryOrigin {
        @SerializedName("explicit")
        EXPLICIT,
        @SerializedName("inferred")
        INFERRED
    }

    /**
     * Returns this opinion with the identifier of the newer opinion that replaced it.
     *
     * @param newerOpinionId identifier of the opinion that supersedes this one
     * @return a copy marked as superseded
     */
    public MemoryRecord supersededBy(String newerOpinionId) {
        return new MemoryRecord(id, subject, claim, kind, attribution, recordedAt, sourceUri, sourceTitle,
                retrievedAt, confidence, uncertainty, userMemoryOrigin, eventAt, evidenceRecordIds,
                supersedesOpinionId, newerOpinionId);
    }
}
