package com.ironcladrs.events.filters;

import com.google.gson.JsonObject;
import com.ironcladrs.events.ClueTier;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.loot.LootMatcher;
import com.ironcladrs.events.sync.SessionState;
import java.util.*;

/**
 * Dink-style rules for what is sent (user, 2026-11-27: "more specific like dinks settings", and
 * clan staff setting them on the website). One snapshot per decision: the member's own settings,
 * or, with Use clan filters on, the clan's from the website (any rule the clan left out keeps the
 * member's own). Each feature asks this; nothing here sends anything.
 */
public final class Filters
{
    public final boolean clan;
    public final long screenshotMinValue;
    public final Set<String> alwaysSend, onlyAccounts, ignoredDeathRegions;
    public final boolean sendClueLoot, relayBroadcasts, petDuplicates, virtualLevels;
    public final int levelMinimum, levelInterval, levelEveryFrom, totalLevelInterval, screenshotScale;
    public final long deathMinValue;
    /** The clan's UIM death rules are in use (the member's "UIM clan filters" switch). */
    public final boolean uim;
    public final ClueTier clueMinTier;
    public final int rarityOverride;
    public final boolean rarityAndValue, ignoreSafeDeaths;
    public final Set<com.ironcladrs.events.SafeDeathException> safeDeathExceptions;
    public final com.ironcladrs.events.CombatTaskTier combatTaskMinTier;
    public final com.ironcladrs.events.DiaryTier diaryMinTier;

    /** The shared, cached rules for this state; handlers use this, not the constructor. */
    public static Filters of(IroncladEventsConfig config, SessionState state) { return Rules.of(config, state).filters; }
    public Filters(IroncladEventsConfig config, SessionState state)
    {
        JsonObject preset = state.clanPreset();
        clan = config.useClanSettings() && preset.size() > 0;
        JsonObject f = clan ? Json.object(preset, "filters") : new JsonObject();
        // UIM clan filters replace only the keys the clan's "uim" object holds (its death rules).
        JsonObject uimRules = clan && config.uimClanSettings() ? Json.object(preset, "uim") : new JsonObject();
        uim = uimRules.size() > 0;
        if (uim)
        {
            f = f.deepCopy();
            for (java.util.Map.Entry<String, com.google.gson.JsonElement> rule : uimRules.entrySet()) { f.add(rule.getKey(), rule.getValue()); }
        }
        alwaysSend = names(text(f, "alwaysSendItems", config.alwaysSendItems()));
        screenshotMinValue = number(f, "screenshotMinValue", config.screenshotMinValue(), 0, Integer.MAX_VALUE);
        sendClueLoot = flag(f, "sendClueLoot", config.sendClueLoot());
        screenshotScale = (int) number(f, "screenshotScale", config.screenshotScale(), 25, 100);
        relayBroadcasts = flag(f, "relayBroadcasts", config.relayBroadcasts());
        ignoredDeathRegions = names(text(f, "ignoredDeathRegions", config.ignoredDeathRegions()));
        petDuplicates = flag(f, "petDuplicates", config.petDuplicates());
        levelMinimum = (int) number(f, "levelMinimum", config.levelMinimum(), 1, 126);
        levelInterval = (int) number(f, "levelInterval", config.levelInterval(), 1, 50);
        levelEveryFrom = (int) number(f, "levelEveryFrom", config.levelEveryFrom(), 0, 126);
        deathMinValue = number(f, "deathMinValue", config.deathMinValue(), 0, Integer.MAX_VALUE);
        virtualLevels = flag(f, "virtualLevels", config.virtualLevels());
        totalLevelInterval = (int) number(f, "totalLevelInterval", config.totalLevelInterval(), 25, 500);
        clueMinTier = f.has("clueMinTier") ? ClueTier.of(Json.text(f, "clueMinTier")) : config.clueMinTier();
        rarityOverride = (int) number(f, "rarityOverride", config.rarityOverride(), 0, 10_000_000);
        rarityAndValue = flag(f, "rarityAndValue", config.rarityAndValue());
        ignoreSafeDeaths = flag(f, "ignoreSafeDeaths", config.ignoreSafeDeaths());
        if (f.has("safeDeathExceptions"))
        {
            Set<com.ironcladrs.events.SafeDeathException> chosen = EnumSet.noneOf(com.ironcladrs.events.SafeDeathException.class);
            for (String name : Json.text(f, "safeDeathExceptions").split(",")) { com.ironcladrs.events.SafeDeathException e = com.ironcladrs.events.SafeDeathException.of(name); if (e != null) { chosen.add(e); } }
            safeDeathExceptions = chosen;
        }
        else
        {
            Set<com.ironcladrs.events.SafeDeathException> own = config.safeDeathExceptions();
            safeDeathExceptions = own == null || own.isEmpty() ? EnumSet.noneOf(com.ironcladrs.events.SafeDeathException.class) : EnumSet.copyOf(own);
        }
        combatTaskMinTier = f.has("caMinTier") ? com.ironcladrs.events.CombatTaskTier.of(Json.text(f, "caMinTier")) : config.combatTaskMinTier();
        diaryMinTier = f.has("diaryMinTier") ? com.ironcladrs.events.DiaryTier.of(Json.text(f, "diaryMinTier")) : config.diaryMinTier();
        // The account list is always the member's own: it is about their alts, not the clan.
        onlyAccounts = names(config.onlyAccounts());
    }

