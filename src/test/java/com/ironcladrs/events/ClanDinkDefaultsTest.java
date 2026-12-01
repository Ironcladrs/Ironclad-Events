package com.ironcladrs.events;

import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.Screenshots;
import com.ironcladrs.events.death.DeathListener;
import com.ironcladrs.events.filters.Filters;
import com.ironcladrs.events.queue.Consent;
import com.ironcladrs.events.queue.Outbox;
import com.ironcladrs.events.sync.SessionState;
import com.ironcladrs.events.sync.SyncService;
import java.time.Instant;
import java.util.Arrays;
import net.runelite.api.*;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.game.ItemManager;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/** The clan's Dink settings (user, 2026-11-29): levels from 80 every 5th then every level from 95, a 50k death minimum, and UIM death rules a member opts into. */
public class ClanDinkDefaultsTest
{
    private static final IroncladEventsConfig CLAN = new IroncladEventsConfig() { @Override public boolean useClanSettings() { return true; } };
    private static final IroncladEventsConfig CLAN_UIM = new IroncladEventsConfig()
    { @Override public boolean useClanSettings() { return true; } @Override public boolean uimClanSettings() { return true; } };

    private static SessionState preset(JsonObject filters, JsonObject uim)
    { return new SessionState(true, "", Instant.now(), new JsonObject(), Json.obj("clanPreset", Json.obj("version", 1, "filters", filters, "uim", uim))); }
    private static SessionState dink()
    {
        return preset(Json.obj("levelMinimum", 80, "levelInterval", 5, "levelEveryFrom", 95, "deathMinValue", 50000, "ignoredDeathRegions", "12342", "safeDeathExceptions", ""),
            Json.obj("ignoredDeathRegions", "12338,12342,12894", "safeDeathExceptions", "inferno,fight_cave"));
    }

    @Test public void levelsFollowDinksIntervalAndOverride()
    {
        Filters f = new Filters(CLAN, dink());
        for (int level : new int[]{80, 85, 90, 95, 96, 97, 98, 99}) { assertTrue(level + " announced", f.announcesLevel(level)); }
        for (int level : new int[]{79, 81, 84, 86, 94}) { assertFalse(level + " not announced", f.announcesLevel(level)); }
        Filters own = new Filters(new IroncladEventsConfig() {}, dink());
        assertTrue("own default is still 99s only", own.announcesLevel(99)); assertFalse(own.announcesLevel(98));
    }

    @Test public void uimDeathRulesApplyOnlyWithTheSwitch()
    {
        Filters normal = new Filters(CLAN, dink()), uim = new Filters(CLAN_UIM, dink());
        assertFalse(normal.uim); assertFalse(normal.ignoresDeathIn(12338)); assertTrue(normal.ignoresDeathIn(12342)); assertTrue(normal.safeDeathExceptions.isEmpty());
        assertTrue(uim.uim); assertTrue(uim.ignoresDeathIn(12338)); assertTrue(uim.ignoresDeathIn(12894));
        assertEquals(java.util.EnumSet.of(SafeDeathException.INFERNO, SafeDeathException.FIGHT_CAVE), uim.safeDeathExceptions);
        assertEquals("the rest is the clan's normal filters", 50000, uim.deathMinValue);
        Filters ownUim = new Filters(new IroncladEventsConfig() { @Override public boolean uimClanSettings() { return true; } }, dink());
        assertFalse("without clan filters, the UIM switch does nothing", ownUim.uim); assertFalse(ownUim.ignoresDeathIn(12338));
        Filters oldSite = new Filters(CLAN_UIM, preset(Json.obj("ignoredDeathRegions", "12342"), new JsonObject()));
        assertFalse("a site without UIM rules keeps the normal ones", oldSite.uim); assertTrue(oldSite.ignoresDeathIn(12342));
    }

    @Test public void deathMinimumCountsWhatIsLostAndHardcoreAlwaysCounts()
    {
        Filters f = new Filters(CLAN, dink());
        assertFalse(f.announcesDeath(49_999, false)); assertTrue(f.announcesDeath(50_000, false)); assertTrue(f.announcesDeath(0, true));
        assertTrue("0 means every death", new Filters(new IroncladEventsConfig() {}, dink()).announcesDeath(0, false));
    }

