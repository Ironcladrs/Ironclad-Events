package com.ironcladrs.events.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.ironcladrs.events.api.dto.Json;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.*;

/**
 * The Bounties tab (CJ, 2026-12-27: "a bounties tab up top"), the side-panel copy of the site's bounty
 * board: each wanted poster with its reward, sponsor, timeframe and how it pays, and the member's own hunt
 * (screenshots, password, kills counted so far). The site decides everything shown; joining and sending
 * screenshots happen on ironcladrs.com, so the plugin only links there.
 */
public final class BountyList extends JPanel
{
    static final String BOARD = "https://ironcladrs.com/bounties";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH).withZone(ZoneId.systemDefault());

    public BountyList(JsonArray bounties, Instant now) { this(bounties, now, "", java.util.Collections.emptyMap()); }
    /** {@code blocked}: why the plugin can't send kill counts right now, shown on each boss hunt; empty when it can. */
    public BountyList(JsonArray bounties, Instant now, String blocked) { this(bounties, now, blocked, java.util.Collections.emptyMap()); }
    /** {@code live}: the game's kill counts this session by metric, so a kill shows at once, before the site confirms it. */
    public BountyList(JsonArray bounties, Instant now, String blocked, java.util.Map<String, Long> live)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setAlignmentX(LEFT_ALIGNMENT); setOpaque(false);
        add(Ui.muted("Wanted posters from your clanmates. Every bounty is paid into the clan bank before it opens.", Ui.WIDTH));
        int shown = 0;
        // Your own hunts first, then the rest in the site's order.
        for (int pass = 0; pass < 2; pass++)
        {
            for (JsonElement value : bounties)
            {
                if (!value.isJsonObject() || shown >= 20) { continue; }
                JsonObject bounty = value.getAsJsonObject();
                if (hunting(bounty) != (pass == 0)) { continue; }
                Ui.gap(this, Ui.BETWEEN_BOXES); add(poster(bounty, now, blocked, live)); shown++;
            }
        }
        if (shown == 0)
        {
            Ui.gap(this, Ui.BETWEEN_BOXES);
            JPanel empty = Ui.card(); add(empty);
            empty.add(Ui.bold("No open bounties right now", Ui.CARD_WIDTH));
            empty.add(Ui.muted("New ones are posted on the bounty board and in Discord.", Ui.CARD_WIDTH));
        }
        Ui.gap(this, Ui.BETWEEN_BOXES);
        Ui.link(this, "Open the bounty board", BOARD);
    }
    /** How many bounties the member is hunting: the tab's count. */
    public static int hunting(JsonArray bounties)
    {
        int n = 0;
        for (JsonElement value : bounties) { if (value.isJsonObject() && hunting(value.getAsJsonObject())) { n++; } }
        return n;
    }
    static boolean hunting(JsonObject bounty) { return bounty.has("me") && bounty.get("me").isJsonObject(); }

    private static JPanel poster(JsonObject bounty, Instant now, String blocked, java.util.Map<String, Long> live)
    {
        JPanel card = Ui.card();
        String state = Json.text(bounty, "state");
        card.add(Ui.line(Ui.pill("Wanted", Ui.GOLD), Ui.pill(stateWord(state), "open".equals(state) ? Ui.DONE : Ui.MUTED)));
        Ui.gap(card, 4);
        card.add(Ui.bold(Json.text(bounty, "title"), Ui.CARD_WIDTH));
        // The staff's own description (CJ, 2027-01-01), kept short here; the site shows all of it.
        String about = Json.text(bounty, "description").replaceAll("\\s+", " ").trim();
        if (!about.isEmpty()) { card.add(Ui.text(about.length() > 240 ? about.substring(0, 239) + "…" : about, Ui.CARD_WIDTH)); }
        String limits = Json.text(bounty, "limitations");
        if (!limits.isEmpty()) { card.add(Ui.muted(limits, Ui.CARD_WIDTH)); }
        Ui.gap(card, 4);
        JLabel reward = Ui.bold("Bounty: " + reward(bounty), Ui.CARD_WIDTH); reward.setForeground(Ui.GOLD); card.add(reward);
        String sponsor = Json.text(bounty, "sponsor");
        if (!sponsor.isEmpty()) { card.add(Ui.text("Sponsor " + sponsor, Ui.CARD_WIDTH)); }
        card.add(Ui.muted(timeframe(bounty, now), Ui.CARD_WIDTH));
        card.add(Ui.muted(pays(Json.text(bounty, "pays")) + ". " + hunters(Json.number(bounty, "hunters", 0)), Ui.CARD_WIDTH));
        if (hunting(bounty)) { hunt(card, bounty, blocked, live.get(Json.text(bounty, "metric"))); }
        String url = Json.text(bounty, "url");
        Ui.gap(card, 6);
        if (Ui.allowedLink(url))
        {
            String label = hunting(bounty) ? (Json.text(bounty, "metric").isEmpty() ? "Send a screenshot" : "See on the site") : "open".equals(state) ? "Join on the site" : "See on the site";
            card.add(Ui.fit(Ui.button(label, () -> net.runelite.client.util.LinkBrowser.browse(url))));
        }
        return Ui.fit(card);
    }
    /** The member's own hunt: both screenshots, the password, and the kills counted so far. */
    private static void hunt(JPanel card, JsonObject bounty, String blocked, Long game)
    {
        JsonObject me = Json.object(bounty, "me");
        Ui.gap(card, 6);
        JLabel title = Ui.bold("Your hunt", Ui.CARD_WIDTH); card.add(title);
        // A boss bounty takes no screenshots (CJ, 2026-12-28): its kills are the proof, and the goal finishes it.
        boolean counted = !Json.text(bounty, "metric").isEmpty();
        if (counted && "approved".equals(Json.text(me, "final"))) { JLabel done = Ui.text("Finished: you reached the goal. Staff pay out.", Ui.CARD_WIDTH); done.setForeground(Ui.GOOD); card.add(done); }
        // A drop bounty can skip the start screenshot (CJ, 2027-01-01).
        if (!counted)
        {
            if (!"final".equals(Json.text(bounty, "pictures"))) { card.add(step("Initial screenshot", Json.text(me, "initial"))); }
            card.add(step("Final screenshot", Json.text(me, "final")));
        }
        long target = Json.number(bounty, "target", 0);
        JsonObject kills = Json.object(me, "kills");
        if (kills.has("count"))
        {
            // A bounty with a boss but no goal still shows its count (a "most by the deadline" race, say).
            long waiting = waiting(kills, game), count = Json.number(kills, "count", 0) + waiting;
            String from = "plugin".equals(Json.text(kills, "source")) ? "our plugin" : "Wise Old Man";
            String amount = target > 0 ? String.format(Locale.ENGLISH, "%,d of %,d", count, target) : String.format(Locale.ENGLISH, "%,d", count);
            card.add(Ui.text("Counted so far: " + amount + " (" + from + ")", Ui.CARD_WIDTH));
            // Kills since the site's last reading show at once (CJ, 2026-12-29: "live update the unofficial progress").
            if (waiting > 0) { card.add(Ui.muted(String.format(Locale.ENGLISH, "%,d of these are new: the site confirms them within 5 minutes.", waiting), Ui.CARD_WIDTH)); }
            if (target > 0) { card.add(Ui.fit(Ui.track(Math.min(1.0, (double) count / target), Ui.GOOD))); }
        }
        else if (!Json.text(bounty, "metric").isEmpty())
        {
            // Say what to expect instead of nothing (CJ, 2026-12-27: "it's not tracking").
            card.add(Ui.muted("No screenshots needed: kills count from when you joined. With Live event progress on, the plugin sends them every 5 minutes.", Ui.CARD_WIDTH));
        }
        // Why the plugin isn't counting, in the place a member looks (CJ, 2026-12-27: 120 kills and no plugin count).
        if (!blocked.isEmpty() && !Json.text(bounty, "metric").isEmpty()) { JLabel why = Ui.text(blocked, Ui.CARD_WIDTH); why.setForeground(Ui.WAITING); card.add(why); }
        // The plugin sends a drop of the hunted item itself, with no password (CJ, 2027-01-01); a screenshot sent by hand needs one.
        boolean sendsDrops = Json.number(bounty, "huntItem", 0) > 0;
        if (!counted && sendsDrops) { card.add(Ui.muted("Your drops of this item are sent for you while Event tile drops is on. No password needed.", Ui.CARD_WIDTH)); }
        String password = Json.text(bounty, "password");
        if (!counted && !password.isEmpty())
        { card.add(Ui.muted((sendsDrops ? "For a screenshot you send yourself, type " : "Type ") + password + " in your chat box before each screenshot.", Ui.CARD_WIDTH)); }
    }
    /** Kills this session beyond the game count the site last read; 0 when the site's reading is as new, or unknown. */
    public static long waiting(JsonObject kills, Long game)
    {
        if (game == null || !kills.has("total")) { return 0; }
        return Math.max(0, game - Json.number(kills, "total", 0));
    }
    private static JPanel step(String name, String status)
    {
        String word = status.isEmpty() || "none".equals(status) ? "Not sent" : "pending".equals(status) ? "Waiting for staff" : Character.toUpperCase(status.charAt(0)) + status.substring(1);
        Color colour = "approved".equals(status) ? Ui.GOOD : "denied".equals(status) ? Ui.BAD : "pending".equals(status) ? Ui.WAITING : Ui.MUTED;
        JPanel row = Ui.row(name, word, false);
        ((JLabel) row.getComponent(1)).setForeground(colour);
        return row;
    }
    static String stateWord(String state)
    {
        switch (state)
        {
            case "soon": return "Soon";
            case "ended": return "Ended";
            case "claimed": return "Claimed";
            case "closed": return "Closed";
            default: return "Open";
        }
    }
    static String pays(String pays)
    {
        return "split".equals(pays) ? "Split among everyone who finishes" : "most".equals(pays) ? "Most by the deadline" : "First to finish";
    }
    static String hunters(long n) { return n == 0 ? "No hunters yet" : n == 1 ? "1 hunter" : n + " hunters"; }
    /**
     * A bounty paid in items (CJ, 2026-12-27: bonds, because their price moves) reads "1 x Old school bond
     * (about 9.2M GP)": the gp is the item's value on the day it opened, as the clan bank records it.
     */
    public static String reward(JsonObject bounty)
    {
        String gp = gp(Json.number(bounty, "reward", 0));
        JsonObject item = Json.object(bounty, "rewardItem");
        String name = Json.text(item, "name");
        if (name.isEmpty()) { return gp; }
        return String.format(Locale.ENGLISH, "%,d", Math.max(1, Json.number(item, "count", 1))) + " x " + name + " (about " + gp + ")";
    }
    /** "1,000 GP", "50M GP", "1.5B GP": the site's short form. */
    public static String gp(long amount)
    {
        if (amount >= 1_000_000_000L) { return trim(amount / 1e9) + "B GP"; }
        if (amount >= 1_000_000L) { return trim(amount / 1e6) + "M GP"; }
        return String.format(Locale.ENGLISH, "%,d GP", amount);
    }
    private static String trim(double value)
    {
        String text = String.format(Locale.ENGLISH, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }
    public static String timeframe(JsonObject bounty, Instant now)
    {
        Instant opens = Json.time(Json.text(bounty, "opensAt")), ends = Json.time(Json.text(bounty, "endsAt"));
        if (opens != null && now.isBefore(opens)) { return "Opens " + WHEN.format(opens) + " (in " + Ui.span(Duration.between(now, opens).toMinutes()) + ")"; }
        if (ends == null) { return "Open until someone claims it"; }
        if (!now.isBefore(ends)) { return "Ended " + WHEN.format(ends); }
        return "Until " + WHEN.format(ends) + " (" + Ui.span(Duration.between(now, ends).toMinutes()) + " left)";
    }
}
