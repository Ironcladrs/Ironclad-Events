package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.activity.ActivityCollector;
import com.ironcladrs.events.queue.*;
import java.time.Instant;
import net.runelite.api.*;
import net.runelite.api.events.*;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ActivityCollectorTest
{
    @Test public void ownMessagesBatchOnceAndClanMessagesAreIgnored() throws Exception
    {
        ActivityCollector collector=new ActivityCollector(); Consent consent=mock(Consent.class); Outbox outbox=mock(Outbox.class); Client client=mock(Client.class);
        TestSupport.inject(collector,"client",client); TestSupport.inject(collector,"consent",consent); TestSupport.inject(collector,"outbox",outbox); TestSupport.inject(collector, "guard", mock(PlayerGuard.class)); TestSupport.inject(collector,"config",new IroncladEventsConfig(){}); com.ironcladrs.events.sync.SyncService syncState=org.mockito.Mockito.mock(com.ironcladrs.events.sync.SyncService.class); org.mockito.Mockito.when(syncState.state()).thenReturn(com.ironcladrs.events.sync.SessionState.empty("")); TestSupport.inject(collector,"sync",syncState);
        when(consent.allows("clues")).thenReturn(true); when(outbox.submit(any(),any(),any(),isNull(),any())).thenReturn(true);
        ChatMessage event=mock(ChatMessage.class); when(event.getMessage()).thenReturn("You have completed 1,234 hard Treasure Trails.");
        when(event.getType()).thenReturn(ChatMessageType.CLAN_CHAT); collector.onChatMessage(event);collector.tick(Instant.now());verifyNoInteractions(outbox);
        when(event.getType()).thenReturn(ChatMessageType.GAMEMESSAGE);collector.onChatMessage(event);collector.onChatMessage(event);collector.tick(Instant.now().plusSeconds(4));
        ArgumentCaptor<JsonObject> payload=ArgumentCaptor.forClass(JsonObject.class);verify(outbox).submit(eq("clues"),eq("/activity"),payload.capture(),isNull(),any());
        JsonArray rows=payload.getValue().getAsJsonArray("events");assertEquals(1,rows.size());assertEquals(1234,rows.get(0).getAsJsonObject().get("count").getAsInt());
    }
    @Test public void loginLevelsDoNotAnnounceButAReal99Does() throws Exception
    {
        ActivityCollector collector=new ActivityCollector(); Consent consent=mock(Consent.class); Outbox outbox=mock(Outbox.class); Client client=mock(Client.class);
        TestSupport.inject(collector,"client",client); TestSupport.inject(collector,"consent",consent); TestSupport.inject(collector,"outbox",outbox); TestSupport.inject(collector, "guard", mock(PlayerGuard.class)); TestSupport.inject(collector,"config",new IroncladEventsConfig(){}); com.ironcladrs.events.sync.SyncService syncState=org.mockito.Mockito.mock(com.ironcladrs.events.sync.SyncService.class); org.mockito.Mockito.when(syncState.state()).thenReturn(com.ironcladrs.events.sync.SessionState.empty("")); TestSupport.inject(collector,"sync",syncState);
        when(consent.allows("milestones")).thenReturn(true);when(client.getRealSkillLevel(any())).thenReturn(1);when(client.getRealSkillLevel(Skill.ATTACK)).thenReturn(98);
        Instant now=Instant.now();collector.tick(now);verifyNoInteractions(outbox);
        when(client.getRealSkillLevel(Skill.ATTACK)).thenReturn(99);collector.onStatChanged(new StatChanged(Skill.ATTACK,13034431,99,99));collector.tick(now.plusSeconds(4));
        verify(outbox).submit(eq("milestones"),eq("/activity"),any(),isNull(),any());
    }
    private static ChatMessage message(ChatMessageType type, String text)
    { ChatMessage event = mock(ChatMessage.class); when(event.getType()).thenReturn(type); when(event.getMessage()).thenReturn(text); return event; }
    private static ActivityCollector collector(Client client, Consent consent, Outbox outbox) throws Exception
    {
        ActivityCollector collector = new ActivityCollector();
        TestSupport.inject(collector, "client", client); TestSupport.inject(collector, "consent", consent); TestSupport.inject(collector, "outbox", outbox); TestSupport.inject(collector, "guard", mock(PlayerGuard.class));
        TestSupport.inject(collector, "config", new IroncladEventsConfig() {});
        com.ironcladrs.events.sync.SyncService sync = mock(com.ironcladrs.events.sync.SyncService.class);
        when(sync.state()).thenReturn(com.ironcladrs.events.sync.SessionState.empty("")); TestSupport.inject(collector, "sync", sync);
        when(consent.allows(anyString())).thenReturn(true); when(outbox.submit(any(), any(), any(), isNull(), any())).thenReturn(true);
        return collector;
    }
    private static JsonObject sent(Outbox outbox, String feature)
    {
        ArgumentCaptor<JsonObject> payload = ArgumentCaptor.forClass(JsonObject.class);
        verify(outbox).submit(eq(feature), eq("/activity"), payload.capture(), isNull(), any());
        return payload.getValue().getAsJsonArray("events").get(0).getAsJsonObject();
    }
    // Dink's pet card names the pet (user, 2026-11-30: "fix the gaps").
    @Test public void aPetWaitsForTheMessageThatNamesIt() throws Exception
    {
        Client client = mock(Client.class); Consent consent = mock(Consent.class); Outbox outbox = mock(Outbox.class);
        ActivityCollector collector = collector(client, consent, outbox); Instant now = Instant.now();
        when(client.getTickCount()).thenReturn(100);
        collector.onChatMessage(message(ChatMessageType.GAMEMESSAGE, "You have a funny feeling like you're being followed."));
        collector.tick(now); verifyNoInteractions(outbox);
        when(client.getTickCount()).thenReturn(101);
        collector.onChatMessage(message(ChatMessageType.GAMEMESSAGE, "Untradeable drop: Baby mole"));
        when(client.getTickCount()).thenReturn(102); collector.tick(now.plusSeconds(4));
        JsonObject pet = sent(outbox, "pets");
        assertEquals("followed", pet.get("message").getAsString()); assertEquals("Baby mole", pet.getAsJsonArray("names").get(0).getAsString());
    }
    @Test public void aPetWithNoNameStillGoesAfterFiveTicks() throws Exception
    {
        Client client = mock(Client.class); Consent consent = mock(Consent.class); Outbox outbox = mock(Outbox.class);
        ActivityCollector collector = collector(client, consent, outbox); Instant now = Instant.now();
        when(client.getTickCount()).thenReturn(100);
        collector.onChatMessage(message(ChatMessageType.GAMEMESSAGE, "You feel something weird sneaking into your backpack."));
        when(client.getTickCount()).thenReturn(104); collector.tick(now); verifyNoInteractions(outbox);
        when(client.getTickCount()).thenReturn(105); collector.tick(now.plusSeconds(4));
        JsonObject pet = sent(outbox, "pets");
        assertEquals("backpack", pet.get("message").getAsString()); assertEquals(0, pet.getAsJsonArray("names").size());
    }
    @Test public void aCombatTaskCarriesDinksPointsOnceTheGameHasCountedThem() throws Exception
    {
        Client client = mock(Client.class); Consent consent = mock(Consent.class); Outbox outbox = mock(Outbox.class);
        ActivityCollector collector = collector(client, consent, outbox); Instant now = Instant.now();
        when(client.getTickCount()).thenReturn(100);
        collector.onChatMessage(message(ChatMessageType.GAMEMESSAGE, "Congratulations, you've completed an elite combat task: Perfect Zulrah (4 points)."));
        when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.CA_POINTS)).thenReturn(1234);
        when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.CA_THRESHOLD_ELITE)).thenReturn(1100);
        when(client.getVarbitValue(net.runelite.api.gameval.VarbitID.CA_THRESHOLD_MASTER)).thenReturn(1600);
        when(client.getTickCount()).thenReturn(102); collector.tick(now); collector.tick(now.plusSeconds(4));
        JsonObject task = sent(outbox, "combatTasks");
        assertEquals("Perfect Zulrah", task.get("name").getAsString()); assertEquals(4, task.get("points").getAsInt());
        assertEquals(1234, task.get("totalPoints").getAsInt()); assertEquals(134, task.get("tierProgress").getAsInt()); assertEquals(500, task.get("tierTotal").getAsInt());
    }
}