    // ── Rules ────────────────────────────────────────────────────────────────
    /** An empty list means every linked account. */
    public boolean accountAllowed(String rsn) { return onlyAccounts.isEmpty() || onlyAccounts.contains(LootMatcher.normalize(rsn)); }
    public boolean alwaysSends(String itemName) { return alwaysSend.contains(LootMatcher.normalize(itemName)); }
    public static boolean isClueLoot(String source) { return source != null && source.toLowerCase(Locale.ROOT).startsWith("clue scroll"); }
    /** A level worth announcing: at or above the minimum, on the interval, or any level from "every level from" up. */
    public boolean announcesLevel(int level)
    { return level >= levelMinimum && ((level - levelMinimum) % levelInterval == 0 || (levelEveryFrom > 0 && level >= levelEveryFrom)); }
    /** A death worth announcing by what it lost; hardcore deaths and a 0 minimum always are. */
    public boolean announcesDeath(long lost, boolean hardcore) { return hardcore || deathMinValue <= 0 || lost >= deathMinValue; }
    /** Crossing a multiple of the interval, from 500 total up. */
    public boolean announcesTotal(int before, int now) { return now >= 500 && now / totalLevelInterval > before / totalLevelInterval; }
    public int totalMilestone(int now) { return now / totalLevelInterval * totalLevelInterval; }
    public boolean sharesClue(String tier) { return ClueTier.of(tier).ordinal() >= clueMinTier.ordinal(); }
    public boolean ignoresDeathIn(int regionId) { return ignoredDeathRegions.contains(Integer.toString(regionId)); }
    /** Rare enough for the override ("1 in N" at least the chosen X)? Off when X is 0. */
    public boolean rare(int oneInN) { return rarityOverride > 0 && oneInN >= rarityOverride; }
    public boolean announcesCombatTask(String tier) { return com.ironcladrs.events.CombatTaskTier.of(tier).ordinal() >= combatTaskMinTier.ordinal(); }
    public boolean announcesDiary(String tier) { return com.ironcladrs.events.DiaryTier.of(tier).ordinal() >= diaryMinTier.ordinal(); }

    // ── Reading the clan's values, falling back to the member's own ─────────
    private static String text(JsonObject f, String key, String own) { return f.has(key) ? Json.text(f, key) : own == null ? "" : own; }
    private static boolean flag(JsonObject f, String key, boolean own) { return f.has(key) ? Json.flag(f, key) : own; }
    private static long number(JsonObject f, String key, long own, long min, long max)
    { long v = f.has(key) ? Json.number(f, key, own) : own; return Math.max(min, Math.min(max, v)); }
    private static Set<String> names(String text)
    {
        Set<String> result = new HashSet<>();
        String bounded = text == null ? "" : text.substring(0, Math.min(1000, text.length()));
        for (String value : bounded.split("[,\\r\\n]")) { if (!value.trim().isEmpty()) { result.add(LootMatcher.normalize(value)); } }
        return result;
    }
}
