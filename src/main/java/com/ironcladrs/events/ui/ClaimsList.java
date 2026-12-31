package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.swing.*;
import net.runelite.client.ui.FontManager;

/**
 * The My claims list (Proposal note 11): All / Pending / Denied with counts, then one card per claim with
 * its name, source and kill count, a status tag with a symbol (tick, clock, cross) so it never rests on
 * colour alone, when it was claimed, and staff's reason for a denial. Denied and pending first, then
 * approved, newest first in each. Still the latest the site sends (25).
 */
public final class ClaimsList extends JPanel
{
    private final List<JsonObject> claims = new ArrayList<>();
    private String filter = "all";

    /** Each event's tasks, so a claim can show its task's item picture. */
    private final java.util.Map<Long, JsonArray> tasks = new java.util.HashMap<>();

    /** Event names the site sent with the events, for claims from an older bot that doesn't name them. */
    private final java.util.Map<Long, String> names = new java.util.HashMap<>();
    /** Folded event boxes, the panel's own set, so a sync never reopens them. */
    private final java.util.Set<String> closed;
    /** Live and upcoming events; a claim from any other event goes in the folded Finished events box. */
    private final java.util.Set<Long> current = new java.util.HashSet<>();

    public ClaimsList(JsonArray all, long eventId, int cap) { this(all, new JsonArray(), eventId, cap, new java.util.HashSet<>()); }

    public ClaimsList(JsonArray all, JsonArray events, long eventId, int cap, java.util.Set<String> closed)
    {
        this.closed = closed;
        for (JsonElement e : events)
        {
            if (!e.isJsonObject()) { continue; } JsonObject ev = e.getAsJsonObject(); long id = Json.number(ev, "id", -1);
            tasks.put(id, Json.array(ev, "tasks")); names.put(id, Json.text(ev, "name"));
            Instant end = Json.time(Json.text(ev, "endsAt")); if (end == null || end.isAfter(Instant.now())) { current.add(id); }
        }
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        for (JsonElement value : all)
        {
            if (!value.isJsonObject()) { continue; } JsonObject claim = value.getAsJsonObject();
            if (eventId >= 0 && Json.number(claim, "eventId", -1) != eventId) { continue; }
            // One event's own list (the Event tab) never splits off a Finished box.
            if (eventId >= 0) { current.add(eventId); }
            if (claims.size() >= cap) { break; }
            claims.add(claim);
        }
        // Newest first (2026-12-09: "organized by event newest up top, oldest on low").
        claims.sort(Comparator.comparing((JsonObject c) -> { Instant at = Json.time(Json.text(c, "at")); return at == null ? Instant.EPOCH : at; }, Comparator.reverseOrder()));
        build();
    }

    static int order(String status) { return "denied".equals(status) || "rejected".equals(status) ? 0 : "approved".equals(status) ? 2 : 1; }
    private static boolean pending(String status) { return order(status) == 1; }

    private void build()
    {
        removeAll();
        if (claims.isEmpty()) { add(Ui.muted("No claims yet. Drops you file show up here with their status.", Ui.WIDTH)); revalidate(); repaint(); return; }
        long waiting = claims.stream().filter(c -> pending(Json.text(c, "status"))).count(), denied = claims.stream().filter(c -> order(Json.text(c, "status")) == 0).count();
        add(Ui.segs(Ui.seg("All " + claims.size(), "all".equals(filter), () -> { filter = "all"; build(); }),
            Ui.seg("Pending " + waiting, "pending".equals(filter), () -> { filter = "pending"; build(); }),
            Ui.seg("Denied " + denied, "denied".equals(filter), () -> { filter = "denied"; build(); })));
        // One foldable box per event, the event with the newest claim first; claims are already newest first.
        // The newest event opens the first time it shows, older ones start folded.
        java.util.Map<Long, List<JsonObject>> byEvent = new java.util.LinkedHashMap<>();
        for (JsonObject claim : claims)
        {
            String status = Json.text(claim, "status");
            if ("pending".equals(filter) && !pending(status) || "denied".equals(filter) && order(status) != 0) { continue; }
            byEvent.computeIfAbsent(Json.number(claim, "eventId", -1), k -> new ArrayList<>()).add(claim);
        }
        Instant now = Instant.now(); int shown = 0, group = 0;
        // Finished events go last, in one box that starts folded, each event folded inside it (CJ, 2026-12-30:
        // "my claims will get messy with all the events we have finished").
        long finished = byEvent.keySet().stream().filter(id -> !current.contains(id)).count();
        JPanel old = null;
        if (finished > 0)
        {
            if (byEvent.keySet().stream().anyMatch(current::contains) && closed.add("seen:claims:finished")) { closed.add("claims:finished"); }
        }
        List<java.util.Map.Entry<Long, List<JsonObject>>> ordered = new ArrayList<>(byEvent.entrySet());
        ordered.sort(Comparator.comparingInt((java.util.Map.Entry<Long, List<JsonObject>> e) -> current.contains(e.getKey()) ? 0 : 1));
        for (java.util.Map.Entry<Long, List<JsonObject>> entry : ordered)
        {
            long id = entry.getKey(); List<JsonObject> rows = entry.getValue();
            boolean done = !current.contains(id);
            if (done && old == null) { old = Ui.section(this, "claims:finished", "Finished events", Long.toString(finished), closed); }
            String key = "claims:event:" + id;
            if (closed.add("seen:" + key) && (group > 0 || done)) { closed.add(key); }
            group++;
            String name = Json.text(rows.get(0), "eventName"); if (name.isEmpty()) { name = names.getOrDefault(id, ""); } if (name.isEmpty()) { name = "Earlier event"; }
            JPanel body = Ui.section(done ? old : this, key, name, Integer.toString(rows.size()), closed);
            int n = 0;
            for (JsonObject claim : rows)
            {
                if (n++ > 0) { Ui.gap(body, 4); }
                body.add(card(claim, Json.text(claim, "status"), now, tasks.getOrDefault(id, new JsonArray()))); shown++;
            }
        }
        if (shown == 0) { add(Ui.muted("pending".equals(filter) ? "Nothing waiting for staff." : "No denied claims.", Ui.WIDTH)); }
        revalidate(); repaint();
    }

