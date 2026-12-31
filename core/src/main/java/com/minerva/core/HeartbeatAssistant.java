package com.minerva.core;

/**
 * Executes the instructions in the configured heartbeat file using Minerva's assistant.
 */
@FunctionalInterface
public interface HeartbeatAssistant {
    /**
     * Sends heartbeat instructions to the assistant.
     *
     * @param instructions contents of {@code heartbeat.md}
     * @param run identifies and tracks this heartbeat's tool invocations
     * @return assistant response; heartbeat responses may begin with {@code PERSONAL:} or
     *         {@code INFORMATIONAL:} to identify the activity context, while routine responses may be unclassified
     */
    String run(String instructions, HeartbeatRun run);
}
