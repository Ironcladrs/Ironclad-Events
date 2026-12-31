package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;

/**
 * The Board box's inside for a bingo event whose boards the site sends (Proposal notes 5 and 6): a board
 * picker for floors, a Board / List switch, then the grid with the picked tile under it, or the full
 * searchable list. What is picked lives in `memory`, the panel's own map, so a sync keeps it.
 */
final class BoardView extends JPanel
{
    private final JsonObject event; private final List<JsonObject> boards = new ArrayList<>();
    private final JsonArray tasks; private final ItemManager items; private final Map<String, String> memory; private final String key;

    BoardView(JsonObject event, JsonArray boards, JsonArray tasks, ItemManager items, Map<String, String> memory, String key)
    {
        this.event = event; this.tasks = tasks; this.items = items; this.memory = memory; this.key = key;
        for (JsonElement b : boards) { if (b.isJsonObject() && Json.number(b.getAsJsonObject(), "cols", 0) > 0) { this.boards.add(b.getAsJsonObject()); } }
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(LEFT_ALIGNMENT);
        build();
    }

    /** Whether the site sent a board this view can draw. */
    static boolean drawable(JsonArray boards, JsonArray tasks)
    {
        for (JsonElement t : tasks) { if (t.isJsonObject() && t.getAsJsonObject().has("cell") && t.getAsJsonObject().has("board")) { return boards.size() > 0; } }
        return false;
    }

