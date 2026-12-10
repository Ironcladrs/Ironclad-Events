package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.ui.TeamList;
import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import org.junit.Test;
import static org.junit.Assert.*;

/** The My team tab (2026-12-02): a big team is searchable and folds shut; counts only for captains. */
public class TeamListTest
{
    private static void texts(Container at, List<String> out)
    {
        for (Component c : at.getComponents())
        {
            if (!c.isVisible()) { continue; }
            if (c instanceof JLabel && ((JLabel) c).getText() != null) { out.add(((JLabel) c).getText().replaceAll("<[^>]*>", "")); }
            if (c instanceof AbstractButton) { out.add(((AbstractButton) c).getAccessibleContext().getAccessibleName()); }
            if (c instanceof Container) { texts((Container) c, out); }
        }
    }
    private static String shown(TeamList list) { List<String> out = new ArrayList<>(); texts(list, out); return String.join(" | ", out); }
    private static JsonObject event(boolean leads, int size)
    {
        JsonArray members = new JsonArray();
        members.add(Json.obj("rsn", "Big Cap", "role", "captain", "you", false, "approved", 7));
        members.add(Json.obj("rsn", "Second", "role", "co-captain", "you", false, "approved", 2));
        for (int i = 0; i < size - 3; i++) { members.add(Json.obj("rsn", "Mate " + i, "you", false, "approved", 0)); }
        members.add(Json.obj("rsn", "Me Myself", "you", true, "approved", 3));
        if (!leads) { for (JsonElement m : members) { m.getAsJsonObject().remove("approved"); } }
        JsonObject team = Json.obj("id", 4, "name", "Red Dragons", "rank", 2, "of", 5, "scoreText", "40 pts", "size", size, "leads", leads);
        team.add("members", members);
        JsonObject ev = Json.obj("id", 9, "name", "Bingo", "type", "bingo");
        ev.add("team", team);
        JsonArray links = new JsonArray(); links.add(Json.obj("label", "My team", "url", "https://ironcladrs.com/events/9/workspace/teams")); ev.add("links", links);
        return ev;
    }

    @Test public void aLargeTeamIsSearchable()
    {
        // The redesign (Proposal note 10): the first 10, then Show all; search always covers the whole team.
        TeamList list = new TeamList(event(false, 60), "", new HashSet<>());
        assertEquals(10, list.shown());
        list.type("mate 1");
        assertEquals("Mate 1, Mate 10..19", 11, list.shown());
        assertTrue(shown(list), shown(list).contains("11 of 60 match"));
        list.type("nobody here");
        assertEquals(0, list.shown()); assertTrue(shown(list).contains("No teammate matches &quot;nobody here&quot;"));
        list.type("");
        assertEquals(10, list.shown());
    }

    @Test public void theSearchSurvivesARedraw()
    {
        TeamList list = new TeamList(event(false, 10), "cap", new HashSet<>());
        assertEquals(1, list.shown()); assertEquals("cap", list.query());
    }

    @Test public void theTeammatesSectionFoldsShutAndStaysShut()
    {
        Set<String> closed = new HashSet<>(Collections.singleton("team:9"));
        String text = shown(new TeamList(event(false, 10), "", closed));
        assertTrue(text.contains("Teammates")); assertFalse(text.contains("Mate 0"));
    }

    @Test public void membersSeeNamesAndRolesButNoCounts()
    {
        String text = shown(new TeamList(event(false, 5), "", new HashSet<>()));
        for (String expected : new String[]{"Red Dragons", "#2 | of 5", "40 | pts", "members", "Open team page", "Big Cap", "Captain", "Second", "Co-captain", "Me Myself (you)"})
        { assertTrue(expected + " in: " + text, text.contains(expected)); }
        assertFalse(text.contains("Only captains see it")); assertFalse(text.contains("| 7 |"));
    }

    @Test public void captainsAlsoSeeApprovedCounts()
    {
        String text = shown(new TeamList(event(true, 5), "", new HashSet<>()));
        assertTrue(text, text.contains("Only captains see it")); assertTrue(text, text.contains("Big Cap | Captain | 7"));
    }

    @Test public void noTeamSaysSo()
    {
        String text = shown(new TeamList(Json.obj("id", 9, "name", "Solo"), "", new HashSet<>()));
        assertTrue(text, text.contains("No team to show"));
    }

    @Test public void aCappedRosterPointsToTheTeamPage()
    {
        JsonObject ev = event(false, 10); Json.object(ev, "team").addProperty("size", 400);
        assertTrue(shown(new TeamList(ev, "", new HashSet<>())).contains("Showing 10 of 400"));
    }
}
