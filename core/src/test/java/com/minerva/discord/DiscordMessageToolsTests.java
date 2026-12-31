package com.minerva.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("Unit")
class DiscordMessageToolsTests {
    @Test
    void sendsUserRequestedMessageToTheConfiguredActivityChannel() {
        var discordService = mock(DiscordService.class);
        when(discordService.isActivityMessagingEnabled()).thenReturn(true);
        when(discordService.sendMessageToActivityChannel("I will be offline for a while."))
                .thenReturn("Message sent to Resonant's configured Discord activity channel.");
        var tools = new DiscordMessageTools(discordService);

        assertTrue(tools.isEnabled());
        assertEquals("Message sent to Resonant's configured Discord activity channel.",
                tools.sendDiscordMessage("I will be offline for a while."));
        verify(discordService).sendMessageToActivityChannel("I will be offline for a while.");
    }
}