    @Test public void deathValueKeepsTheMostValuableItems() throws Exception
    {
        Client client = mock(Client.class); Player me = mock(Player.class);
        when(client.getLocalPlayer()).thenReturn(me); when(me.getSkullIcon()).thenReturn(SkullIcon.NONE);
        ItemContainer inv = mock(ItemContainer.class), worn = mock(ItemContainer.class);
        // Item 1: 1m each; item 2: a stack of 100 coins-like items at 1k; item 3: 10k.
        when(inv.getItems()).thenReturn(new Item[]{new Item(1, 1), new Item(2, 100), null});
        when(worn.getItems()).thenReturn(new Item[]{new Item(3, 1)});
        when(client.getItemContainer(InventoryID.INV)).thenReturn(inv); when(client.getItemContainer(InventoryID.WORN)).thenReturn(worn);
        java.util.function.IntToLongFunction price = id -> id == 1 ? 1_000_000 : id == 2 ? 1_000 : 10_000;
        // Kept: 1m, 10k, 1k; lost: 99 × 1k.
        assertEquals(99_000, com.ironcladrs.events.death.DeathValue.lost(client, price));
        when(client.isPrayerActive(Prayer.PROTECT_ITEM)).thenReturn(true);
        assertEquals(98_000, com.ironcladrs.events.death.DeathValue.lost(client, price));
        when(me.getSkullIcon()).thenReturn(SkullIcon.SKULL);
        assertEquals("skulled: everything", 1_110_000, com.ironcladrs.events.death.DeathValue.lost(client, price));
        when(me.getSkullIcon()).thenReturn(SkullIcon.NONE); when(client.isPrayerActive(Prayer.PROTECT_ITEM)).thenReturn(false);
        when(client.getVarbitValue(VarbitID.IRONMAN)).thenReturn(2);
        assertEquals("an Ultimate Ironman keeps nothing, as Dink counts it", 1_110_000, com.ironcladrs.events.death.DeathValue.lost(client, price));
    }

    @Test public void cheapDeathsAreNotSentAndNothingAboutItemsIs() throws Exception
    {
        DeathListener listener = new DeathListener(); Client client = mock(Client.class); Player me = mock(Player.class);
        Consent consent = mock(Consent.class); Outbox outbox = mock(Outbox.class); ItemManager items = mock(ItemManager.class); SyncService sync = mock(SyncService.class);
        when(sync.state()).thenReturn(dink()); when(consent.allows("deaths")).thenReturn(true);
        when(client.getLocalPlayer()).thenReturn(me); when(me.getSkullIcon()).thenReturn(SkullIcon.NONE); when(me.getLocalLocation()).thenReturn(null);
        ItemContainer inv = mock(ItemContainer.class); when(client.getItemContainer(InventoryID.INV)).thenReturn(inv);
        when(inv.getItems()).thenReturn(new Item[]{new Item(5, 1), new Item(5, 1), new Item(5, 1), new Item(5, 1)});
        when(items.canonicalize(anyInt())).thenAnswer(a -> a.getArgument(0)); when(items.getItemPrice(5)).thenReturn(40_000L);
        TestSupport.inject(listener, "client", client); TestSupport.inject(listener, "consent", consent); TestSupport.inject(listener, "outbox", outbox); TestSupport.inject(listener, "guard", mock(PlayerGuard.class));
        TestSupport.inject(listener, "screenshots", mock(Screenshots.class)); TestSupport.inject(listener, "sync", sync); TestSupport.inject(listener, "items", items);
        TestSupport.inject(listener, "config", new IroncladEventsConfig() { @Override public boolean useClanSettings() { return true; } @Override public boolean autoDeaths() { return true; } });

        when(client.getTickCount()).thenReturn(1); listener.onActorDeath(new ActorDeath(me));
        verifyNoInteractions(outbox); // 40k lost, under 50k

        when(client.getVarbitValue(VarbitID.IRONMAN)).thenReturn(3); when(client.getTickCount()).thenReturn(2); listener.onActorDeath(new ActorDeath(me));
        org.mockito.ArgumentCaptor<JsonObject> payload = org.mockito.ArgumentCaptor.forClass(JsonObject.class);
        verify(outbox).submit(any(), eq("deaths"), eq("/death"), payload.capture(), isNull(), any());
        assertEquals("hardcore always counts; the gp lost and PvP flag go with it, as Dink's card needs", Arrays.asList("at", "valueLost", "pvp"), new java.util.ArrayList<>(payload.getValue().keySet()));
        assertEquals("three items kept, one lost, as Dink counts it", 40_000L, payload.getValue().get("valueLost").getAsLong());
    }
}
