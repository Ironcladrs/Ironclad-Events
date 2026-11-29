package com.ironcladrs.events.account;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.ca.CombatAchievementReader;
import com.ironcladrs.events.queue.*;
import java.time.Instant;
import java.util.*;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

/** Account parts share the 12/hour budget. Changes coalesce without ever sending gear or location. */
@Singleton
public class AccountSnapshot
{
    @Inject private Client client;
    @Inject private Consent consent;
    @Inject private Outbox outbox;
    @Inject private CombatAchievementReader ca;
    // pending: collected, not yet queued. inFlight: queued, not yet accepted. last: accepted by the site.
    // A value only moves to last once the site accepts it, so a failed upload is sent again (audit BUG-1).
    private JsonObject pending = new JsonObject(), inFlight = new JsonObject(), last = new JsonObject();
    // Quests cost a client script each (~200), so they are read after login and after a quest only.
    private JsonObject quests;
    private final java.util.Deque<Instant> sent = new ArrayDeque<>();
    private boolean dirty = true;
    private Instant collectAt = Instant.EPOCH;
    private int readyTick;
    private final Map<Skill, Integer> observedLevels = new EnumMap<>(Skill.class);
    public void part(String name, JsonObject value)
    {
        if (!consent.accountPart(name)) { return; }
        if ("collectionLog".equals(name) && !Json.flag(value, "full") && pending.has(name))
        {
            JsonObject existing = Json.object(pending, name); JsonObject merged = Json.object(existing, "items");
            Json.object(value, "items").entrySet().forEach(entry -> merged.add(entry.getKey(), entry.getValue()));
            existing.add("items", merged); if (Json.flag(value, "newItem")) { existing.addProperty("newItem", true); } pending.add(name, existing);
        }
        else if (!value.equals(last.get(name)) && !value.equals(inFlight.get(name))) { pending.add(name, value.deepCopy()); }
    }
    @Subscribe public void onStatChanged(StatChanged event)
    { if (consent.allows("account") && event.getSkill() != Skill.OVERALL)
      { int level = client.getRealSkillLevel(event.getSkill()); Integer old = observedLevels.put(event.getSkill(), level); if (old == null || old != level) { dirty = true; } } }
    @Subscribe public void onChatMessage(ChatMessage event)
    {
        if (event.getType() != ChatMessageType.GAMEMESSAGE || !consent.allows("account")) { return; }
        String text = Text.removeTags(event.getMessage());
        boolean quest = text.contains("Quest complete") || text.contains("completed a quest");
        if (quest) { quests = null; }
        // The tier-completion line only; every message that mentions a diary used to trigger a full read.
        boolean diary = text.contains("You have completed all of the") && text.contains("tasks in the");
        if (quest || diary || text.contains("combat task:") || text.contains("Congratulations, you've completed")) { dirty = true; collectAt = Instant.now().plusSeconds(2); }
    }
    public void tick(Instant now)
    {
        if (!consent.allows("account")) { pending = new JsonObject(); dirty = true; return; }
        if (client.getTickCount() < readyTick) { return; }
        if (dirty && !now.isBefore(collectAt)) { collect(); dirty = false; collectAt = now.plusSeconds(30); }
        while (!sent.isEmpty() && !now.isBefore(sent.peek().plusSeconds(3600))) { sent.remove(); }
        // A part switched off after it was collected never leaves.
        for (String name : new java.util.ArrayList<>(pending.keySet())) { if (!consent.accountPart(name)) { pending.remove(name); } }
        if (pending.size() == 0 || sent.size() >= 12) { return; }
        if (inFlight.size() > 0) { return; }
        JsonObject payload = pending.deepCopy(); payload.addProperty("at", now.toString());
        JsonObject queued = pending;
        if (outbox.submit("account", "/account", payload, null, result -> settle(queued, result.success())))
        { inFlight = queued; pending = new JsonObject(); sent.add(now); }
    }
    /** The site accepted the parts (they become last) or they failed and go back into pending. */
    private void settle(JsonObject queued, boolean accepted)
    {
        if (queued != inFlight) { return; }
        inFlight = new JsonObject();
        if (accepted) { queued.entrySet().forEach(entry -> last.add(entry.getKey(), entry.getValue())); return; }
        for (Map.Entry<String, JsonElement> entry : queued.entrySet())
        {
            String name = entry.getKey();
            if (!pending.has(name)) { pending.add(name, entry.getValue()); continue; }
            // A newer partial collection log keeps the items of the failed one beneath its own.
            JsonObject newer = Json.object(pending, name);
            if ("collectionLog".equals(name) && !Json.flag(newer, "full") && entry.getValue().isJsonObject())
            {
                JsonObject older = entry.getValue().getAsJsonObject().deepCopy(), items = Json.object(older, "items");
                Json.object(newer, "items").entrySet().forEach(item -> items.add(item.getKey(), item.getValue()));
                older.add("items", items); if (Json.flag(newer, "newItem")) { older.addProperty("newItem", true); }
                pending.add(name, older);
            }
        }
        dirty = true;
    }
    private void collect()
    {
        JsonObject levels = new JsonObject(), diaries = new JsonObject();
        for (Skill skill : Skill.values()) { if (skill != Skill.OVERALL) { int level = client.getRealSkillLevel(skill); levels.addProperty(skill.name(), level); observedLevels.put(skill, level); } }
        if (quests == null)
        {
            JsonObject read = new JsonObject();
            for (Quest quest : Quest.values()) { read.add(Integer.toString(quest.getId()), Json.obj("name", quest.getName(), "state", quest.getState(client).name())); }
            quests = read;
        }
        // Diary completion flags are sufficient for eligibility; no diary UI or server action is triggered.
        diary(diaries, "Ardougne", VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE, VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE);
        diary(diaries, "Falador", VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE, VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE);
        diary(diaries, "Fremennik", VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE, VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE);
        diary(diaries, "Kandarin", VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE, VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE);
        diary(diaries, "Desert", VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE, VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE);
        diary(diaries, "Lumbridge", VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE, VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE);
        diary(diaries, "Morytania", VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE, VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE);
        diary(diaries, "Varrock", VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE, VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE);
        diary(diaries, "Wilderness", VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE, VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE);
        diary(diaries, "Western Provinces", VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE, VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE);
        diary(diaries, "Kourend", VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE, VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE);
        diary(diaries, "Karamja", net.runelite.api.Varbits.DIARY_KARAMJA_EASY, net.runelite.api.Varbits.DIARY_KARAMJA_MEDIUM, net.runelite.api.Varbits.DIARY_KARAMJA_HARD, VarbitID.KARAMJA_DIARY_ELITE_COMPLETE);
        part("levels", levels); part("quests", quests.deepCopy()); part("diaries", diaries);
        JsonObject achievements = ca.capture();
        if (Json.object(achievements, "tiers").size() == 6) { part("combatAchievements", achievements); }
        JsonObject type = Json.obj("ironman", client.getVarbitValue(VarbitID.IRONMAN), "groupSize", client.getVarbitValue(VarbitID.GIM_GROUPSIZE), "hardcoreMain", client.getVarbitValue(VarbitID.HC_MAIN));
        part("accountType", type);
    }
    private void diary(JsonObject result, String name, int... varbits)
    { JsonArray tiers = new JsonArray(); for (int varbit : varbits) { tiers.add(client.getVarbitValue(varbit) != 0); } result.add(name, tiers); }
    /** A switch changed: collect again, so a part just turned on goes without waiting for a change. */
    public void settingsChanged() { dirty = true; }
    public void reset() { pending = new JsonObject(); inFlight = new JsonObject(); last = new JsonObject(); quests = null; sent.clear(); observedLevels.clear(); dirty = true; collectAt = Instant.EPOCH; readyTick = client.getTickCount() + 2; }
}
