package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.progress.LiveTotals;
import com.ironcladrs.events.ui.EventCard;
import com.ironcladrs.events.ui.IroncladPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.JLabel;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/** Live progress counts from the site's start as XP lands (2026-12-02), without waiting for the upload. */
public class LiveProgressTest
{
    private static void texts(Container at, List<String> out)
    {
        for (Component c : at.getComponents())
        {
            if (!c.isVisible()) { continue; }
            if (c instanceof JLabel && ((JLabel) c).getText() != null && !((JLabel) c).getText().isEmpty()) { out.add(((JLabel) c).getText().replaceAll("<[^>]*>", "")); }
            if (c instanceof Container) { texts((Container) c, out); }
        }
    }
    private static String shown(EventCard card) { List<String> out = new ArrayList<>(); texts(card, out); return String.join(" | ", out); }
    private static EventCard card(JsonObject... rows)
    {
        JsonObject ev = Json.obj("id", 9, "name", "Skill week", "type", "mania", "state", "live", "view", Json.obj("version", 1, "mode", "standard"));
        JsonArray progress = new JsonArray(); for (JsonObject row : rows) { progress.add(row); } ev.add("progress", progress);
        return new EventCard(ev, new JsonArray(), null, mock(IroncladPanel.Actions.class), null, false, new HashSet<>());
    }
    private static JsonObject magic()
    {
        return Json.obj("label", "magic", "metric", "magic", "kind", "xp", "start", 10000, "reported", 12000, "confirmed", 10000, "confirmedText", "10000", "provisionalText", "2000");
    }

    @Test public void countsLiveFromTheStart()
    {
        EventCard card = card(magic());
        assertTrue(shown(card), shown(card).contains("magic | 12,000 | 2,000 of it waiting for Wise Old Man"));
        Map<String, Long> totals = new HashMap<>(); totals.put("magic", 23500L);
        card.live(totals);
        assertTrue(shown(card), shown(card).contains("magic | 13,500 | 3,500 of it waiting for Wise Old Man"));
        totals.put("magic", 25000L); card.live(totals);
        assertTrue(shown(card), shown(card).contains("magic | 15,000"));
    }

    @Test public void nothingWaitingOnceWiseOldManHasCaughtUp()
    {
        EventCard card = card(Json.obj("label", "vorkath", "metric", "vorkath", "kind", "kc", "start", 100, "reported", 105, "confirmed", 105, "confirmedText", "105", "provisionalText", ""));
        Map<String, Long> totals = new HashMap<>(); totals.put("vorkath", 205L); card.live(totals);
        String text = shown(card); assertTrue(text, text.contains("vorkath | 105")); assertFalse(text, text.contains("waiting"));
    }

    @Test public void anOlderSiteOrNoStartKeepsTheSiteFigures()
    {
        EventCard card = card(Json.obj("label", "magic", "confirmedText", "10000", "provisionalText", "2000"),
            Json.obj("label", "zulrah", "metric", "zulrah", "kind", "kc", "confirmedText", "baseline unavailable", "provisionalText", ""));
        Map<String, Long> totals = new HashMap<>(); totals.put("magic", 99999L); totals.put("zulrah", 50L); card.live(totals);
        String text = shown(card);
        assertTrue(text, text.contains("magic | 10,000 | + 2,000 waiting for Wise Old Man")); assertTrue(text, text.contains("zulrah | baseline unavailable"));
    }

    @Test public void metricNamesMatchTheSite()
    {
        assertEquals("runecrafting", LiveTotals.metric("RUNECRAFT"));
        assertEquals("woodcutting", LiveTotals.metric("WOODCUTTING"));
        assertEquals("the_gauntlet", LiveTotals.metric("Crystalline Hunllef"));
        assertEquals("the_corrupted_gauntlet", LiveTotals.metric("Corrupted Hunllef"));
        assertEquals("tombs_of_amascut_expert", LiveTotals.metric("Tombs of Amascut: Expert Mode"));
        assertEquals("kree'arra", LiveTotals.metric("Kree'Arra"));
        assertEquals("clue_scrolls_hard", LiveTotals.metric("clue scroll (hard)"));
    }
}
