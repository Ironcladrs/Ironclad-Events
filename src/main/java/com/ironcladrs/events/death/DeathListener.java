package com.ironcladrs.events.death;

import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.Screenshots;
import com.ironcladrs.events.queue.*;
import java.time.Instant;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.events.ActorDeath;
import net.runelite.client.eventbus.Subscribe;

/**
 * Post-death notification of the local player only, with what Dink's card needs: the gp lost
 * (DeathValue), whether a player did it, and the NPC that did. A player killer is never named
 * (RuneLite's rules on other players' data). No position or item list is sent.
 */
@Singleton
public class DeathListener
{
    @Inject private Client client;
    @Inject private IroncladEventsConfig config;
    @Inject private Consent consent;
    @Inject private Screenshots screenshots;
    @Inject private Outbox outbox;
    @Inject private com.ironcladrs.events.PlayerGuard guard;
    @Inject private net.runelite.client.game.ItemManager items;
    @Inject private com.ironcladrs.events.sync.SyncService sync;
    private int lastTick = -1;
    @Subscribe public void onActorDeath(ActorDeath event)
    {
        if (client.getLocalPlayer() == null || event.getActor() != client.getLocalPlayer() || !consent.allows("deaths")) { return; }
        int tick = client.getTickCount(); if (tick == lastTick) { return; } lastTick = tick;
        // Deaths in regions the member (or the clan) listed, such as safe minigames, are never announced.
        int region = -1;
        try
        {
            net.runelite.api.coords.LocalPoint here = client.getLocalPlayer().getLocalLocation();
            if (here != null) { region = net.runelite.api.coords.WorldPoint.fromLocalInstance(client, here).getRegionID(); }
        }
        catch (RuntimeException ignored) { region = -1; /* Location unknown: announce as usual. */ }
        com.ironcladrs.events.filters.Filters filters = com.ironcladrs.events.filters.Filters.of(config, sync.state());
        if (region >= 0 && filters.ignoresDeathIn(region)) { return; }
        // Nothing lost: not Wall of Shame material (Dink's rules, SafeDeaths), unless chosen to still count.
        if (region >= 0 && filters.ignoreSafeDeaths && SafeDeaths.safe(client, region, filters.safeDeathExceptions)) { return; }
        // Only deaths that lose enough (Dink's deathMinValue). Like Dink, a death where nothing is lost
        // (a safe minigame, the Inferno) is never held to the minimum. Nothing about the items is sent.
        boolean safeArea = region >= 0 && SafeDeaths.safe(client, region, java.util.EnumSet.noneOf(com.ironcladrs.events.SafeDeathException.class));
        long lost = safeArea ? 0 : DeathValue.lost(client, id -> items.getItemPrice(items.canonicalize(id)));
        if (filters.deathMinValue > 0 && !safeArea)
        {
            int ironman = client.getVarbitValue(net.runelite.api.gameval.VarbitID.IRONMAN);
            boolean hardcore = ironman == 3 || ironman == 5;
            if (!filters.announcesDeath(lost, hardcore)) { return; }
        }
        com.google.gson.JsonObject payload = Json.obj("at", Instant.now(), "valueLost", lost);
        Actor killer = killer(client.getLocalPlayer());
        payload.addProperty("pvp", killer instanceof Player);
        // A safe death (the Gauntlet, raids, minigames) is held to no minimum, as in Dink.
        if (safeArea) { payload.addProperty("safe", true); }
        if (killer instanceof NPC && killer.getName() != null)
        { payload.addProperty("killer", net.runelite.client.util.Text.removeTags(killer.getName())); payload.addProperty("killerNpcId", ((NPC) killer).getId()); }
        // The account that died, even if it logs out before the upload goes (2026-12-01).
        com.ironcladrs.events.PlayerGuard.Identity who = guard.identity();
        if (config.deathScreenshots()) { screenshots.capture(bytes -> outbox.submit(who, "deaths", "/death", payload, bytes, ignored -> {})); }
        else { outbox.submit(who, "deaths", "/death", payload, null, ignored -> {}); }
    }
    /** Who killed the player, as Dink judges it: the target fighting back, else whoever was attacking. Once per death. */
    private Actor killer(Player me)
    {
        Actor target = me.getInteracting();
        if (target != null && target.getInteracting() == me) { return target; }
        net.runelite.api.WorldView view = client.getTopLevelWorldView();
        if (view == null) { return target; }
        for (NPC npc : view.npcs()) { if (npc != null && npc.getInteracting() == me) { return npc; } }
        for (Player other : view.players()) { if (other != null && other != me && other.getInteracting() == me) { return other; } }
        return target;
    }
    public void reset() { lastTick = -1; }
}
