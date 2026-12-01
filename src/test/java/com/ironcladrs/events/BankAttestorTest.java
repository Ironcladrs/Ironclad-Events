package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.precheck.BankAttestor;
import java.util.*;
import net.runelite.api.Item;
import org.junit.Test;
import static org.junit.Assert.*;

public class BankAttestorTest
{
    @Test public void foldsNotedAndPlaceholderFormsButExportsOnlyAskedIds()
    {
        JsonArray asked = new JsonArray(); asked.add(4151); asked.add(6737);
        JsonObject result = BankAttestor.count(asked, Arrays.asList(
            new Item[]{new Item(4152, 3), new Item(9999, 0), new Item(995, 1000000)},
            new Item[]{new Item(4151, 2)}, new Item[]{new Item(6737, 1)}), id -> id == 4152 || id == 9999 ? 4151 : id);
        assertEquals(2, result.size()); assertEquals(5, result.get("4151").getAsInt()); assertEquals(1, result.get("6737").getAsInt()); assertFalse(result.has("995"));
    }
    @Test public void absentAskedItemIsExplicitZero()
    { JsonArray asked = new JsonArray(); asked.add(4151); assertEquals(0, BankAttestor.count(asked, Collections.singletonList(new Item[0]), id -> id).get("4151").getAsInt()); }
    // 2026-11-30: wearing nothing meant the equipment never loaded, and no card was ever shown.
    @Test public void aCardIsBuiltWithNothingWornOrCarried() throws Exception
    {
        BankAttestor attestor = new BankAttestor(); net.runelite.api.Client client = org.mockito.Mockito.mock(net.runelite.api.Client.class);
        com.ironcladrs.events.queue.Consent consent = org.mockito.Mockito.mock(com.ironcladrs.events.queue.Consent.class);
        com.ironcladrs.events.sync.SyncService sync = org.mockito.Mockito.mock(com.ironcladrs.events.sync.SyncService.class);
        net.runelite.client.game.ItemManager items = org.mockito.Mockito.mock(net.runelite.client.game.ItemManager.class);
        net.runelite.api.ItemComposition bones = org.mockito.Mockito.mock(net.runelite.api.ItemComposition.class);
        org.mockito.Mockito.when(bones.getMembersName()).thenReturn("Bones"); org.mockito.Mockito.when(items.getItemComposition(526)).thenReturn(bones);
        org.mockito.Mockito.when(items.canonicalize(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(a -> a.getArgument(0));
        org.mockito.Mockito.when(consent.allows("bankPrechecks")).thenReturn(true);
        net.runelite.api.ItemContainer bank = org.mockito.Mockito.mock(net.runelite.api.ItemContainer.class);
        org.mockito.Mockito.when(bank.getItems()).thenReturn(new Item[]{new Item(526, 10)});
        org.mockito.Mockito.when(client.getItemContainer(net.runelite.api.gameval.InventoryID.BANK)).thenReturn(bank); // inventory and equipment: never loaded
        JsonArray ids = new JsonArray(); ids.add(526); JsonObject precheck = new JsonObject();
        precheck.addProperty("id", 7); precheck.addProperty("kind", "bank"); precheck.addProperty("label", "Bank Tag"); JsonObject ask = new JsonObject(); ask.add("itemIds", ids); precheck.add("ask", ask);
        JsonArray owed = new JsonArray(); owed.add(precheck); JsonObject event = new JsonObject();
        event.addProperty("id", 1); event.addProperty("endsAt", java.time.Instant.now().plusSeconds(86400).toString()); event.add("prechecksOwed", owed);
        JsonArray events = new JsonArray(); events.add(event); JsonObject data = new JsonObject(); data.add("events", events);
        org.mockito.Mockito.when(sync.state()).thenReturn(new com.ironcladrs.events.sync.SessionState(true, "", java.time.Instant.now(), new JsonObject(), data));
        TestSupport.inject(attestor, "client", client); TestSupport.inject(attestor, "consent", consent); TestSupport.inject(attestor, "sync", sync); TestSupport.inject(attestor, "items", items);
        List<Map<String, JsonObject>> shown = new ArrayList<>(); attestor.listen(shown::add);
        attestor.onItemContainerChanged(new net.runelite.api.events.ItemContainerChanged(net.runelite.api.gameval.InventoryID.BANK, bank));
        attestor.onGameTick(new net.runelite.api.events.GameTick());
        assertEquals(1, shown.get(shown.size() - 1).size());
        assertEquals(10, shown.get(shown.size() - 1).values().iterator().next().getAsJsonObject("counts").get("526").getAsInt());
    }
}
