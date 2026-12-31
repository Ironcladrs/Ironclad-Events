package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.ui.TaskList;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Tasks arrive interleaved across categories; the panel shows each category once, in first-seen order. */
public class TaskListTest
{
    @Test public void tasksAreGroupedUnderOneHeadingPerCategory()
    {
        JsonArray tasks = new JsonArray();
        String[][] rows = {{"Killcount", "Kraken"}, {"PvM drops", "Trident"}, {"Killcount", "Zalcano"}, {"Hiscore goals", "Runecrafting"}, {"PvM drops", "Thrownaxe"}};
        for (String[] row : rows) { tasks.add(Json.obj("category", row[0], "label", row[1])); }
        List<String> order = new ArrayList<>();
        for (JsonObject task : TaskList.byCategory(tasks)) { order.add(Json.text(task, "category") + ":" + Json.text(task, "label")); }
        assertEquals(Arrays.asList("Killcount:Kraken", "Killcount:Zalcano", "PvM drops:Trident", "PvM drops:Thrownaxe", "Hiscore goals:Runecrafting"), order);
    }

    /** Visible through every parent up to the list? */
    private static boolean shown(java.awt.Component c, java.awt.Component root) { for (; c != null && c != root; c = c.getParent()) { if (!c.isVisible()) { return false; } } return true; }
    private static List<String> visibleTitles(java.awt.Container root, java.awt.Container at, Set<String> titles)
    {
        List<String> out = new ArrayList<>();
        for (java.awt.Component c : at.getComponents())
        {
            if (c instanceof javax.swing.JLabel) { String t = ((javax.swing.JLabel) c).getText(); for (String title : titles) { if (t != null && t.contains(title) && shown(c, root)) { out.add(title); } } }
            if (c instanceof java.awt.Container) { out.addAll(visibleTitles(root, (java.awt.Container) c, titles)); }
        }
        return out;
    }
    private static javax.swing.JTextField box(java.awt.Container at)
    {
        for (java.awt.Component c : at.getComponents())
        { if (c instanceof javax.swing.JTextField) { return (javax.swing.JTextField) c; } if (c instanceof java.awt.Container) { javax.swing.JTextField f = box((java.awt.Container) c); if (f != null) { return f; } } }
        return null;
    }

