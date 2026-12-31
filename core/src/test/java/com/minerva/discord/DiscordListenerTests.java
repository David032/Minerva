package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import com.minerva.core.ConversationContentWorkflow;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.unions.IThreadContainerUnion;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.NamedAttachmentProxy;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("Unit")
class DiscordListenerTests {
    @Test
    void acceptsConversationThreadsAndRepliesInTheSameThread() {
        var workflow = mock(ConversationContentWorkflow.class);
        var event = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var author = mock(User.class);
        var channel = mock(MessageChannelUnion.class);
        var thread = mock(ThreadChannel.class);
        var parent = mock(IThreadContainerUnion.class);
        var action = mock(MessageCreateAction.class);
        var activeThreadId = new AtomicReference<String>();
        when(event.getAuthor()).thenReturn(author);
        when(author.isBot()).thenReturn(false);
        when(author.getId()).thenReturn("configured-user");
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("thread-1");
        when(channel.getType()).thenReturn(ChannelType.GUILD_PUBLIC_THREAD);
        when(channel.asThreadChannel()).thenReturn(thread);
        when(thread.getParentChannel()).thenReturn(parent);
        when(parent.getId()).thenReturn("conversation-channel");
        when(event.getMessage()).thenReturn(message);
        when(message.getContentRaw()).thenReturn("hello in thread");
        when(message.getAttachments()).thenReturn(List.of());
        when(workflow.respond(anyString(), anyList(), anyList()))
                .thenReturn(new ConversationContentWorkflow.Result("thread answer", List.of()));
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);

        new DiscordListener("conversation-channel", "configured-user", new AiActivityGate(), workflow,
                Runnable::run, activeThreadId::set).onMessageReceived(event);

