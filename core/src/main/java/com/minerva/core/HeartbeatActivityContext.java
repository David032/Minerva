package com.minerva.core;

/**
 * Minimal context used to weight the modality of a proactive heartbeat message.
 */
public enum HeartbeatActivityContext {
    /** Activities centred on the companion's own reflection, preferences, personality, or introspection. */
    PERSONAL,
    /** Factual updates, external research, routine outcomes, and other informational activity. */
    INFORMATIONAL
}
