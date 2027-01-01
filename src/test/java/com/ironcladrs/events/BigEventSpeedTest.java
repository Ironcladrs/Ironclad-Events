/*
 * BSD 2-Clause License. See LICENSE.
 */
package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.loot.LootMatcher;
import com.ironcladrs.events.ui.TaskList;
import java.awt.*;
import java.time.Instant;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Two Domination events slowed the owner's game (CJ, 2027-01-01: "its also just slowing my computer down").
 * A drop is matched against lists normalised once per sync, and long lists only draw the rows that show.
 */
public class BigEventSpeedTest
{
    static JsonArray domEvents(String prefix)
    {
        JsonArray events = new JsonArray();
        for (int e = 0; e < 2; e++)
        {
            JsonArray names = new JsonArray(); for (int i = 0; i < 2500; i++) { names.add(prefix + " item " + e + "-" + i); }
            events.add(Json.obj("id", e, "state", "live", "startsAt", "2020-01-01T00:00:00Z", "endsAt", "2099-01-01T00:00:00Z",
                "match", Json.obj("mode", "list", "names", names, "itemIds", new JsonArray(), "sources", new JsonArray())));
        }
        return events;
    }
    static JsonArray drop(String name) { JsonArray items = new JsonArray(); items.add(Json.obj("id", 1, "name", name, "quantity", 1, "priceEach", 0)); return items; }

    @Test public void aDropIsMatchedWithoutNormalisingEveryNameAgain()
    {
        JsonArray events = domEvents("Ancient"); Instant now = Instant.now();
        long start = System.nanoTime(); assertFalse(LootMatcher.matches(events, -1, "Goblin", drop("Bones"), now)); long first = System.nanoTime() - start;
        start = System.nanoTime();
        for (int i = 0; i < 200; i++) { assertFalse(LootMatcher.matches(events, -1, "Goblin", drop("Bones"), now)); }
        long later = (System.nanoTime() - start) / 200;
        System.out.println("Loot match over 5,000 names: first " + first / 1000 + " us, then " + later / 1000 + " us");
        assertTrue("later drops reuse the normalised lists", later * 5 < first);
        assertTrue("a listed item still matches, in any case", LootMatcher.matches(events, -1, "Goblin", drop("ANCIENT ITEM 1-42"), now));
        // A new sync is a new array: its lists are read afresh, never the old ones.
        JsonArray next = domEvents("Dragon");
        assertTrue(LootMatcher.matches(next, -1, "Goblin", drop("Dragon item 0-7"), now));
        assertFalse(LootMatcher.matches(next, -1, "Goblin", drop("Ancient item 0-7"), now));
    }

    static int labels(Component c) { int n = c instanceof JLabel ? 1 : 0; if (c instanceof Container) { for (Component k : ((Container) c).getComponents()) { n += labels(k); } } return n; }

    @Test public void aLongTaskListDrawsOnlyTheRowsThatShow() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            JsonArray tasks = new JsonArray();
            for (int i = 0; i < 75; i++) { tasks.add(Json.obj("id", "t:" + i, "label", "Territory " + i, "category", "Other objectives", "accepts", "A, B, C, D", "progressText", "your team 0 of 5")); }
            TaskList list = new TaskList(tasks, null);
            int shut = labels(list);
            assertTrue("hidden rows are not built (" + shut + " labels)", shut < 75);
            for (Component c : list.getComponents()) { if (c instanceof JButton && ((JButton) c).getText().contains("Show all")) { ((JButton) c).doClick(); } }
            assertTrue("Show all builds the rest", labels(list) > 75 * 2);
        });
    }
}
