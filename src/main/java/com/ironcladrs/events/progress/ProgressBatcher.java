package com.ironcladrs.events.progress;

import com.google.gson.*;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.queue.*;
import com.ironcladrs.events.sync.*;
import java.time.Instant;
import java.util.*;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.*;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

/** Reports current totals, never event scores. Rate limiting includes immediate KC reports. */
@Singleton
public class ProgressBatcher
{
    @Inject private Client client;
    @Inject private Consent consent;
    @Inject private SyncService sync;
    @Inject private Outbox outbox;
    @Inject private XpCollector xp;
    @Inject private KillCountCollector kc;
    private Instant next = Instant.EPOCH, observedAt;
    private final Map<Long, Long> activeSeconds = new HashMap<>();
    /**
     * What happened to the bounty kills last time, in words, for the Bounties tab (CJ, 2026-12-29: "not tracking in
     * plugin or on website"): without it nobody could tell a kill the plugin never saw from one the site refused.
     */
    private static volatile String bountyStatus = "";
    private volatile String unread = "";
    private Instant sessionFrom = Instant.now();
    public static String bountyStatus() { return bountyStatus; }
    private static final java.time.format.DateTimeFormatter CLOCK = java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).withZone(java.time.ZoneId.systemDefault());
    @Subscribe public void onChatMessage(ChatMessage event)
    {
        String text = Text.removeTags(event.getMessage());
        // A kill count line of another chat type, or one that didn't read, is named on the Bounties tab (CJ, 2026-12-29).
        boolean kcLine = text.replace('\u00A0', ' ').toLowerCase(Locale.ROOT).contains("count is");
        // Kill counts can arrive as SPAM, the type the game's chat filter can hide (CJ, 2026-12-29: "Saw a kill count
        // line as SPAM, not read: Your Brutus kill count is: 662.").
        if (event.getType() != ChatMessageType.GAMEMESSAGE && event.getType() != ChatMessageType.SPAM) { if (kcLine) { unread = "Saw a kill count line as " + event.getType() + ", not read: " + text; } return; }
        if (kc.accept(text, client.getTickCount()) == null && kcLine) { unread = "Saw a kill count line it couldn't read: " + text; }

    }
    public void tick(Instant now)
    {
        if (!consent.allows("progress")) { activeSeconds.clear(); observedAt = null; bountyStatus = ""; return; }
        Set<Long> liveIds = new HashSet<>();
        for (JsonElement value : sync.state().eventsView())
        { if (value.isJsonObject() && SessionState.inWindow(value.getAsJsonObject(), now)) { liveIds.add(Json.number(value.getAsJsonObject(), "id", -1)); } }
        long elapsed = observedAt == null ? 0 : Math.max(0, Math.min(2, java.time.Duration.between(observedAt, now).getSeconds())); observedAt = now;
        activeSeconds.keySet().retainAll(liveIds); for (long id : liveIds) { activeSeconds.merge(id, elapsed, Long::sum); }
        if (now.isBefore(next)) { return; }
        Set<String> skills = tracked("xp", now), bosses = tracked("kc", now), hunted = bountyMetrics(sync.state().syncView(), false); bosses.addAll(hunted);
        JsonArray xpRows = new JsonArray(), kcRows = new JsonArray();
        for (Skill skill : Skill.values())
        {
            if (skill == Skill.OVERALL || !skills.contains(Json.norm(skill.name()))) { continue; }
            Integer value = xp.get(skill); xpRows.add(Json.obj("skill", skill.name(), "xp", value == null ? client.getSkillExperience(skill) : value));
        }
        for (String boss : bosses)
        {
            KillCountCollector.Count count = kc.get(boss); if (count == null) { continue; }
            JsonObject row = Json.obj("name", count.name, "count", count.count);
            // For a bounty boss, every kill seen this session and when, so the kills before the first report count too.
            if (hunted.contains(boss)) { row.add("seen", seen(kc.seen(boss))); }
            kcRows.add(row);
        }
        boolean bountyRows = false;
        for (String boss : hunted) { if (kc.get(boss) != null) { bountyRows = true; } }
        if (hunted.isEmpty()) { bountyStatus = ""; }
        else if (!bountyRows) { bountyStatus = unread.isEmpty() ? "No kill message for " + String.join(", ", hunted) + " seen since " + CLOCK.format(sessionFrom) + ". Kills show once the game says \"Your ... kill count is\"." : unread; }
        JsonArray activity = new JsonArray(); activeSeconds.forEach((id, seconds) -> { if (seconds > 0) { activity.add(Json.obj("eventId", id, "seconds", Math.min(900, seconds))); } });
        if (xpRows.size() == 0 && kcRows.size() == 0 && activity.size() == 0) { return; }
        final boolean bounty = bountyRows;
        if (outbox.submit("progress", "/progress", Json.obj("at", now, "xp", xpRows, "kc", kcRows, "activeSeconds", activity), null, result -> { if (bounty) { told(result); } settled(result); }))
        {
            if (bounty) { bountyStatus = "Sending your kills (" + CLOCK.format(now) + ")…"; } activeSeconds.replaceAll((id, seconds) -> 0L); next = now.plusSeconds(sync.state().limit("progressEverySec", 300, 20, 3600)); }
    }
    private Set<String> tracked(String key, Instant at)
    {
        Set<String> result = new HashSet<>();
        for (JsonElement value : sync.state().eventsView())
        { if (value.isJsonObject() && SessionState.inWindow(value.getAsJsonObject(), at))
        { for (JsonElement metric : Json.array(Json.object(value.getAsJsonObject(), "metrics"), key)) { if (metric.isJsonPrimitive()) { result.add(Json.norm(metric.getAsString())); } } } }
        return result;
    }
    /**
     * Bosses of the open bounties this member hunts (CJ, 2026-12-27: "Plugin KC #1, Wiseoldman #2"). The site
     * decides who counts; the plugin sends for every boss hunt but one whose initial screenshot was refused.
     * With {@code joinedOnly} false, also the bosses of open bounties this plugin hasn't seen the member join: the
     * plugin learns of a join at its next sync, up to 10 minutes later, and the kills before that were lost
     * (CJ, 2026-12-29: "opened a new bounty, killed about 6 brutus, and waited 5 minutes and nothing").
     */
    public static Set<String> bountyMetrics(JsonObject sync) { return bountyMetrics(sync, true); }
    public static Set<String> bountyMetrics(JsonObject sync, boolean joinedOnly)
    {
        Set<String> result = new HashSet<>();
        for (JsonElement value : Json.array(sync, "bounties"))
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject bounty = value.getAsJsonObject();
            if (!"open".equals(Json.text(bounty, "state")) || Json.text(bounty, "metric").isEmpty()) { continue; }
            if (!bounty.has("me") || !bounty.get("me").isJsonObject()) { if (!joinedOnly) { result.add(Json.norm(Json.text(bounty, "metric"))); } continue; }
            // The site decides who is counted (CJ, 2026-12-28: a kill-count bounty may need no screenshots); only a
            // refused initial screenshot stops the plugin sending.
            if (!"denied".equals(Json.text(bounty.getAsJsonObject("me"), "initial"))) { result.add(Json.norm(Json.text(bounty, "metric"))); }
        }
        return result;
    }
    static JsonArray seen(List<long[]> marks)
    {
        JsonArray out = new JsonArray();
        for (long[] mark : marks) { out.add(Json.obj("count", mark[0], "at", Instant.ofEpochMilli(mark[1]).toString())); }
        return out;
    }
    private static void told(ApiClient.Result result)
    {
        String at = CLOCK.format(Instant.now());
        if (result.success() && !Json.text(result.data, "skipped").isEmpty()) { bountyStatus = "The site asked to wait before the next report (" + at + "). Trying again shortly."; }
        else if (result.success()) { bountyStatus = "Sent your kills at " + at + ". The site counted " + Json.number(result.data, "bountyCounts", 0) + " new reading(s)."; }
        else { bountyStatus = "Your kills weren't sent (" + at + "): " + result.message(); }
    }
    /** The site skips a report sent too soon and says when the next is welcome; a failed one waits as long. */
    void settled(ApiClient.Result result)
    {
        if (result.success() && Json.text(result.data, "skipped").isEmpty()) { return; }
        Instant welcome = Instant.now().plusSeconds(result.retryAfter());
        if (welcome.isAfter(next)) { next = welcome; }
    }
    /**
     * Keeps {@code next}: the site counts its five minutes per key, not per login, so starting over on
     * each world hop sent progress too soon and filled chat with "couldn't reach the site" (2026-11-30).
     */
    public void reset() { observedAt = null; activeSeconds.clear(); sessionFrom = Instant.now(); unread = ""; }
}
