package com.ironcladrs.events.death;

import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.Screenshots;
import com.ironcladrs.events.queue.*;
import java.time.Instant;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.events.ActorDeath;
import net.runelite.client.eventbus.Subscribe;

/**
 * Post-death notification of the local player only. Nothing about wealth, position or the killer is
 * sent; with a death minimum set, the value lost is worked out locally only to decide (DeathValue).
 */
@Singleton
public class DeathListener
{
    @Inject private Client client;
    @Inject private IroncladEventsConfig config;
    @Inject private Consent consent;
    @Inject private Screenshots screenshots;
    @Inject private Outbox outbox;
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
        if (filters.deathMinValue > 0 && !safeArea)
        {
            int ironman = client.getVarbitValue(net.runelite.api.gameval.VarbitID.IRONMAN);
            boolean hardcore = ironman == 3 || ironman == 5;
            if (!filters.announcesDeath(DeathValue.lost(client, id -> items.getItemPrice(items.canonicalize(id))), hardcore)) { return; }
        }
        com.google.gson.JsonObject payload = Json.obj("at", Instant.now());
        if (config.deathScreenshots()) { screenshots.capture(bytes -> outbox.submit("deaths", "/death", payload, bytes, ignored -> {})); }
        else { outbox.submit("deaths", "/death", payload, null, ignored -> {}); }
    }
    public void reset() { lastTick = -1; }
}
