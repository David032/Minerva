package com.minerva.core;

import com.minerva.discord.DiscordListener;
import com.minerva.discord.DiscordService;
import com.minerva.discord.VoiceMessageConverter;
import com.minerva.core.HeartbeatActivityContext;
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
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        private MutableClock(Instant instant) {
            this.instant = new AtomicReference<>(instant);
        }

        private void setInstant(Instant instant) {
            this.instant.set(instant);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant(), zone);
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }

    @TempDir
    Path temporaryDirectory;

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
    void requiresAValidRecipientAndSavedOptInForProactiveMessages() throws IOException {
        assertFalse(proactiveService("").isProactiveMessagingEnabled());
        assertFalse(proactiveService("user-name").isProactiveMessagingEnabled());
        assertTrue(proactiveService("12345678901234567").isProactiveMessagingEnabled());
        var noActivityChannel = new DiscordService("token", "conversation", "", "12345678901234567",
                Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                null, customizationStore(true), null);
        assertTrue(noActivityChannel.isProactiveMessagingEnabled());
    }

    @Test
    void keepsActivityReportsSeparateAndSendsTextToTheConversationChannel() throws IOException {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var conversationAction = mock(MessageCreateAction.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenReturn(conversationAction);
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = proactiveService("12345678901234567");
            service.start();

            service.postHeartbeatActivity("Checked the status");
            service.postHeartbeatActivity("Checked the status");

            verify(activityChannel, org.mockito.Mockito.times(2)).sendMessage(argThat((MessageCreateData data) ->
                    data.getContent().equals("Heartbeat activity: Checked the status")
                            && data.getAllowedMentions().isEmpty()));
            verify(conversationChannel).sendMessage(argThat((MessageCreateData data) ->
                    data.getContent().equals("<@12345678901234567>\nChecked the status")
                            && data.getAllowedMentions().contains(net.dv8tion.jda.api.entities.Message.MentionType.USER)));
            verify(conversationAction).queue(any(), any());
        }
    }

    @Test
    void disabledOptInKeepsActivityReportingButSendsNoUserFacingMessage() throws IOException {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var store = customizationStore(false);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    null, store, null, () -> 0.0);
            service.start();

            service.postHeartbeatActivity("A useful update.", HeartbeatActivityContext.PERSONAL);

            verify(activityChannel).sendMessage(argThat((MessageCreateData data) ->
                    data.getContent().equals("Heartbeat activity: A useful update.")));
            verify(api, org.mockito.Mockito.never()).getTextChannelById("456");
            verify(store).load();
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
    void fallsBackToTextWhenVoiceSynthesisIsUnavailable() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var conversationAction = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var customizationStore = mock(CustomizationStore.class);
        var converter = mock(VoiceMessageConverter.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenReturn(conversationAction);
        when(customizationStore.load()).thenReturn(enabledPreferences());
        when(voiceService.synthesize("A garden update.", CustomizationStore.DEFAULT_VOICE))
                .thenThrow(new IllegalStateException("SimpleVoice is unavailable."));

        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore, converter, () -> 0.0);
            service.start();

            service.postHeartbeatActivity("A garden update.", HeartbeatActivityContext.PERSONAL);

            verify(conversationChannel).sendMessage(argThat((MessageCreateData data) ->
                    !data.isVoiceMessage()
                            && data.getContent().equals("<@12345678901234567>\nA garden update.")));
            verify(conversationAction).queue(any(), any());
            org.mockito.Mockito.verifyNoInteractions(converter);
        }
    }

    @Test
    void voiceIsNotTheDefaultEvenWhenVoiceDependenciesAreAvailable() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var conversationAction = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var converter = mock(VoiceMessageConverter.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenReturn(conversationAction);
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore(true), converter, () -> 0.5);
            service.start();

            service.postHeartbeatActivity("A normal update.", HeartbeatActivityContext.INFORMATIONAL);

            verify(conversationChannel).sendMessage(argThat((MessageCreateData data) ->
                    !data.isVoiceMessage() && data.getContent().endsWith("A normal update.")));
            verifyNoInteractions(voiceService, converter);
        }
    }

    @Test
    void personalActivityCanStillRandomlyChooseText() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var conversationAction = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var converter = mock(VoiceMessageConverter.class);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenReturn(conversationAction);
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore(true), converter, () -> 0.99);
            service.start();

            service.postHeartbeatActivity("A personal update.", HeartbeatActivityContext.PERSONAL);

            verify(conversationChannel).sendMessage(argThat((MessageCreateData data) ->
                    !data.isVoiceMessage() && data.getContent().endsWith("A personal update.")));
            verify(conversationAction).queue(any(), any());
            verifyNoInteractions(voiceService, converter);
        }
    }

    @Test
    void voiceHasNoSeparateCapOnceDailyCooldownExpires() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var voiceAction = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var converter = mock(VoiceMessageConverter.class);
        var clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        var voiceAudio = new VoiceMessageConverter.VoiceMessageAudio(
                new byte[] {'O', 'g', 'g', 'S', 0, 0, 0, 0, 'O', 'p', 'u', 's', 'H', 'e', 'a', 'd',
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                new byte[] {1, 2}, 1.0);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenReturn(voiceAction);
        when(voiceService.synthesize(anyString(), anyString()))
                .thenReturn(new VoiceService.AudioPayload(new byte[] {1}, MediaType.parseMediaType("audio/wav")));
        when(converter.convert(any())).thenReturn(voiceAudio);
        org.mockito.Mockito.doAnswer(invocation -> {
            Consumer<net.dv8tion.jda.api.entities.Message> success = invocation.getArgument(0);
            success.accept(mock(net.dv8tion.jda.api.entities.Message.class));
            return null;
        }).when(voiceAction).queue(any(), any());
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofNanos(1), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore(true), converter, () -> 0.5, clock);
            service.start();

            service.postHeartbeatActivity("First eligible update.", HeartbeatActivityContext.PERSONAL);
            clock.setInstant(Instant.parse("2026-01-08T00:00:00Z"));
            service.postHeartbeatActivity("Second eligible update.", HeartbeatActivityContext.PERSONAL);

            verify(voiceAction, org.mockito.Mockito.times(2)).queue(any(), any());
            var payloads = org.mockito.ArgumentCaptor.forClass(MessageCreateData.class);
            verify(conversationChannel, org.mockito.Mockito.times(2)).sendMessage(payloads.capture());
            assertTrue(payloads.getAllValues().getFirst().isVoiceMessage());
            assertTrue(payloads.getAllValues().get(1).isVoiceMessage());
        }
    }

    @Test
    void minimumWeeklyCooldownBlocksTextAndAllowsItAfterSevenDays() throws Exception {
        var builder = mock(JDABuilder.class);
        var api = mock(JDA.class);
        var activityChannel = mock(TextChannel.class);
        var conversationChannel = mock(TextChannel.class);
        var activityAction = mock(MessageCreateAction.class);
        var voiceAction = mock(MessageCreateAction.class);
        var textAction = mock(MessageCreateAction.class);
        var voiceService = mock(VoiceService.class);
        var converter = mock(VoiceMessageConverter.class);
        var clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        var modalitySamples = new AtomicInteger();
        var voiceAudio = new VoiceMessageConverter.VoiceMessageAudio(
                new byte[] {'O', 'g', 'g', 'S', 0, 0, 0, 0, 'O', 'p', 'u', 's', 'H', 'e', 'a', 'd',
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
                new byte[] {1, 2}, 1.0);
        when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
        when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
        when(builder.build()).thenReturn(api);
        when(api.getTextChannelById("123")).thenReturn(activityChannel);
        when(api.getTextChannelById("456")).thenReturn(conversationChannel);
        when(activityChannel.sendMessage(any(MessageCreateData.class))).thenReturn(activityAction);
        when(conversationChannel.sendMessage(any(MessageCreateData.class))).thenAnswer(invocation -> {
            MessageCreateData payload = invocation.getArgument(0);
            return payload.isVoiceMessage() ? voiceAction : textAction;
        });
        when(voiceService.synthesize(anyString(), anyString()))
                .thenReturn(new VoiceService.AudioPayload(new byte[] {1}, MediaType.parseMediaType("audio/wav")));
        when(converter.convert(any())).thenReturn(voiceAudio);
        org.mockito.Mockito.doAnswer(invocation -> {
            Consumer<net.dv8tion.jda.api.entities.Message> success = invocation.getArgument(0);
            success.accept(mock(net.dv8tion.jda.api.entities.Message.class));
            return null;
        }).when(voiceAction).queue(any(), any());
        org.mockito.Mockito.doAnswer(invocation -> {
            Consumer<net.dv8tion.jda.api.entities.Message> success = invocation.getArgument(0);
            success.accept(mock(net.dv8tion.jda.api.entities.Message.class));
            return null;
        }).when(textAction).queue(any(), any());
        try (var builders = mockStatic(JDABuilder.class)) {
            builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
            var service = new DiscordService("test-token", "456", "123", "12345678901234567",
                    Duration.ofHours(6), new AiActivityGate(), mock(ConversationContentWorkflow.class),
                    voiceService, customizationStore(true), converter,
                    () -> modalitySamples.getAndIncrement() == 0 ? 0.0 : 0.99, clock);
            service.start();

            service.postHeartbeatActivity("First personal update.", HeartbeatActivityContext.PERSONAL);
            clock.setInstant(Instant.parse("2026-01-07T23:00:00Z"));
            service.postHeartbeatActivity("Different informational update.", HeartbeatActivityContext.INFORMATIONAL);
            assertEquals(1, modalitySamples.get());
            clock.setInstant(Instant.parse("2026-01-08T00:00:00Z"));
            service.postHeartbeatActivity("Daily text update.", HeartbeatActivityContext.INFORMATIONAL);

            verify(voiceAction).queue(any(), any());
            verify(textAction).queue(any(), any());
            var payloads = org.mockito.ArgumentCaptor.forClass(MessageCreateData.class);
            verify(conversationChannel, org.mockito.Mockito.times(2)).sendMessage(payloads.capture());
            assertTrue(payloads.getAllValues().getFirst().isVoiceMessage());
            assertFalse(payloads.getAllValues().get(1).isVoiceMessage());
            assertEquals(2, modalitySamples.get());
            verify(voiceService).synthesize(anyString(), anyString());
        }
    }

    private DiscordService proactiveService(String userId) throws IOException {
        return new DiscordService("test-token", "456", "123", userId, Duration.ofHours(6),
                new AiActivityGate(), mock(ConversationContentWorkflow.class), null,
                customizationStore(true), null);
    }

    private com.minerva.core.personality.CustomizationStore customizationStore(boolean enabled) throws IOException {
        var store = mock(CustomizationStore.class);
        when(store.load()).thenReturn(enabled ? enabledPreferences() : CustomizationStore.Preferences.defaults());
        return store;
    }

    private static CustomizationStore.Preferences enabledPreferences() {
        return new CustomizationStore.Preferences(
                "forest", "comfortable", "system", "warm", CustomizationStore.DEFAULT_VOICE, "", "", true);
    }

    @Test
    void exposesStatusCommandResponses() {
        var listener = new DiscordListener("conversation", new AiActivityGate(), mock(ConversationContentWorkflow.class), Runnable::run);

        assertTrue(listener.commandResponse("status").contains("Resonant is online"));
        assertTrue(listener.commandResponse("resources").contains("JVM heap"));
        assertEquals("The companion is idle.", listener.commandResponse("doing"));
        assertNull(listener.commandResponse("unknown"));
    }

    @Test
    void reportsCurrentConversationActivity() {
        var gate = new AiActivityGate();
        var listener = new DiscordListener("conversation", gate, mock(ConversationContentWorkflow.class), Runnable::run);

        try (var ignored = gate.tryBeginConversation().orElseThrow()) {
            assertEquals("The companion is handling 1 active conversation.", listener.commandResponse("doing"));
        }
    }

    @Test
    void reportsBackgroundHeartbeatActivity() {
        var gate = new AiActivityGate();

        assertTrue(gate.tryRunHeartbeat(() ->
                assertEquals("running a background heartbeat", gate.currentActivity())));
    }
}
