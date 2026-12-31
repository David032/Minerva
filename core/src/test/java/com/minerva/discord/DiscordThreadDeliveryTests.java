package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import com.minerva.core.personality.CustomizationStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.unions.IThreadContainerUnion;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class DiscordThreadDeliveryTests {
    private static final String USER_ID = "12345678901234567";

    @TempDir
    Path temporaryDirectory;

    @Test
    void proactiveMessagesUseTheConfiguredUsersRecentActiveThread() throws Exception {
        var fixture = new Fixture(temporaryDirectory.resolve("customization.json"));
        fixture.rememberThread(false, true);

        fixture.service.postHeartbeatActivity("A proactive update.");

        verify(fixture.thread).sendMessage(argThat((MessageCreateData data) ->
                data.getContent().equals("<@" + USER_ID + ">\nA proactive update.")));
        verify(fixture.parent, org.mockito.Mockito.never()).sendMessage(any(MessageCreateData.class));
        fixture.service.stop();
    }

    @Test
    void archivedOrUnavailableThreadsFallBackOnlyToTheConversationParent() throws Exception {
        var archivedFixture = new Fixture(temporaryDirectory.resolve("archived.json"));
        archivedFixture.rememberThread(true, true);
        archivedFixture.service.postHeartbeatActivity("Archived-thread update.");
        verify(archivedFixture.parent).sendMessage(argThat((MessageCreateData data) ->
                data.getContent().equals("<@" + USER_ID + ">\nArchived-thread update.")));
        verify(archivedFixture.thread, org.mockito.Mockito.never()).sendMessage(any(MessageCreateData.class));
        archivedFixture.service.stop();

        var unavailableFixture = new Fixture(temporaryDirectory.resolve("unavailable.json"));
        unavailableFixture.rememberThread(false, false);
        unavailableFixture.service.postHeartbeatActivity("Unavailable-thread update.");
        verify(unavailableFixture.parent).sendMessage(argThat((MessageCreateData data) ->
                data.getContent().equals("<@" + USER_ID + ">\nUnavailable-thread update.")));
        verify(unavailableFixture.thread, org.mockito.Mockito.never()).sendMessage(any(MessageCreateData.class));
        unavailableFixture.service.stop();
    }

    private final class Fixture {
        private final DiscordService service;
        private final JDA api = mock(JDA.class);
        private final TextChannel activity = mock(TextChannel.class);
        private final TextChannel parent = mock(TextChannel.class);
        private final ThreadChannel thread = mock(ThreadChannel.class);
        private final ConversationContentWorkflow workflow = mock(ConversationContentWorkflow.class);
        private final JDABuilder builder = mock(JDABuilder.class);

        private Fixture(Path preferencesPath) throws Exception {
            var store = new CustomizationStore(preferencesPath);
            store.saveProactiveMessagingEnabled(true);
            service = new DiscordService("test-token", "conversation-channel", "activity-channel", USER_ID,
                    Duration.ofNanos(1), new AiActivityGate(), workflow, null, store, null);
            when(builder.enableIntents(GatewayIntent.MESSAGE_CONTENT)).thenReturn(builder);
            when(builder.addEventListeners(any(DiscordListener.class))).thenReturn(builder);
            when(builder.build()).thenReturn(api);
            when(api.getTextChannelById("activity-channel")).thenReturn(activity);
            when(api.getTextChannelById("conversation-channel")).thenReturn(parent);
            when(api.getThreadChannelById("thread-1")).thenReturn(thread);
            when(activity.sendMessage(any(MessageCreateData.class))).thenReturn(mock(MessageCreateAction.class));
            when(parent.sendMessage(any(MessageCreateData.class))).thenReturn(mock(MessageCreateAction.class));
            when(thread.sendMessage(any(MessageCreateData.class))).thenReturn(mock(MessageCreateAction.class));
            when(workflow.respond(anyString(), anyList(), anyList()))
                    .thenReturn(new ConversationContentWorkflow.Result("Thread reply", List.of()));
        }

        private void rememberThread(boolean archived, boolean available) {
            var parentUnion = mock(IThreadContainerUnion.class);
            var eventChannel = mock(MessageChannelUnion.class);
            var event = mock(MessageReceivedEvent.class);
            var author = mock(User.class);
            var message = mock(Message.class);
            when(event.getAuthor()).thenReturn(author);
            when(author.isBot()).thenReturn(false);
            when(author.getId()).thenReturn(USER_ID);
            when(event.getChannel()).thenReturn(eventChannel);
            when(eventChannel.getId()).thenReturn("thread-1");
            when(eventChannel.getType()).thenReturn(ChannelType.GUILD_PUBLIC_THREAD);
            when(eventChannel.asThreadChannel()).thenReturn(thread);
            when(event.getMessage()).thenReturn(message);
            when(message.getContentRaw()).thenReturn("Recent thread activity");
            when(message.getAttachments()).thenReturn(List.of());
            when(eventChannel.sendMessage(any(MessageCreateData.class))).thenReturn(mock(MessageCreateAction.class));
            when(thread.getParentChannel()).thenReturn(parentUnion);
            when(parentUnion.getId()).thenReturn("conversation-channel");
            when(thread.isArchived()).thenReturn(archived);
            when(api.getThreadChannelById("thread-1")).thenReturn(available ? thread : null);

            try (var builders = mockStatic(JDABuilder.class)) {
                builders.when(() -> JDABuilder.createDefault("test-token")).thenReturn(builder);
                service.start();
                var listener = org.mockito.ArgumentCaptor.forClass(DiscordListener.class);
                verify(builder).addEventListeners(listener.capture());
                listener.getValue().onMessageReceived(event);
            }
        }
    }
}
