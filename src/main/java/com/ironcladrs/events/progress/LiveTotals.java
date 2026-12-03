package com.ironcladrs.events.progress;

import com.ironcladrs.events.api.dto.Json;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;

/**
 * Current XP and known kill counts, keyed by the site's metric names, for the panel's Live progress
 * box (user, 2026-12-02: it "updates every so often but not whenever getting xp"). Display only:
 * nothing here is sent anywhere. Read once a second on the client thread; it only reads values the
 * client already holds, so it costs next to nothing.
 */
@Singleton
public class LiveTotals
{
    @Inject private Client client;
    @Inject private KillCountCollector kc;

    /**
     * Every skill's XP and every kill count seen this session; null while not logged in (a hop or a
     * loading screen), so the panel keeps the last numbers instead of flashing back to the site's.
     */
    public Map<String, Long> snapshot()
    {
        if (client.getGameState() != GameState.LOGGED_IN) { return null; }
        Map<String, Long> out = new HashMap<>();
        for (Skill skill : Skill.values())
        {
            if (skill == Skill.OVERALL) { continue; }
            int xp = client.getSkillExperience(skill); if (xp > 0) { out.put(metric(skill.name()), (long) xp); }
        }
        for (KillCountCollector.Count count : kc.all()) { out.put(metric(count.name), (long) count.count); }
        return out;
    }

    /** The site's metric key for a skill or boss name; the same rules as claddyevents services/pluginProgress.js metric(). */
    public static String metric(String name)
    {
        String key = Json.norm(name).replace(":", "").replace(" ", "_");
        if (key.equals("runecraft")) { key = "runecrafting"; }
        if (key.equals("crystalline_hunllef")) { return "the_gauntlet"; }
        if (key.equals("corrupted_hunllef")) { return "the_corrupted_gauntlet"; }
        key = key.replaceAll("^clue_scroll_\\(([a-z]+)\\)$", "clue_scrolls_$1");
        return key.matches("^(tombs_of_amascut|theatre_of_blood)_.*") ? key.replaceAll("_mode$", "") : key;
    }
}
