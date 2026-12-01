package com.ironcladrs.events.filters;

import com.google.gson.*;
import com.ironcladrs.events.*;
import com.ironcladrs.events.api.dto.Json;
import java.util.*;
import net.runelite.client.config.ConfigManager;

/**
 * Shows the clan's filters in RuneLite's settings tab (user, 2026-11-30: "make Clan Defaults populate the
 * settings tab"). Turning clan filters on saves the member's own filter values, then copies the clan's
 * into the same settings; turning them off puts the member's back. What is applied doesn't change:
 * with clan filters on, {@link Filters} and the loot policy already read the clan's values live, so this
 * only makes the tab show what is in effect. It writes only filter settings, never an upload switch, and
 * only when the member turns clan filters on, presses Update, or changes the UIM switch.
 */
public final class ClanCopy
{
    public static final String BACKUP_KEY = "personalFilters", REVISION_KEY = "clanFiltersCopied";
    /** Clan field to setting key, with the same bounds {@link Filters} applies. */
    private static final String[][] INTS = {
        {"minimumWallValue", "minimumWallValue", "0", "2147483647"}, {"screenshotMinValue", "screenshotMinValue", "0", "2147483647"},
        {"screenshotScale", "screenshotScale", "25", "100"}, {"rarityOverride", "rarityOverride", "0", "10000000"},
        {"deathMinValue", "deathMinValue", "0", "2147483647"}, {"levelMinimum", "levelMinimum", "1", "126"}, {"levelInterval", "levelInterval", "1", "50"},
        {"levelEveryFrom", "levelEveryFrom", "0", "126"}, {"totalLevelInterval", "totalLevelInterval", "25", "500"}};
    private static final String[][] BOOLS = {{"sendClueLoot", "sendClueLoot"}, {"rarityAndValue", "rarityAndValue"}, {"relayBroadcasts", "relayBroadcasts"},
        {"ignoreSafeDeaths", "ignoreSafeDeaths"}, {"petDuplicates", "petDuplicates"}, {"virtualLevels", "virtualLevels"}};
    private static final String[][] TEXTS = {{"ignoredLootItems", "ignoredLootItems"}, {"ignoredLootSources", "ignoredLootSources"},
        {"alwaysSendItems", "alwaysSendItems"}, {"ignoredDeathRegions", "ignoredDeathRegions"}};
    /** Every setting this may write: filters only. */
    public static final List<String> KEYS;
    static
    {
        List<String> keys = new ArrayList<>();
        for (String[][] group : new String[][][]{INTS, BOOLS, TEXTS}) { for (String[] row : group) { keys.add(row[1]); } }
        keys.addAll(Arrays.asList("clueMinTier", "combatTaskMinTier", "diaryMinTier", "safeDeathExceptions"));
        KEYS = Collections.unmodifiableList(keys);
    }

    private ClanCopy() {}

    /** The clan's rules as the member would see them, the UIM ones over the top when that switch is on. */
    static JsonObject rules(JsonObject preset, boolean uim)
    {
        JsonObject rules = Json.object(preset, "filters").deepCopy();
        if (uim) { for (Map.Entry<String, JsonElement> rule : Json.object(preset, "uim").entrySet()) { rules.add(rule.getKey(), rule.getValue()); } }
        return rules;
    }
    /** Setting key to value, for every rule the clan sets. A rule the clan leaves out keeps the member's own. */
    public static Map<String, Object> values(JsonObject preset, boolean uim)
    {
        JsonObject f = rules(preset, uim); Map<String, Object> out = new LinkedHashMap<>();
        for (String[] row : INTS)
        {
            JsonElement value = f.get(row[0]);
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber())
            { out.put(row[1], (int) Math.max(Long.parseLong(row[2]), Math.min(Long.parseLong(row[3]), value.getAsLong()))); }
        }
        for (String[] row : BOOLS)
        { JsonElement value = f.get(row[0]); if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) { out.put(row[1], value.getAsBoolean()); } }
        for (String[] row : TEXTS) { if (f.has(row[0])) { out.put(row[1], Json.text(f, row[0])); } }
        if (f.has("clueMinTier")) { out.put("clueMinTier", ClueTier.of(Json.text(f, "clueMinTier"))); }
        if (f.has("caMinTier")) { out.put("combatTaskMinTier", CombatTaskTier.of(Json.text(f, "caMinTier"))); }
        if (f.has("diaryMinTier")) { out.put("diaryMinTier", DiaryTier.of(Json.text(f, "diaryMinTier"))); }
        if (f.has("safeDeathExceptions"))
        {
            Set<SafeDeathException> chosen = EnumSet.noneOf(SafeDeathException.class);
            for (String name : Json.text(f, "safeDeathExceptions").split(",")) { SafeDeathException e = SafeDeathException.of(name); if (e != null) { chosen.add(e); } }
            out.put("safeDeathExceptions", chosen);
        }
        out.keySet().retainAll(KEYS);
        return out;
    }
    /** Saves the member's own values (once, so a second copy never saves the clan's), then writes the clan's. */
    public static void apply(ConfigManager configs, JsonObject preset, boolean uim)
    {
        if (Json.number(preset, "version", 0) != 1) { return; }
        String group = IroncladEventsConfig.GROUP;
        String saved = configs.getConfiguration(group, BACKUP_KEY);
        if (saved == null || saved.isEmpty())
        {
            JsonObject backup = new JsonObject();
            for (String key : KEYS) { String raw = configs.getConfiguration(group, key); if (raw == null) { backup.add(key, JsonNull.INSTANCE); } else { backup.addProperty(key, raw); } }
            configs.setConfiguration(group, BACKUP_KEY, backup.toString());
        }
        values(preset, uim).forEach((key, value) -> configs.setConfiguration(group, key, value));
        configs.setConfiguration(group, REVISION_KEY, revision(preset, uim));
    }
    /** Puts the member's own values back, exactly as they were (a setting never changed is unset again). */
    public static void restore(ConfigManager configs)
    {
        String group = IroncladEventsConfig.GROUP, saved = configs.getConfiguration(group, BACKUP_KEY);
        if (saved != null && !saved.isEmpty())
        {
            JsonObject backup;
            try { backup = new JsonParser().parse(saved).getAsJsonObject(); } catch (RuntimeException ex) { backup = new JsonObject(); }
            for (String key : KEYS)
            {
                if (!backup.has(key)) { continue; }
                JsonElement raw = backup.get(key);
                if (raw.isJsonNull()) { configs.unsetConfiguration(group, key); } else { configs.setConfiguration(group, key, raw.getAsString()); }
            }
        }
        configs.unsetConfiguration(group, BACKUP_KEY); configs.unsetConfiguration(group, REVISION_KEY);
    }
    static String revision(JsonObject preset, boolean uim) { return Json.text(preset, "revision") + (uim ? ":uim" : ""); }
    /** Clan filters are on, but the tab shows an older copy (or none yet): offer Update. */
    public static boolean stale(IroncladEventsConfig config, JsonObject preset)
    { return config.useClanSettings() && Json.number(preset, "version", 0) == 1 && !revision(preset, config.uimClanSettings()).equals(config.clanFiltersCopied()); }
}
