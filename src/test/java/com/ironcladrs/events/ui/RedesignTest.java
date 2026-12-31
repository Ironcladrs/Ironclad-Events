package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.Component;
import java.awt.Container;
import java.util.*;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.mock;

/** The 2026-12 sidebar redesign's new parts (Proposal note 17, step 1). */
public class RedesignTest
{
    private static List<JsonObject> tiles(int n, int... skip)
    {
        Set<Integer> gone = new HashSet<>(); for (int s : skip) { gone.add(s); }
        List<JsonObject> out = new ArrayList<>(); int cell = 0;
        for (int i = 0; out.size() < n; i++) { if (gone.contains(i)) { continue; } out.add(Json.obj("id", i, "label", "Tile " + i, "board", 1, "cell", i, "done", i % 2 == 0)); }
        return out;
    }

    @Test public void theBoardDrawsAtItsSize()
    {
        assertEquals(BoardGrid.Mode.BIG, BoardGrid.modeFor(5)); assertEquals(38, BoardGrid.sizeFor(BoardGrid.Mode.BIG, 5));
        assertEquals(BoardGrid.Mode.SMALL, BoardGrid.modeFor(8)); assertTrue(BoardGrid.sizeFor(BoardGrid.Mode.SMALL, 8) >= 20);
        assertEquals("13 columns still get pictures of at least 14 px", BoardGrid.Mode.SMALL, BoardGrid.modeFor(13)); assertTrue(BoardGrid.sizeFor(BoardGrid.Mode.SMALL, 13) >= 14);
        assertEquals(BoardGrid.Mode.MAP, BoardGrid.modeFor(20));
        for (int cols : new int[]{5, 8, 13, 20, 26})
        {
            BoardGrid grid = new BoardGrid(Json.obj("cols", cols, "rows", cols), tiles(cols * cols), null, -1, c -> {});
            assertTrue(cols + " columns fit the box", grid.getPreferredSize().width <= BoardGrid.INSIDE);
            assertNotNull(grid.snapshot());
        }
    }

    @Test public void aShapedBoardKeepsItsEmptyCellsAndPicksTheFirstOpenTile()
    {
        BoardGrid grid = new BoardGrid(Json.obj("cols", 3, "rows", 3), tiles(5, 0, 2, 6, 8), null, -1, c -> {});
        assertEquals(5, grid.count()); assertNull(grid.tile(0)); assertNotNull(grid.tile(1));
        assertFalse("starts on an open tile", grid.tile(grid.picked()).done);
        BoardGrid remembered = new BoardGrid(Json.obj("cols", 3, "rows", 3), tiles(5, 0, 2, 6, 8), null, 4, c -> {});
        assertEquals("a pick kept across syncs", 4, remembered.picked());
    }

    @Test public void onlyABoardTheSiteSentIsDrawn()
    {
        JsonArray plain = new JsonArray(); plain.add(Json.obj("id", "a", "label", "A"));
        JsonArray placed = new JsonArray(); placed.add(Json.obj("id", "a", "label", "A", "board", 1, "cell", 0));
        JsonArray boards = new JsonArray(); boards.add(Json.obj("id", 1, "cols", 5, "rows", 5));
        assertFalse(BoardView.drawable(boards, plain)); assertFalse(BoardView.drawable(new JsonArray(), placed)); assertTrue(BoardView.drawable(boards, placed));
    }

    private static List<Component> all(Container root, List<Component> out)
    { for (Component c : root.getComponents()) { out.add(c); if (c instanceof Container) { all((Container) c, out); } } return out; }
    private static long visibleRows(TaskList list)
    { return all(list, new ArrayList<>()).stream().filter(c -> c instanceof JLabel && ((JLabel) c).getText() != null && ((JLabel) c).getText().contains("Task ") && c.getParent().isVisible() && c.getParent().getParent().isVisible() && c.isVisible()).count(); }

