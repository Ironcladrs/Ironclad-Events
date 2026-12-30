package com.ironcladrs.events.queue;

import com.ironcladrs.events.*;
import com.ironcladrs.events.sync.SyncService;
import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Rechecked for every attempt, including jobs captured before a switch changed. A pure read: it runs
 * in every chat, stat, container and tick handler, so it never refreshes the identity (the plugin
 * does that each pulse and on every game state change) and reads the shared cached rules.
 */
@Singleton
public class Consent
{
    @Inject private PlayerGuard guard;
    @Inject private IroncladEventsConfig config;
    @Inject private SyncService sync;
    /**
     * For an upload captured on {@code who}. The account still logged in: {@link #allows}. One that has
     * since logged out (2026-12-01: a drop followed by a logout was lost): Connect still on, the same
     * plugin key, and the member's own switch for it, since the live session is gone. The site still
     * checks the account and its feature flags.
     */
    public boolean allowsFor(String feature, PlayerGuard.Identity who)
    {
        if (who == null) { return false; }
        if (who.equals(guard.identity())) { return allows(feature); }
        if (!config.connect() || !who.key().equals(config.apiKey())) { return false; }
        if (!com.ironcladrs.events.filters.Filters.of(config, sync.state()).accountAllowed(who.rsn)) { return false; }
        return memberSwitch(feature);
    }
    public boolean allows(String feature)
    {
        String server = feature.equals("combatTasks") || feature.equals("diaries") ? "milestones" : feature.equals("pkLoot") ? "loot" : feature;
        if (!config.connect() || guard.identity() == null || !sync.current() || !sync.state().feature(server)) { return false; }
        if (!com.ironcladrs.events.filters.Filters.of(config, sync.state()).accountAllowed(guard.identity().rsn)) { return false; }
        return memberSwitch(feature);
    }
    /** The member's own switch for an upload (the clan preset never turns one on). */
    private boolean memberSwitch(String feature)
    {
        switch (feature)
        {
            case "loot": return config.autoDrops() || config.wallOfFameDrops();
            // Only the member's own switch; the clan preset can never turn it on (audit SEC-1).
            case "pkLoot": return config.wallOfFameDrops() && config.sendPkLoot();
            case "combatTasks": return config.shareCombatTasks();
            case "diaries": return config.shareDiaries();
            case "prechecks": return true;
            case "bankPrechecks": return config.bankPrechecks();
            case "captain": return true;
            // Sent only when the member presses Send my look; the press is the consent.
            case "outfit": return true;
            case "progress": return config.liveProgress();
            case "account": return config.syncCollectionLog() || config.syncCombatAchievements() || config.syncQuests() || config.syncLevels();
            case "pbs": return config.autoPbs();
            case "chat": return config.relayClanChat();
            case "deaths": return config.autoDeaths();
            case "pets": return config.sharePets();
            case "milestones": return config.shareMilestones();
            case "clues": return config.shareClues();
            case "diagnostics": return config.sendErrorReports();
            default: return false;
        }
    }
    /** Each part of the account snapshot has its own switch; quests travel with diaries, levels with account type. */
    public boolean accountPart(String part)
    {
        if (!allows("account")) { return false; }
        switch (part)
        {
            case "collectionLog": return config.syncCollectionLog();
            case "combatAchievements": return config.syncCombatAchievements();
            case "quests": case "diaries": return config.syncQuests();
            case "levels": case "accountType": return config.syncLevels();
            default: return false;
        }
    }

}