    /** One claim (design canvas, My claims): its item in a 38 px slot, the name, where it came from, a status tag and when. */
    private static JPanel card(JsonObject claim, String status, Instant now, JsonArray eventTasks)
    {
        JPanel card = new JPanel(new BorderLayout(8, 0)); card.setOpaque(true); card.setBackground(Ui.BOX_HEAD); card.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        String item = Json.text(claim, "item"), label = Json.text(claim, "label");
        int itemId = (int) Json.number(claim, "itemId", -1); if (itemId <= 0) { itemId = Pics.itemFor(eventTasks, item.isEmpty() ? label : item + " " + label); }
        // The item, else the skill the claim names ("A3 Crafting XP"), else the collection log dimmed: every card
        // keeps its box so the cards line up (2026-12-09: leaving it out "looks worse").
        Icon picture = itemId > 0 ? Pics.item(itemId, 32) : Pics.skillIn(item + " " + label, 25);
        if (picture == null) { picture = Pics.item(net.runelite.api.gameval.ItemID.COLLECTION_LOG, 28).dim(0.45f); }
        JPanel left = new JPanel(new BorderLayout()); left.setOpaque(false); left.add(Pics.slot(picture, 38, null), BorderLayout.NORTH); card.add(left, BorderLayout.WEST);
        JPanel words = Ui.column(); words.setOpaque(false); card.add(words, BorderLayout.CENTER);
        int width = Ui.BESIDE_ICON;
        JLabel what = new Ui.Wrap(item.isEmpty() ? label : item, width); what.setForeground(Color.WHITE); words.add(what);
        String source = item.isEmpty() || label.isEmpty() ? "" : label;
        if (claim.has("killCount") && !claim.get("killCount").isJsonNull()) { source = (source.isEmpty() ? "" : source + " \u00b7 ") + "KC " + String.format("%,d", Json.number(claim, "killCount", 0)); }
        if (!source.isEmpty()) { Ui.gap(words, 3); JLabel from = new Ui.Wrap(source, width); from.setForeground(Ui.MUTED); words.add(from); }
        Ui.Mark.Kind mark = Ui.markOf(status);
        String word = mark == Ui.Mark.Kind.DONE ? "Approved" : mark == Ui.Mark.Kind.DENIED ? "Denied" : "Pending";
        // The tag carries a symbol as well as a colour (tick, clock, cross), so status never rests on colour alone.
        JLabel tag = Ui.pill(word, mark == Ui.Mark.Kind.DONE ? Ui.DONE : mark == Ui.Mark.Kind.DENIED ? Ui.RED_TEXT : Ui.MUTED);
        tag.setIcon(new Ui.Mark(mark)); tag.setIconTextGap(4);
        Instant at = Json.time(Json.text(claim, "at"));
        JLabel when = new JLabel(at == null ? "" : Ui.ago(at, now)); when.setFont(FontManager.getRunescapeSmallFont()); when.setForeground(Ui.MUTED);
        // Tag and time side by side; the time gives way rather than wrapping out of sight.
        JPanel state = new JPanel(); state.setLayout(new BoxLayout(state, BoxLayout.X_AXIS)); state.setOpaque(false); state.setAlignmentX(Component.LEFT_ALIGNMENT);
        state.add(tag); state.add(Box.createHorizontalStrut(5)); state.add(when); state.add(Box.createHorizontalGlue());
        when.setMinimumSize(new Dimension(0, when.getPreferredSize().height));
        state.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(tag.getPreferredSize().height, when.getPreferredSize().height)));
        Ui.gap(words, 4); words.add(state);
        String reason = Json.text(claim, "reason");
        if (mark == Ui.Mark.Kind.DENIED && !reason.isEmpty()) { Ui.gap(words, 4); JLabel why = new Ui.Wrap(reason, width); why.setForeground(Ui.RED_TEXT); words.add(why); }
        card.getAccessibleContext().setAccessibleName((item.isEmpty() ? label : item) + ", " + word);
        return Ui.grows(card);
    }
}