    private void build()
    {
        removeAll();
        JsonObject board = chosenBoard();
        if (boards.size() > 1)
        {
            JComboBox<String> pick = new JComboBox<>(boards.stream().map(b -> Ui.plain(Json.text(b, "label") + " - " + Json.text(b, "name"))).toArray(String[]::new));
            pick.setSelectedIndex(boards.indexOf(board)); pick.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26)); pick.setAlignmentX(LEFT_ALIGNMENT);
            pick.getAccessibleContext().setAccessibleName("Choose a board");
            pick.addActionListener(e -> { memory.put(key + "board", Long.toString(Json.number(boards.get(pick.getSelectedIndex()), "id", -1))); memory.remove(key + "pick"); build(); });
            add(pick); Ui.gap(this, 6);
        }
        boolean list = "list".equals(memory.get(key + "view"));
        add(Ui.segs(Ui.seg("Board", !list, () -> { memory.put(key + "view", "grid"); build(); }), Ui.seg("List", list, () -> { memory.put(key + "view", "list"); build(); })));
        Ui.gap(this, Ui.ROW_GAP);
        List<JsonObject> onBoard = new ArrayList<>(); JsonArray boardTasks = new JsonArray();
        long id = Json.number(board, "id", -1);
        for (JsonElement t : tasks) { if (t.isJsonObject() && Json.number(t.getAsJsonObject(), "board", -2) == id) { onBoard.add(t.getAsJsonObject()); boardTasks.add(t); } }
        if (list) { add(new TaskList(boardTasks, items, memory, key)); }
        else
        {
            int remembered = parse(memory.get(key + "pick"));
            JPanel detail = Ui.column(); detail.setOpaque(false);
            BoardGrid[] grid = new BoardGrid[1];
            JPanel zoom = Ui.column(); zoom.setOpaque(false);
            grid[0] = new BoardGrid(board, onBoard, items, remembered, cell -> {
                memory.put(key + "pick", Integer.toString(cell)); detail(detail, grid[0]);
                if (grid[0].mode == BoardGrid.Mode.MAP) { zoom(zoom, grid[0], board, onBoard, detail); }
            });
            // Search the board without switching to List (2026-12-09): non-matching tiles fade and the first match is picked.
            JTextField search = new JTextField(memory.getOrDefault(key + "q", ""));
            search.setToolTipText("Search by tile, item or what counts");
            JLabel found = Ui.muted("", Ui.WIDTH);
            Runnable apply = () -> {
                String q = Json.norm(search.getText()); memory.put(key + "q", search.getText());
                if (q.isEmpty()) { grid[0].matches(null); found.setVisible(false); revalidate(); return; }
                Set<Integer> cells = new LinkedHashSet<>();
                for (BoardGrid.Tile t : grid[0].tiles())
                {
                    String hay = Json.norm(Json.text(t.task, "label") + " " + Json.text(t.task, "accepts") + " " + Json.text(t.task, "search") + " " + Json.text(t.task, "group"));
                    if (hay.contains(q)) { cells.add(t.cell); }
                }
                grid[0].matches(cells);
                found.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + (cells.isEmpty() ? "No tile matches \"" + Ui.html(search.getText().trim()) + "\"" : cells.size() + " of " + grid[0].count() + " match") + "</body></html>");
                found.setVisible(true);
                if (!cells.isEmpty() && !cells.contains(grid[0].picked()))
                {
                    int first = cells.iterator().next(); grid[0].pick(first); memory.put(key + "pick", Integer.toString(first)); detail(detail, grid[0]);
                    if (grid[0].mode == BoardGrid.Mode.MAP) { zoom(zoom, grid[0], board, onBoard, detail); }
                }
                revalidate(); repaint();
            };
            search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener()
            {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { apply.run(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { apply.run(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { apply.run(); }
            });
            add(Ui.searchBox(search, "Search tiles")); Ui.gap(this, 4); add(found); found.setVisible(false); Ui.gap(this, 4);
            add(grid[0]); Ui.gap(this, 6);
            if (grid[0].mode == BoardGrid.Mode.MAP) { add(zoom); zoom(zoom, grid[0], board, onBoard, detail); }
            add(Ui.muted(caption(grid[0]), Ui.WIDTH)); Ui.gap(this, 4);
            add(detail); detail(detail, grid[0]);
            if (!search.getText().isEmpty()) { apply.run(); }
        }
        Ui.gap(this, 6); Ui.textLink(this, "Open board on site", Json.text(event, "url"));
        revalidate(); repaint();
    }

    /**
     * Under a map (Big boards page): an 8 x 8 window of pictures around the pick, framed in gold on the map.
     * Picking in the window picks on the map too; clicking the map moves the window.
     */
    private void zoom(JPanel zoom, BoardGrid map, JsonObject board, List<JsonObject> onBoard, JPanel detail)
    {
        zoom.removeAll();
        int at = Math.max(0, map.picked()), n = Math.min(BoardGrid.WINDOW, Math.min(map.cols, map.rows));
        int r0 = BoardGrid.windowStart(at / map.cols, map.rows), c0 = BoardGrid.windowStart(at % map.cols, map.cols);
        map.frame(r0, c0, n);
        JsonObject window = new JsonObject(); window.addProperty("cols", n); window.addProperty("rows", n);
        List<JsonObject> inside = new ArrayList<>();
        for (JsonObject t : onBoard)
        {
            int cell = (int) Json.number(t, "cell", -1), r = cell / map.cols - r0, c = cell % map.cols - c0;
            if (cell < 0 || r < 0 || r >= n || c < 0 || c >= n) { continue; }
            JsonObject copy = t.deepCopy(); copy.addProperty("cell", r * n + c); inside.add(copy);
        }
        int local = (at / map.cols - r0) * n + (at % map.cols - c0);
        BoardGrid window8 = new BoardGrid(window, inside, items, local, cell -> {
            int global = (r0 + cell / n) * map.cols + c0 + cell % n;
            memory.put(key + "pick", Integer.toString(global)); map.pick(global); detail(detail, map);
        }, 22);
        zoom.add(Ui.muted("Zoomed in on " + column(c0) + (r0 + 1) + " to " + column(c0 + n - 1) + (r0 + n) + " (the gold frame). Click the map to move it.", Ui.WIDTH));
        Ui.gap(zoom, 4);
        JPanel centre = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0)); centre.setOpaque(false); centre.add(window8); zoom.add(Ui.fit(centre));
        Ui.gap(zoom, 6);
        zoom.revalidate(); zoom.repaint();
    }
    /** Spreadsheet-style column letters: A to Z. */
    static String column(int c) { return c < 26 ? String.valueOf((char) ('A' + c)) : Integer.toString(c + 1); }

    private JsonObject chosenBoard()
    {
        long wanted = parse(memory.get(key + "board"));
        for (JsonObject b : boards) { if (Json.number(b, "id", -1) == wanted) { return b; } }
        return boards.get(0);
    }
    private static int parse(String s) { try { return s == null ? -1 : Integer.parseInt(s); } catch (NumberFormatException ex) { return -1; } }

    static String caption(BoardGrid grid)
    {
        switch (grid.mode)
        {
            case BIG: return "Pick a tile to see what counts.";
            case SMALL: return grid.cols + " x " + grid.rows + " board: smaller pictures so it fits.";
            default: return grid.size + " px squares. Green is done, white is your pick.";
        }
    }

    /** The picked tile: its picture, name, Done or Not done yet, what counts and a link to it. */
    private void detail(JPanel detail, BoardGrid grid)
    {
        detail.removeAll();
        BoardGrid.Tile t = grid.tile(grid.picked());
        if (t != null)
        {
            JPanel card = new JPanel(new BorderLayout(8, 0)); card.setOpaque(true); card.setBackground(Ui.BOX_HEAD);
            card.setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 6));
            JPanel slot = new JPanel(new BorderLayout()); slot.setOpaque(false);
            slot.add(Pics.slot(t.itemId > 0 ? Pics.item(t.itemId, 34) : null, 38, null), BorderLayout.NORTH);
            card.add(slot, BorderLayout.WEST);
            JPanel words = Ui.column(); words.setOpaque(false);
            words.add(Ui.bold(Json.text(t.task, "label"), Ui.BESIDE_ICON - 10));
            JLabel state = new JLabel(t.done ? "Done" : "Not done yet"); state.setFont(FontManager.getRunescapeSmallFont()); state.setForeground(t.done ? Ui.DONE : Ui.MUTED);
            state.setIcon(t.done ? new Ui.Mark(Ui.Mark.Kind.DONE) : null); state.setIconTextGap(4); words.add(state);
            String progress = Json.text(t.task, "progressText");
            if (!progress.isEmpty() && !t.done) { words.add(Ui.muted(progress, Ui.BESIDE_ICON - 10)); }
            String accepts = Json.text(t.task, "accepts");
            // A tile done for good drops what counts for it (user, 2026-12-31: finished tiles felt cluttered).
            if (!accepts.isEmpty() && !Json.flag(t.task, "finished")) { words.add(Ui.muted("Counts: " + accepts, Ui.BESIDE_ICON - 10)); }
            String url = Json.text(t.task, "url");
            if (Ui.allowedLink(url)) { words.add(Ui.textLink("Open tile on site", () -> net.runelite.client.util.LinkBrowser.browse(url))); }
            card.add(words, BorderLayout.CENTER);
            detail.add(Ui.fit(card));
        }
        detail.revalidate(); detail.repaint(); revalidate(); repaint();
    }
}
