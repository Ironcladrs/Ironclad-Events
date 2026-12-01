package com.ironcladrs.events;

import java.util.EnumSet;
import net.runelite.api.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PlayerGuardTest
{
    @Test public void identityRequiresConsentLoginKeyAndStandardWorld() throws Exception
    {
        Client client = mock(Client.class); Player player = mock(Player.class); PlayerGuard guard = new PlayerGuard();
        guard.activate();
        TestSupport.inject(guard,"client",client);
        TestSupport.inject(guard,"config",new IroncladEventsConfig() {
            @Override public boolean connect() { return true; }
            @Override public String apiKey() { return TestSupport.identity().key(); }
        });
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN); when(client.getLocalPlayer()).thenReturn(player);
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS)); when(player.getName()).thenReturn("Test Player"); when(client.getAccountHash()).thenReturn(123L);
        assertTrue(guard.refresh()); assertNotNull(guard.identity()); long generation = guard.generation(); assertFalse(guard.refresh());
        guard.deactivate(); guard.refresh(); assertNull(guard.identity()); guard.activate(); guard.refresh();
        when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN); assertTrue(guard.refresh()); assertNull(guard.identity()); assertTrue(guard.generation()>generation);
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN); when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.DEADMAN)); guard.refresh(); assertNull(guard.identity());
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS)); TestSupport.inject(guard,"config",new IroncladEventsConfig() {}); guard.refresh(); assertNull(guard.identity());
    }
    // 2026-12-01: every teleport reset the session (uploads cancelled, queue emptied, codeword blank).
    @Test public void aTeleportHopOrShortDisconnectKeepsTheSession() throws Exception
    {
        Client client = mock(Client.class); Player player = mock(Player.class); PlayerGuard guard = new PlayerGuard();
        guard.activate(); TestSupport.inject(guard, "client", client);
        TestSupport.inject(guard, "config", new IroncladEventsConfig() { @Override public boolean connect() { return true; } @Override public String apiKey() { return TestSupport.identity().key(); } });
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN); when(client.getLocalPlayer()).thenReturn(player);
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS)); when(player.getName()).thenReturn("Test Player"); when(client.getAccountHash()).thenReturn(123L);
        guard.refresh(); long generation = guard.generation();
        for (GameState passing : new GameState[]{GameState.LOADING, GameState.HOPPING, GameState.CONNECTION_LOST})
        {
            when(client.getGameState()).thenReturn(passing); when(client.getLocalPlayer()).thenReturn(null);
            assertFalse(passing + " is not a logout", guard.refresh()); assertNotNull(guard.identity());
            when(client.getGameState()).thenReturn(GameState.LOGGED_IN); when(client.getLocalPlayer()).thenReturn(player);
            assertFalse(guard.refresh()); assertEquals(passing + ": same session", generation, guard.generation());
        }
        // A hop to another world type still resets (and a Deadman world isn't connected at all).
        when(client.getGameState()).thenReturn(GameState.HOPPING); guard.refresh();
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN); when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.DEADMAN));
        assertTrue(guard.refresh()); assertNull(guard.identity());
        // A real logout resets.
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS)); guard.refresh(); long again = guard.generation();
        when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN); assertTrue(guard.refresh()); assertNull(guard.identity()); assertTrue(guard.generation() > again);
    }
}
