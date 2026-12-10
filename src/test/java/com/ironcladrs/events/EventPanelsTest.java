package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.ui.EventCard;
import com.ironcladrs.events.ui.IroncladPanel;
import com.ironcladrs.events.ui.TaskList;
import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/** Domination's close calls and regions, Battleship Bingo's enemy fleet, and group headings (2026-11-27). */
public class EventPanelsTest
{
    private static void texts(Container at, List<String> out)
    {
        for (Component c : at.getComponents())
        {
            if (c instanceof JLabel && ((JLabel) c).getText() != null) { out.add(((JLabel) c).getText().replaceAll("<[^>]*>", "")); }
            if (c instanceof AbstractButton && ((AbstractButton) c).getText() != null) { out.add(((AbstractButton) c).getText()); }
            if (c instanceof Container) { texts((Container) c, out); }
        }
    }
    private static String shown(JsonObject event)
    {
        EventCard card = new EventCard(event, new JsonArray(), null, mock(IroncladPanel.Actions.class), null, false, new HashSet<>());
        List<String> out = new ArrayList<>(); texts(card, out); return String.join(" | ", out);
    }
    private static JsonObject event(String type)
    {
        return Json.obj("id", 9, "name", "Test", "type", type, "state", "live", "view", Json.obj("version", 1, "mode", "standard", "message", ""));
    }

    @Test public void dominationShowsCloseCallsAndRegions()
    {
        JsonObject ev = event("dom");
        JsonArray close = new JsonArray(); close.add(Json.obj("name", "Vorkath", "kind", "reach", "text", "2 behind Red Dragons", "accepts", "Draconic visage, Vorkath's head from Vorkath")); close.add(Json.obj("name", "Zulrah", "kind", "risk", "text", "Your lead over Blue Moons is 1"));
        JsonArray areas = new JsonArray(); areas.add(Json.obj("name", "Kandarin", "status", "theirs", "text", "Held by Red Dragons")); areas.add(Json.obj("name", "Asgarnia", "status", "yours", "text", "Held by your team"));
        ev.add("closeCalls", close); ev.add("areas", areas);
        String text = shown(ev);
        for (String expected : new String[]{"Close calls", "In reach", "Vorkath", "2 behind Red Dragons", "Counts: Draconic visage, Vorkath's head from Vorkath", "At risk", "Kingdoms", "1 of 2 held", "Theirs", "Kandarin", "Yours"})
        { assertTrue(expected + " in: " + text, text.contains(expected)); }
        assertFalse(text.contains("Enemy fleet"));
    }

    /** Each kingdom folds open to its territories (user, 2026-12-09: "small drop down menus for territories"). */
    @Test public void dominationKingdomsFoldOpenToTheirTerritories()
    {
        JsonObject ev = event("dom");
        JsonArray territories = new JsonArray();
        territories.add(Json.obj("name", "Barrows", "status", "theirs", "mine", 8, "best", 9, "holder", "Skill Issue"));
        territories.add(Json.obj("name", "Nightmare", "status", "yours", "mine", 3, "best", 1, "holder", "your team"));
        territories.add(Json.obj("name", "Vorkath", "status", "contested", "mine", 2, "best", 2, "holder", ""));
        JsonObject kingdom = Json.obj("name", "Morytania", "status", "theirs", "text", "Held by Rune Raiders; your team has 2 of 7"); kingdom.add("territories", territories);
        JsonArray areas = new JsonArray(); areas.add(kingdom); ev.add("areas", areas);
        java.util.Set<String> closed = new java.util.HashSet<>();
        EventCard shut = new EventCard(ev, new JsonArray(), null, null, null, false, closed);
        assertFalse("Shut until opened", visible(shut).contains("Barrows"));
        assertTrue(visible(shut).contains("Morytania"));
        closed.add("open:e" + Json.number(ev, "id", -1) + ":kingdom:Morytania");
        String open = visible(new EventCard(ev, new JsonArray(), null, null, null, false, closed));
        for (String expected : new String[]{"Barrows", "8 / 9", "Skill Issue leads by 1", "Nightmare", "3 / 1", "Yours by 2", "Vorkath", "Tied, so nobody holds it"})
        { assertTrue(expected + " in: " + open, open.contains(expected)); }
    }
    /** The text of every label and button that would be on screen (hidden parents left out). */
    private static String visible(java.awt.Component c)
    {
        if (!c.isVisible()) { return ""; }
        StringBuilder out = new StringBuilder();
        if (c instanceof javax.swing.JLabel) { out.append(((javax.swing.JLabel) c).getText()).append(" | "); }
        if (c instanceof javax.swing.AbstractButton) { out.append(((javax.swing.AbstractButton) c).getText()).append(" | "); }
        if (c instanceof java.awt.Container) { for (java.awt.Component child : ((java.awt.Container) c).getComponents()) { out.append(visible(child)); } }
        return out.toString();
    }

    @Test public void battleshipShowsTheEnemyFleetAsItSinks()
    {
        JsonObject ev = event("battleship");
        JsonArray ships = new JsonArray(); ships.add(Json.obj("label", "Carrier", "length", 5, "sunk", false)); ships.add(Json.obj("label", "Destroyer", "length", 2, "sunk", true));
        JsonArray buoys = new JsonArray(); buoys.add(Json.obj("label", "Recon", "found", 1, "total", 2));
        JsonObject fleet = Json.obj("enemyName", "Pirates", "shots", Json.obj("hits", 3, "misses", 4), "yourFleet", Json.obj("afloat", 2, "total", 2));
        fleet.add("ships", ships); fleet.add("buoys", buoys); ev.add("fleet", fleet);
        String text = shown(ev);
        for (String expected : new String[]{"Enemy fleet", "Pirates", "1 of 2 sunk", "Afloat", "Carrier (5)", "Sunk", "Destroyer (2)", "Buoys found", "Recon", "1 of 2", "3 hit, 4 miss", "2 of 2 afloat"})
        { assertTrue(expected + " in: " + text, text.contains(expected)); }
        assertFalse(text.contains("Kingdoms"));
    }

    @Test public void tasksUseTheSitesGroupForHeadings()
    {
        assertEquals("Kandarin", TaskList.heading(Json.obj("group", "Kandarin", "category", "Bosses")));
        assertEquals("Bosses", TaskList.heading(Json.obj("category", "Bosses")));
    }

    @Test public void eachTaskSaysWhatCounts()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("id", "a", "label", "Fangs", "group", "Kandarin", "accepts", "Tanzanite fang, Magic fang from Zulrah", "progressText", "your team 0, leader 1"));
        tasks.add(Json.obj("id", "b", "label", "Bones", "group", "Kandarin", "accepts", ""));
        List<String> out = new ArrayList<>(); texts(new TaskList(tasks, null), out); String text = String.join(" | ", out);
        assertTrue(text, text.contains("Counts: Tanzanite fang, Magic fang from Zulrah"));
        assertEquals("no empty Counts line", 1, out.stream().filter(t -> t.startsWith("Counts:")).count());
    }
}
