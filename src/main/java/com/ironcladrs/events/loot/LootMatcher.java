package com.ironcladrs.events.loot;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.sync.SessionState;
import java.time.Instant;

/** Event matching never evaluates game rules; the server remains the authority. */
public final class LootMatcher
{
    private LootMatcher() {}
    public static boolean matches(JsonArray events, long wallMinGp, String source, JsonArray items, Instant at)
    {
        long value = 0;
        for (JsonElement item : items)
        {
            JsonObject i = item.getAsJsonObject();
            long price = Math.max(0, Json.number(i, "priceEach", 0)), qty = Math.max(0, Json.number(i, "quantity", 0));
            if (qty > 0 && price > (Long.MAX_VALUE - value) / qty) { value = Long.MAX_VALUE; }
            else { value += price * qty; }
        }
        if (wallMinGp >= 0 && value >= wallMinGp) { return true; }
        for (JsonElement valueEvent : events)
        {
            if (!valueEvent.isJsonObject()) { continue; }
            JsonObject event = valueEvent.getAsJsonObject();
            if (!SessionState.inWindow(event, at)) { continue; }
            Lists lists = lists(events, event);
            if (lists.all || lists.sources.contains(normalize(source))) { return true; }
            for (JsonElement item : items)
            {
                JsonObject i = item.getAsJsonObject();
                if (lists.itemIds.contains(normalize(Json.text(i, "id"))) || lists.names.contains(normalize(Json.text(i, "name")))) { return true; }
            }
        }
        return false;
    }
    /**
     * A drop of an item a bounty this member hunts is after (CJ, 2027-01-01: "When using plugin, when getting
     * drop, it should auto submit"). Only a hint to send it; the site decides whether it counts.
     */
    public static boolean huntedBounty(JsonObject sync, JsonArray items)
    {
        for (JsonElement value : Json.array(sync, "bounties"))
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject bounty = value.getAsJsonObject();
            long hunted = Json.number(bounty, "huntItem", 0);
            if (hunted <= 0 || !"open".equals(Json.text(bounty, "state")) || !bounty.has("me") || !bounty.get("me").isJsonObject()) { continue; }
            for (JsonElement item : items) { if (item.isJsonObject() && Json.number(item.getAsJsonObject(), "id", -1) == hunted) { return true; } }
        }
        return false;
    }
    public static String normalize(String value)
    { return Json.norm(value).replaceAll("['‘’ʼ`“”\"]", ""); }

    // ── Each event's lists, normalised once per sync ─────────────────────────
    // Two Domination events send thousands of names; normalising each with a regex on every drop took
    // about 50 ms of the game thread per drop (CJ, 2027-01-01: "its also just slowing my computer down").
    // Only the current sync's events are kept: a new sync is a new array, and the old sets go with it.
    private static final class Lists
    {
        final boolean all; final java.util.Set<String> sources, itemIds, names;
        Lists(JsonObject match)
        { all = "all".equals(Json.text(match, "mode")); sources = set(Json.array(match, "sources")); itemIds = set(Json.array(match, "itemIds")); names = set(Json.array(match, "names")); }
        private static java.util.Set<String> set(JsonArray values)
        { java.util.Set<String> out = new java.util.HashSet<>(); for (JsonElement value : values) { if (value.isJsonPrimitive()) { out.add(normalize(value.getAsString())); } } return out; }
    }
    private static final class Cache { final JsonArray events; final java.util.Map<JsonObject, Lists> lists = new java.util.IdentityHashMap<>(); Cache(JsonArray events) { this.events = events; } }
    private static volatile Cache cache;
    private static Lists lists(JsonArray events, JsonObject event)
    {
        Cache current = cache;
        if (current == null || current.events != events) { current = new Cache(events); cache = current; }
        synchronized (current) { return current.lists.computeIfAbsent(event, e -> new Lists(Json.object(e, "match"))); }
    }
    /** Lets go of the last sync's lists (the plugin was turned off). */
    public static void clear() { cache = null; }
}