    /** User, 2026-11-27: "search tasks by bosses, drop, activity". The server's search words count too. */
    @Test public void searchFindsTasksByBossItemOrActivity()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("id", "a", "category", "Boss drops", "label", "Fangs", "search", "tanzanite fang · magic fang · Zulrah · Boss drops"));
        tasks.add(Json.obj("id", "b", "category", "Boss KC", "label", "Vorkath KC", "search", "Vorkath · Boss KC"));
        tasks.add(Json.obj("id", "c", "category", "Skilling", "label", "Agility laps", "search", "Rooftop courses · Skill training"));
        TaskList list = new TaskList(tasks, null);
        Set<String> titles = new HashSet<>(Arrays.asList("Fangs", "Vorkath KC", "Agility laps"));
        javax.swing.JTextField search = box(list);
        search.setText("zulrah"); assertEquals(Arrays.asList("Fangs"), visibleTitles(list, list, titles));
        search.setText("magic fang"); assertEquals(Arrays.asList("Fangs"), visibleTitles(list, list, titles));
        search.setText("rooftop"); assertEquals(Arrays.asList("Agility laps"), visibleTitles(list, list, titles));
        search.setText(""); assertEquals(3, visibleTitles(list, list, titles).size());
    }

    /** Owner, 2026-12-20: done tasks sit below the open ones under each heading. */
    @Test public void doneTasksComeAfterOpenOnesInsideEachHeading()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("category", "Boss", "label", "Kraken", "done", true));
        tasks.add(Json.obj("category", "Skill", "label", "Agility", "done", true));
        tasks.add(Json.obj("category", "Boss", "label", "Zulrah"));
        tasks.add(Json.obj("category", "Boss", "label", "Vorkath", "done", true));
        tasks.add(Json.obj("category", "Boss", "label", "Hydra"));
        tasks.add(Json.obj("category", "Skill", "label", "Mining"));
        List<String> order = new ArrayList<>();
        for (JsonObject task : TaskList.byCategory(tasks)) { order.add(Json.text(task, "label")); }
        assertEquals(Arrays.asList("Zulrah", "Hydra", "Kraken", "Vorkath", "Mining", "Agility"), order);
    }

    private static javax.swing.JButton button(java.awt.Container at, String text)
    {
        for (java.awt.Component c : at.getComponents())
        {
            if (c instanceof javax.swing.JButton && ((javax.swing.JButton) c).getText().contains(text)) { return (javax.swing.JButton) c; }
            if (c instanceof java.awt.Container) { javax.swing.JButton b = button((java.awt.Container) c, text); if (b != null) { return b; } }
        }
        return null;
    }

    /** Owner, 2026-12-20: a switch that hides done tasks, kept in the panel's memory so a sync keeps it. */
    @Test public void hideDoneTakesDoneTasksOutAndSurvivesARebuild()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("category", "Boss", "label", "Kraken", "done", true));
        tasks.add(Json.obj("category", "Boss", "label", "Zulrah"));
        Set<String> titles = new HashSet<>(Arrays.asList("Kraken", "Zulrah"));
        Map<String, String> memory = new HashMap<>();
        TaskList list = new TaskList(tasks, null, memory, "e1:");
        assertEquals(2, visibleTitles(list, list, titles).size());
        button(list, "Hide done (1)").doClick();
        assertEquals(Arrays.asList("Zulrah"), visibleTitles(list, list, titles));
        box(list).setText("kraken"); assertTrue(visibleTitles(list, list, titles).isEmpty());
        TaskList again = new TaskList(tasks, null, memory, "e1:");
        assertEquals(Arrays.asList("Zulrah"), visibleTitles(again, again, titles));
        button(again, "Show done (1)").doClick();
        assertEquals(2, visibleTitles(again, again, titles).size());
        assertNull("another event keeps its own choice", button(new TaskList(tasks, null, memory, "e2:"), "Show done"));
    }

    /** No done tasks: no switch. */
    @Test public void noSwitchWhenNothingIsDone()
    {
        JsonArray tasks = new JsonArray(); tasks.add(Json.obj("category", "Boss", "label", "Zulrah"));
        TaskList list = new TaskList(tasks, null);
        javax.swing.JButton b = button(list, "done"); assertTrue(b == null || !b.isVisible());
    }

    /** User, 2026-12-31: on Advent "it felt cluttered". Once a task is finished for good, done tasks start hidden and lose their Counts line. */
    @Test public void finishedTasksStartHiddenWithoutTheirCountsLine()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("category", "Day 1", "label", "Kraken", "done", true, "finished", true, "accepts", "Trident of the seas"));
        tasks.add(Json.obj("category", "Day 2", "label", "Zulrah", "accepts", "Tanzanite fang"));
        Set<String> titles = new HashSet<>(Arrays.asList("Kraken", "Zulrah", "Trident of the seas", "Tanzanite fang"));
        Map<String, String> memory = new HashMap<>();
        TaskList list = new TaskList(tasks, null, memory, "e1:");
        assertEquals(Arrays.asList("Zulrah", "Tanzanite fang"), visibleTitles(list, list, titles));
        button(list, "Show done (1)").doClick();
        assertEquals(Arrays.asList("Kraken", "Zulrah", "Tanzanite fang"), visibleTitles(list, list, titles));
        TaskList again = new TaskList(tasks, null, memory, "e1:");
        assertEquals("the member's choice to show them survives a sync", 3, visibleTitles(again, again, titles).size());
    }

    /** A Domination tile your team holds is done but can be lost: it stays in view with what counts. */
    @Test public void heldTasksStayInViewWithTheirCounts()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("category", "Kingdom", "label", "Kraken", "done", true, "accepts", "Trident of the seas"));
        tasks.add(Json.obj("category", "Kingdom", "label", "Zulrah"));
        Set<String> titles = new HashSet<>(Arrays.asList("Kraken", "Zulrah", "Trident of the seas"));
        TaskList list = new TaskList(tasks, null, new HashMap<>(), "e1:");
        assertEquals(Arrays.asList("Zulrah", "Kraken", "Trident of the seas"), visibleTitles(list, list, titles));
    }
}