    @Test public void aLongTaskListStartsWithTwelveAndSearchCoversAll()
    {
        JsonArray tasks = new JsonArray(); for (int i = 0; i < 30; i++) { tasks.add(Json.obj("id", i, "label", "Task " + i)); }
        TaskList list = new TaskList(tasks, null);
        assertEquals(12, visibleRows(list));
        JTextField search = (JTextField) all(list, new ArrayList<>()).stream().filter(c -> c instanceof JTextField).findFirst().get();
        search.setText("task 2"); assertEquals("Task 2, Task 20..29", 11, visibleRows(list));
        search.setText("");
        JButton more = (JButton) all(list, new ArrayList<>()).stream().filter(c -> c instanceof JButton && ((JButton) c).getText().contains("Show all 30")).findFirst().get();
        more.doClick(); assertEquals(30, visibleRows(list));
    }

    @Test public void claimsAreGroupedByEventNewestFirst()
    {
        JsonArray claims = new JsonArray();
        claims.add(Json.obj("eventId", 1, "eventName", "Summer Bingo", "label", "Old", "status", "approved", "at", "2026-08-01 10:00:00"));
        claims.add(Json.obj("eventId", 2, "eventName", "Winter Bingo", "label", "Older win", "status", "denied", "at", "2026-12-08 10:00:00"));
        claims.add(Json.obj("eventId", 2, "eventName", "Winter Bingo", "label", "Newest", "status", "approved", "at", "2026-12-09 10:00:00"));
        Set<String> closed = new HashSet<>();
        JsonArray events = new JsonArray(); events.add(Json.obj("id", 2, "name", "Winter Bingo", "endsAt", "2099-01-01T00:00:00Z"));
        ClaimsList list = new ClaimsList(claims, events, -1, 25, closed);
        List<String> text = new ArrayList<>();
        for (Component c : all(list, new ArrayList<>())) { if (c instanceof JLabel && ((JLabel) c).getText() != null) { text.add(((JLabel) c).getText().replaceAll("<[^>]+>", "")); } }
        String joined = String.join(" | ", text);
        assertTrue(joined, joined.indexOf("Winter Bingo") < joined.indexOf("Summer Bingo"));
        assertTrue(joined, joined.indexOf("Newest") < joined.indexOf("Older win"));
        assertFalse("The newest event starts open", closed.contains("claims:event:2"));
        assertTrue("Older events start folded", closed.contains("claims:event:1"));
        // CJ, 2026-12-30: finished events in one folded box at the bottom.
        assertTrue(joined, joined.indexOf("Finished events") > joined.indexOf("Winter Bingo") && joined.indexOf("Finished events") < joined.indexOf("Summer Bingo"));
        assertTrue("The finished box starts folded", closed.contains("claims:finished"));
    }

    @Test public void theBoardCanBeSearchedWithoutTheList()
    {
        JsonArray tasks = new JsonArray(); for (JsonObject t : tiles(25)) { tasks.add(t); }
        tasks.get(17).getAsJsonObject().addProperty("label", "Zulrah uniques"); tasks.get(17).getAsJsonObject().addProperty("accepts", "Tanzanite fang");
        JsonArray boards = new JsonArray(); boards.add(Json.obj("id", 1, "label", "A", "name", "Main", "cols", 5, "rows", 5));
        Map<String, String> memory = new HashMap<>();
        BoardView view = new BoardView(Json.obj("id", 3, "url", "https://ironcladrs.com/events/3"), boards, tasks, null, memory, "e3:");
        JTextField search = (JTextField) all(view, new ArrayList<>()).stream().filter(c -> c instanceof JTextField).findFirst().get();
        search.setText("tanzanite");
        assertEquals("The first match is picked", "17", memory.get("e3:pick"));
        assertEquals("tanzanite", memory.get("e3:q"));
    }

    @Test public void bankCountsGoIntoTheirOwnPrecheckRow()
    {
        JsonArray owed = new JsonArray();
        owed.add(Json.obj("id", 1, "label", "Bank count", "kind", "bank"));
        owed.add(Json.obj("id", 2, "label", "Laps", "kind", "picture"));
        PrecheckList list = new PrecheckList(4, owed, mock(com.ironcladrs.events.ui.IroncladPanel.Actions.class), true, PrecheckList.Bank.READY);
        assertFalse(list.countsReady());
        Map<String, JsonObject> cards = new HashMap<>();
        cards.put("other", Json.obj("eventId", 9, "precheckId", 1, "counts", Json.obj("526", 3)));
        list.bank(cards); assertFalse("another event's counts stay out", list.countsReady());
        cards.put("mine", Json.obj("eventId", 4, "precheckId", 1, "counts", Json.obj("526", 3), "names", Json.obj("526", "Bones")));
        list.bank(cards); assertTrue(list.countsReady());
        assertEquals(1, all(list, new ArrayList<>()).stream().filter(c -> c instanceof BankSendCard).count());
        list.bank(Collections.emptyMap()); assertFalse("Not now clears them", list.countsReady());
    }