        assertEquals("thread-1", activeThreadId.get());
        verify(workflow).respond(eq("hello in thread"), anyList(), anyList());
        verify(channel).sendMessage(argThat((MessageCreateData data) ->
                data.getContent().equals("thread answer")));
        verify(action).queue();
    }

    @Test
    void ignoresThreadsOutsideTheConfiguredConversationParent() {
        var event = mock(MessageReceivedEvent.class);
        var author = mock(User.class);
        var channel = mock(MessageChannelUnion.class);
        var thread = mock(ThreadChannel.class);
        var parent = mock(IThreadContainerUnion.class);
        var workflow = mock(ConversationContentWorkflow.class);
        when(event.getAuthor()).thenReturn(author);
        when(author.isBot()).thenReturn(false);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("unrelated-thread");
        when(channel.getType()).thenReturn(ChannelType.GUILD_PUBLIC_THREAD);
        when(channel.asThreadChannel()).thenReturn(thread);
        when(thread.getParentChannel()).thenReturn(parent);
        when(parent.getId()).thenReturn("another-channel");

        new DiscordListener("conversation-channel", new AiActivityGate(), workflow, Runnable::run)
                .onMessageReceived(event);

        verifyNoInteractions(workflow);
        verify(event, never()).getMessage();
    }

    @Test
    void configuredUserActivityInTheParentUsesTheParentForFutureProactiveMessages() {
        var event = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var author = mock(User.class);
        var channel = mock(MessageChannelUnion.class);
        var action = mock(MessageCreateAction.class);
        var workflow = mock(ConversationContentWorkflow.class);
        var activeThreadId = new AtomicReference<>("previous-thread");
        when(event.getAuthor()).thenReturn(author);
        when(author.isBot()).thenReturn(false);
        when(author.getId()).thenReturn("configured-user");
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("conversation-channel");
        when(event.getMessage()).thenReturn(message);
        when(message.getContentRaw()).thenReturn("back in the parent");
        when(message.getAttachments()).thenReturn(List.of());
        when(workflow.respond(anyString(), anyList(), anyList()))
                .thenReturn(new ConversationContentWorkflow.Result("parent reply", List.of()));
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);

        new DiscordListener("conversation-channel", "configured-user", new AiActivityGate(), workflow,
                Runnable::run, activeThreadId::set).onMessageReceived(event);

        assertNull(activeThreadId.get());
        verify(channel).sendMessage(argThat((MessageCreateData data) -> data.getContent().equals("parent reply")));
    }

    @Test
    void ignoresMessagesOutsideTheConfiguredConversationChannel() {
        var event = mock(MessageReceivedEvent.class);
        var author = mock(User.class);
        var channel = mock(MessageChannelUnion.class);
        when(event.getAuthor()).thenReturn(author);
        when(author.isBot()).thenReturn(false);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("other-channel");

        new DiscordListener("conversation-channel", new AiActivityGate(), mock(ConversationContentWorkflow.class), Runnable::run).onMessageReceived(event);

        verify(event, never()).getMessage();
        verify(channel, never()).sendMessage(org.mockito.ArgumentMatchers.any(MessageCreateData.class));
    }

    @Test
    void splitsLongMessagesWithoutExceedingDiscordLimit() {
        String message = "Resonant status update 🙂\n".repeat(200);

        var parts = DiscordService.splitMessage(message);

        assertTrue(parts.size() > 1);
        assertTrue(parts.stream().allMatch(part -> part.length() <= 2_000));
        assertEquals(message, String.join("", parts));
        assertTrue(parts.stream().noneMatch(part -> !part.isEmpty()
                && Character.isHighSurrogate(part.charAt(part.length() - 1))));
    }

    @Test
    void doesNotAllowGeneratedMessagesToPingDiscordUsersOrRoles() {
        var payload = DiscordService.messagePayload("@everyone <@123456789>");

        assertTrue(payload.getAllowedMentions().isEmpty());
    }

    @Test
    void answersCommandsWhileAConversationIsStillRunning() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        var messageEvent = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var channel = mock(MessageChannelUnion.class);
        var messageAction = mock(MessageCreateAction.class);
        var commandEvent = mock(SlashCommandInteractionEvent.class);
        var reply = mock(ReplyCallbackAction.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(messageEvent.getAuthor()).thenReturn(mock(User.class));
        when(messageEvent.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("conversation-channel");
        when(messageEvent.getMessage()).thenReturn(message);
        when(message.getContentRaw()).thenReturn("hello");
        when(message.getAttachments()).thenReturn(List.of());
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(messageAction);
        when(workflow.respond(anyString(), anyList(), anyList())).thenAnswer(invocation -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for release");
            return new ConversationContentWorkflow.Result("hello", List.of());
        });
        when(commandEvent.getChannel()).thenReturn(channel);
        when(commandEvent.getName()).thenReturn("doing");
        when(commandEvent.reply(anyString())).thenReturn(reply);
        when(reply.setEphemeral(true)).thenReturn(reply);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var listener = new DiscordListener("conversation-channel", new AiActivityGate(), workflow, executor);
            try {
                listener.onMessageReceived(messageEvent);
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                listener.onSlashCommandInteraction(commandEvent);
                verify(commandEvent).reply("The companion is idle.");
                verify(reply).setEphemeral(true);
                verify(reply).queue();
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void rejectsCommandsOutsideTheConversationChannel() {
        var event = mock(SlashCommandInteractionEvent.class);
        var channel = mock(MessageChannelUnion.class);
        var reply = mock(ReplyCallbackAction.class);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("other-channel");
        when(event.reply(anyString())).thenReturn(reply);
        when(reply.setEphemeral(true)).thenReturn(reply);

        new DiscordListener("conversation-channel", new AiActivityGate(), mock(ConversationContentWorkflow.class), Runnable::run)
                .onSlashCommandInteraction(event);

        verify(event).reply("Use Resonant's configured conversation channel for commands.");
        verify(reply).queue();
    }

    @Test
    void waitsForDownloadAndKeepsTemporaryFileUntilWorkflowCompletes() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        var event = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var attachment = mock(Message.Attachment.class);
        var proxy = mock(NamedAttachmentProxy.class);
        var channel = mock(MessageChannelUnion.class);
        var action = mock(MessageCreateAction.class);
        var started = new CountDownLatch(1);
        var file = new AtomicReference<Path>();
        var download = new CompletableFuture<InputStream>();
        var initial = temporaryFiles();
        when(event.getAuthor()).thenReturn(mock(User.class));
        when(event.getMessage()).thenReturn(message);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("conversation-channel");
        when(message.getContentRaw()).thenReturn("question https://example.com");
        when(message.getAttachments()).thenReturn(List.of(attachment));
        when(attachment.isImage()).thenReturn(true);
        when(attachment.getFileName()).thenReturn("photo.png");
        when(attachment.getProxy()).thenReturn(proxy);
        when(proxy.download()).thenAnswer(invocation -> {
            started.countDown();
            return download;
        });
        when(workflow.respond(anyString(), anyList(), anyList())).thenAnswer(invocation -> {
            file.set(temporaryFiles().stream().filter(path -> !initial.contains(path)).findFirst().orElseThrow());
            assertTrue(Files.exists(file.get()));
            List<ConversationContentWorkflow.Image> images = invocation.getArgument(1);
            assertEquals("image/png", ConversationContentWorkflow.detectImage(images.getFirst().bytes()).toString());
            return new ConversationContentWorkflow.Result("Saved photo.png to the media library.", List.of());
        });
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var task = executor.submit(() -> new DiscordListener("conversation-channel", new AiActivityGate(), workflow, Runnable::run).onMessageReceived(event));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            verifyNoInteractions(workflow);
            download.complete(new ByteArrayInputStream(
                    new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}));
            task.get(5, TimeUnit.SECONDS);
            assertFalse(Files.exists(file.get()));
        }
        verify(workflow).respond(eq("question https://example.com"), anyList(), eq(List.of()));
        verify(channel).sendMessage(argThat((MessageCreateData data) ->
                data.getContent().equals("Saved photo.png to the media library.") && data.getAllowedMentions().isEmpty()));
        verify(action).queue();
    }

    @Test
    void reportsDownloadAndUnsupportedAttachmentFailures() throws Exception {
        var workflow = mock(ConversationContentWorkflow.class);
        var event = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var image = mock(Message.Attachment.class);
        var other = mock(Message.Attachment.class);
        var proxy = mock(NamedAttachmentProxy.class);
        var channel = mock(MessageChannelUnion.class);
        var action = mock(MessageCreateAction.class);
        when(event.getAuthor()).thenReturn(mock(User.class));
        when(event.getMessage()).thenReturn(message);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("conversation-channel");
        when(message.getContentRaw()).thenReturn("");
        when(message.getAttachments()).thenReturn(List.of(image, other));
        when(image.isImage()).thenReturn(true);
        when(image.getProxy()).thenReturn(proxy);
        var initial = temporaryFiles();
        when(proxy.download()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("download failed")));
        when(workflow.respond(anyString(), anyList(), anyList()))
                .thenReturn(new ConversationContentWorkflow.Result("partial", List.of()));
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(action);
        new DiscordListener("conversation-channel", new AiActivityGate(), workflow, Runnable::run).onMessageReceived(event);
        verify(workflow).respond(eq(""), eq(List.of()), argThat(failures -> failures.size() == 2));
        assertEquals(initial, temporaryFiles());
        verify(action).queue();
    }

    private static List<Path> temporaryFiles() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(path -> path.getFileName().toString().startsWith("minerva-discord-"))
                    .sorted().toList();
        }
    }
}
