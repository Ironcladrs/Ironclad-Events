package com.ironcladrs.events.notice;

import com.ironcladrs.events.IroncladEventsConfig;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.*;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import org.junit.*;
import org.mockito.ArgumentCaptor;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** A busy event must not flood the chat: one Ironclad line a minute, the rest bundled (2026-11-30). */
public class ChatNoticesTest
{
    private ChatNotices notices;
    private Client client;
    private boolean enabled = true;

    @Before public void setup() throws Exception
    {
        notices = new ChatNotices(); client = mock(Client.class);
        inject("client", client); inject("config", new IroncladEventsConfig() { @Override public boolean chatNotices() { return enabled; } });
    }
    private void inject(String name, Object value) throws Exception
    { Field field = ChatNotices.class.getDeclaredField(name); field.setAccessible(true); field.set(notices, value); }
    private List<String> posted()
    {
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(client, atLeast(0)).addChatMessage(eq(ChatMessageType.CONSOLE), eq(""), text.capture(), isNull());
        return text.getAllValues();
    }

    @Test public void oneLineAMinuteWithTheRestBundled()
    {
        Instant start = Instant.parse("2026-11-30T21:00:00Z");
        notices.line("filed Bandos chestplate for Team Red. Waiting for staff.", start);
        notices.line("filed Bandos tassets for Team Red. Waiting for staff.", start.plusSeconds(10));
        notices.line("Bandos chestplate approved for Team Red. ", start.plusSeconds(20));
        notices.line("precheck \"Bank Tag\" passed.", start.plusSeconds(30));
        notices.tick(start.plusSeconds(59));
        assertEquals(1, posted().size());
        notices.tick(start.plusSeconds(60));
        assertEquals(Arrays.asList("<col=3dffbb>Ironclad: filed Bandos chestplate for Team Red. Waiting for staff.</col>",
            "<col=3dffbb>Ironclad: 3 updates: filed Bandos tassets for Team Red. Waiting for staff; Bandos chestplate approved for Team Red; and 1 more in the side panel.</col>"), posted());
        // The summary starts a new quiet minute.
        notices.line("filed Dragon pickaxe for Team Red. Waiting for staff.", start.plusSeconds(90));
        assertEquals(2, posted().size());
        notices.tick(start.plusSeconds(120));
        assertEquals("<col=3dffbb>Ironclad: filed Dragon pickaxe for Team Red. Waiting for staff.</col>", posted().get(2));
    }
    @Test public void aQuietChatPostsAtOnce()
    {
        Instant start = Instant.parse("2026-11-30T21:00:00Z");
        notices.line("one.", start); notices.line("two.", start.plusSeconds(61));
        assertEquals(Arrays.asList("<col=3dffbb>Ironclad: one.</col>", "<col=3dffbb>Ironclad: two.</col>"), posted());
    }
    @Test public void heldLinesAreDroppedWhenChatMessagesAreTurnedOff()
    {
        Instant start = Instant.parse("2026-11-30T21:00:00Z");
        notices.line("one.", start); notices.line("two.", start.plusSeconds(5));
        enabled = false; notices.tick(start.plusSeconds(60)); enabled = true; notices.tick(start.plusSeconds(120));
        assertEquals(Collections.singletonList("<col=3dffbb>Ironclad: one.</col>"), posted());
    }
    /** The site tells a member once when they look ready for a PvM rank (2026-12-26) */
    @Test public void aRankAlertIsOneFixedLine() throws Exception
    {
        inject("notifier", mock(net.runelite.client.Notifier.class));
        notices.accept(new com.google.gson.JsonArray());
        com.google.gson.JsonArray list = new com.google.gson.JsonArray(); com.google.gson.JsonObject notice = new com.google.gson.JsonObject();
        notice.addProperty("id", "41"); notice.addProperty("kind", "rank_ready"); notice.addProperty("label", "PvM Elite");
        notice.addProperty("title", "You look ready for PvM Elite"); list.add(notice);
        notices.accept(list); notices.accept(list);
        assertEquals(Collections.singletonList("<col=3dffbb>Ironclad: you look ready for PvM Elite. Open a ticket in Discord to get the role.</col>"), posted());
    }
}