    @Test public void theStandingsSayHowFarBehindYouAre()
    {
        JsonArray s = new JsonArray();
        s.add(Json.obj("name", "Team Forge", "scoreText", "16 tiles")); s.add(Json.obj("name", "Team Anvil", "scoreText", "14 tiles", "mine", true));
        assertEquals("2 tiles behind Team Forge", EventCard.behind(s));
        JsonArray first = new JsonArray(); first.add(Json.obj("name", "Us", "scoreText", "16", "mine", true));
        assertEquals("", EventCard.behind(first));
    }

    @Test public void stepsAndClaimsBorrowTheirTasksPicture()
    {
        JsonArray tasks = new JsonArray();
        tasks.add(Json.obj("label", "Zulrah", "itemIds", ids(12922)));
        tasks.add(Json.obj("label", "Zulrah uniques", "itemIds", ids(12934)));
        tasks.add(Json.obj("label", "Barrows", "itemIds", new JsonArray()));
        assertEquals("The longest name wins", 12934, Pics.itemFor(tasks, "Zulrah uniques: 1/3"));
        assertEquals(12922, Pics.itemFor(tasks, "B12 Zulrah"));
        assertEquals("A task without an item gives none", -1, Pics.itemFor(tasks, "Barrows line"));
        assertEquals(-1, Pics.itemFor(tasks, ""));
    }

    @Test public void skillNamesFindTheirIcons()
    {
        assertEquals(net.runelite.api.Skill.RUNECRAFT, Pics.skillOf("runecrafting"));
        assertEquals(net.runelite.api.Skill.FISHING, Pics.skillOf("Fishing XP"));
        assertNull(Pics.skillOf("tempoross")); assertNull(Pics.skillOf("Pyramid"));
    }

    @Test public void theZoomWindowStaysOnTheBoard()
    {
        assertEquals(0, BoardGrid.windowStart(0, 20)); assertEquals(7, BoardGrid.windowStart(10, 20));
        assertEquals("Last 8 columns", 12, BoardGrid.windowStart(19, 20)); assertEquals("Smaller than the window", 0, BoardGrid.windowStart(4, 6));
        assertEquals("A", BoardView.column(0)); assertEquals("H", BoardView.column(7));
    }

    private static JsonArray ids(int id) { JsonArray a = new JsonArray(); a.add(id); return a; }
    @Test public void longCountsAreCutToThree()
    {
        assertEquals("Twisted bow, Elder maul, Kodai insignia and 2 more", TaskList.shortCounts("Twisted bow, Elder maul, Kodai insignia, Dragon claws, Ancestral hat"));
        assertEquals("Tanzanite fang, Magic fang", TaskList.shortCounts("Tanzanite fang, Magic fang"));
        assertNotNull(Pics.skillIn("Rewards Guardian", 20)); assertNotNull(Pics.skillIn("Giants Foundry Collection Log", 20)); assertNull(Pics.skillIn("Some other check", 20));
    }
    @Test public void claimTimesInSqlitesFormRead()
    {
        assertEquals(java.time.Instant.parse("2026-12-09T21:00:00Z"), Json.time("2026-12-09 21:00:00"));
        assertEquals(java.time.Instant.parse("2026-12-09T21:00:00Z"), Json.time("2026-12-09T21:00:00Z"));
        assertNull(Json.time("")); assertNull(Json.time("yesterday"));
    }
    @Test public void olderClaimsSayDaysOrADate()
    {
        java.time.Instant now = java.time.Instant.parse("2026-12-09T21:00:00Z");
        assertEquals("3 h ago", Ui.ago(now.minusSeconds(3 * 3600), now));
        assertEquals("Yesterday", Ui.ago(now.minusSeconds(30 * 3600), now));
        assertEquals("7 days ago", Ui.ago(now.minusSeconds(7 * 86400 + 600), now));
        assertTrue(Ui.ago(now.minusSeconds(130L * 86400), now).matches("\\d{1,2} [A-Z][a-z]{2}"));
    }
}
