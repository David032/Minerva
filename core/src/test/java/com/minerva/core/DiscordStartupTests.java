package com.minerva.core;

import com.minerva.discord.DiscordListener;
import com.minerva.discord.DiscordService;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.restaction.CommandListUpdateAction;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("Unit")
class DiscordStartupTests {
    @Test
    void doesNotConnectWithoutAToken() {
        try (var builders = mockStatic(JDABuilder.class)) {
            new DiscordService(null, "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class)).start();
            new DiscordService("", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class)).start();
            new DiscordService(" \t ", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class)).start();

            builders.verifyNoInteractions();
        }
    }

    @Test
    void connectsAndRegistersChannelScopedListenerAndCommands() {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var update = mock(CommandListUpdateAction.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.updateCommands()).thenReturn(update);
        when(update.addCommands(any(CommandData[].class))).thenReturn(update);

        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            new DiscordService("test-token", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class)).start();

            builders.verify(() -> JDABuilder.createDefault("test-token"));
            verify(builder).enableIntents(GatewayIntent.MESSAGE_CONTENT);
            verify(api).addEventListener(any(DiscordListener.class));
            verify(update).addCommands(any(CommandData[].class));
        }
    }

    @Test
    void onlyEnablesOutboundMessagingWithTokenAndDestination() {
        assertFalse(new DiscordService("", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class))
                .isActivityMessagingEnabled());
        assertFalse(new DiscordService("token", "conversation", "", new AiActivityGate(), mock(ConversationContentWorkflow.class))
                .isActivityMessagingEnabled());
        assertTrue(new DiscordService("token", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class))
                .isActivityMessagingEnabled());
    }

    @Test
    void exposesStatusCommandResponses() {
        var listener = new DiscordListener("conversation", new AiActivityGate(), mock(ConversationContentWorkflow.class));

        assertTrue(listener.commandResponse("status").contains("Minerva is online"));
        assertTrue(listener.commandResponse("resources").contains("JVM heap"));
        assertEquals("Minerva is idle.", listener.commandResponse("doing"));
        assertNull(listener.commandResponse("unknown"));
    }

    @Test
    void reportsCurrentConversationActivity() {
        var gate = new AiActivityGate();
        var listener = new DiscordListener("conversation", gate, mock(ConversationContentWorkflow.class));

        try (var ignored = gate.tryBeginConversation().orElseThrow()) {
            assertEquals("Minerva is handling 1 active conversation.", listener.commandResponse("doing"));
        }
    }

    @Test
    void reportsBackgroundHeartbeatActivity() {
        var gate = new AiActivityGate();

        assertTrue(gate.tryRunHeartbeat(() ->
                assertEquals("running a background heartbeat", gate.currentActivity())));
    }
}
