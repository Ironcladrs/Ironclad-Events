package com.ironcladrs.events.loot;

import com.google.gson.*;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.sync.SessionState;
import java.util.*;

/** Filters never alter the item list used by Dink de-duplication or enable uploads. */
public final class LootPolicy
{
    public final int minimumWallValue;
    public final String ignoredItems, ignoredSources;
    public final boolean clan;
    /** The shared, cached policy for this state; handlers use this, not the constructor. */
    public static LootPolicy of(IroncladEventsConfig config, SessionState state) { return com.ironcladrs.events.filters.Rules.of(config, state).loot; }
    public LootPolicy(IroncladEventsConfig config, SessionState state)
    {
        JsonObject preset = state.clanPreset();
        clan = config.useClanSettings() && preset.size() > 0;
        JsonObject filters = Json.object(preset, "filters");
        minimumWallValue = clan ? Json.bounded(filters, "minimumWallValue", 0, 0, Integer.MAX_VALUE) : Math.max(0, config.minimumWallValue());
        ignoredItems = bounded(clan ? Json.text(filters, "ignoredLootItems") : config.ignoredLootItems());
        ignoredSources = bounded(clan ? Json.text(filters, "ignoredLootSources") : config.ignoredLootSources());
        ignoredItemNames = names(ignoredItems); ignoredSourceNames = names(ignoredSources);
    }
    private final Set<String> ignoredItemNames, ignoredSourceNames;
    private static String bounded(String value) { return value == null ? "" : value.substring(0, Math.min(500, value.length())); }
    public long wallMinimum(long serverMinimum) { return Math.max(serverMinimum, minimumWallValue); }
    public boolean ignores(String source, JsonArray items)
    {
        if (ignoredSourceNames.contains(LootMatcher.normalize(source))) { return true; }
        Set<String> ignored = ignoredItemNames;
        if (items.size() == 0) { return false; }
        for (JsonElement value : items)
        { if (!value.isJsonObject() || !ignored.contains(LootMatcher.normalize(Json.text(value.getAsJsonObject(), "name")))) { return false; } }
        return true;
    }
    private static Set<String> names(String text)
    {
        Set<String> result = new HashSet<>();
        for (String value : text.split("[,\\r\\n]")) { if (!value.trim().isEmpty()) { result.add(LootMatcher.normalize(value)); } }
        return result;
    }
}
