package com.minerva.core;

import com.minerva.discord.DiscordListener;
import com.minerva.discord.DiscordService;
import com.minerva.discord.VoiceMessageConverter;
import com.minerva.core.personality.CustomizationStore;
import com.minerva.voice.VoiceService;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.restaction.CommandListUpdateAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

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
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(update.addCommands(any(CommandData[].class))).thenReturn(update);

        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            new DiscordService("test-token", "conversation", "activity", new AiActivityGate(), mock(ConversationContentWorkflow.class)).start();

            builders.verify(() -> JDABuilder.createDefault("test-token"));
            verify(builder).enableIntents(GatewayIntent.MESSAGE_CONTENT);
            var listener = org.mockito.ArgumentCaptor.forClass(DiscordListener.class);
            verify(builder).addEventListeners(listener.capture());
            verify(api, org.mockito.Mockito.never()).updateCommands();
            when(api.updateCommands()).thenReturn(update);
            var event = mock(ReadyEvent.class);
            when(event.getJDA()).thenReturn(api);
            listener.getValue().onReady(event);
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
    void requiresAValidRecipientForProactiveMessages() {
        assertFalse(proactiveService("").isProactiveMessagingEnabled());
        assertFalse(proactiveService("user-name").isProactiveMessagingEnabled());
        assertTrue(proactiveService("12345678901234567").isProactiveMessagingEnabled());
    }

    @Test
    void postsHeartbeatToTheConfiguredActivityChannel() {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var channel = mock(TextChannel.class);
        var action = mock(MessageCreateAction.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(channel);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = proactiveService("12345678901234567");
            service.start();

            service.postHeartbeatActivity("Checked the status");

            verify(channel).sendMessage(argThat((MessageCreateData data) ->
                    data.getContent().equals("<@12345678901234567>\nChecked the status")
                            && data.getAllowedMentions().contains(net.dv8tion.jda.api.entities.Message.MentionType.USER)));
            verify(action).queue(any(), any());
            service.postHeartbeatActivity("Checked the status");
            org.mockito.Mockito.verify(channel, org.mockito.Mockito.times(1))
                    .sendMessage(any(MessageCreateData.class));
        }
    }

    @Test
    void heartbeatDeliveryFailureDoesNotEscape() {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("invalid")).thenThrow(new IllegalArgumentException("Invalid channel ID"));
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "invalid", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    null, null, null);
            service.start();

            assertDoesNotThrow(() -> service.postHeartbeatActivity("Checked the status"));
        }
    }

    @Test
    void fallsBackToMentionedTextWhenVoiceSynthesisIsUnavailable() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var channel = mock(TextChannel.class);
        var action = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var customizationStore = mock(CustomizationStore.class);
        var converter = mock(VoiceMessageConverter.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(channel);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);
        when(customizationStore.load()).thenReturn(CustomizationStore.Preferences.defaults());
        when(voiceService.synthesize("A garden update.", CustomizationStore.DEFAULT_VOICE))
                .thenThrow(new IllegalStateException("SimpleVoice is unavailable."));

        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore, converter);
            service.start();

            service.postHeartbeatActivity("A garden update.");

            verify(channel).sendMessage(argThat((MessageCreateData data) ->
                    !data.isVoiceMessage()
                            && data.getContent().equals("<@12345678901234567>\nA garden update.")));
            verify(action).queue(any(), any());
            org.mockito.Mockito.verifyNoInteractions(converter);
        }
    }

    private static DiscordService proactiveService(String userId) {
        return new DiscordService("test-token", "456", "123", userId, Duration.ofHours(6),
                new AiActivityGate(), mock(ConversationContentWorkflow.class), null, null, null);
    }

    @Test
    void exposesStatusCommandResponses() {
        var listener = new DiscordListener("conversation", new AiActivityGate(), mock(ConversationContentWorkflow.class), Runnable::run);

        assertTrue(listener.commandResponse("status").contains("Minerva is online"));
        assertTrue(listener.commandResponse("resources").contains("JVM heap"));
        assertEquals("Minerva is idle.", listener.commandResponse("doing"));
        assertNull(listener.commandResponse("unknown"));
    }

    @Test
    void reportsCurrentConversationActivity() {
        var gate = new AiActivityGate();
        var listener = new DiscordListener("conversation", gate, mock(ConversationContentWorkflow.class), Runnable::run);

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
