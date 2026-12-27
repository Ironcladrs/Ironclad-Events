package com.ironcladrs.events.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import javax.swing.*;

/**
 * My ranks in the My claims tab (user, 2026-12-27): the clan ranks the site says a member looks ready
 * for, and how close the next ones are, with a button to the site's My ranks page, which opens the
 * Discord ticket. The site decides everything shown here; the plugin only links to ironcladrs.com.
 */
public final class RanksCard extends JPanel
{
    static final String PAGE = "https://ironcladrs.com/my-status?show=ranks";

    public RanksCard(JsonObject summary)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setAlignmentX(LEFT_ALIGNMENT); setOpaque(false);
        int shown = 0;
        for (JsonElement value : Json.array(summary, "ranks"))
        {
            if (!value.isJsonObject() || shown >= 6) { continue; }
            JsonObject rank = value.getAsJsonObject();
            add(line(Json.text(rank, "role"), Json.text(rank, "state"), Json.number(rank, "pct", 0))); shown++;
        }
        if (shown == 0) { add(Ui.muted("Nothing to ask for yet. The site shows how close you are to each rank.", Ui.CARD_WIDTH)); }
        Ui.gap(this, 4);
        add(Ui.fit(Ui.primary(ready(summary) > 0 ? "Get my rank" : "See my ranks", () -> net.runelite.client.util.LinkBrowser.browse(PAGE))));
        add(Ui.muted("Opens My ranks on ironcladrs.com, where you can open a ticket in Discord.", Ui.CARD_WIDTH));
    }
    /** How many ranks the member looks ready for: the folded box's count. */
    public static int ready(JsonObject summary)
    {
        int n = 0;
        for (JsonElement value : Json.array(summary, "ranks")) { if (value.isJsonObject() && "ready".equals(Json.text(value.getAsJsonObject(), "state"))) { n++; } }
        return n;
    }
    static String words(String role, String state, long pct)
    {
        return Ui.plain(role) + ": " + ("ready".equals(state) ? "ready to ask for" : Math.max(0, Math.min(99, pct)) + "% there");
    }
    private static JLabel line(String role, String state, long pct)
    {
        JLabel label = Ui.text(words(role, state, pct), Ui.CARD_WIDTH);
        if ("ready".equals(state)) { label.setForeground(Ui.GOOD); }
        return label;
    }
}
