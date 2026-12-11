package com.minerva.discord;

import com.minerva.core.AiActivityGate;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class DiscordListenerTests {
    @Test
    void ignoresMessagesOutsideTheConfiguredConversationChannel() {
        var event = mock(MessageReceivedEvent.class);
        var author = mock(User.class);
        var channel = mock(MessageChannelUnion.class);
        when(event.getAuthor()).thenReturn(author);
        when(author.isBot()).thenReturn(false);
        when(event.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("other-channel");

        new DiscordListener("conversation-channel", new AiActivityGate()).onMessageReceived(event);

        verify(event, never()).getMessage();
        verify(channel, never()).sendMessage(org.mockito.ArgumentMatchers.any(MessageCreateData.class));
    }

    @Test
    void splitsLongMessagesWithoutExceedingDiscordLimit() {
        String message = "Minerva status update 🙂\n".repeat(200);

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
}
