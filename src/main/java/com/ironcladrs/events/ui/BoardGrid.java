package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.*;
import net.runelite.client.game.ItemManager;

/**
 * One bingo board drawn as a single component (Proposal notes 5 and 13; Big boards page): up to 5
 * columns get 38 px item pictures, dimmed with a green edge and a tick when done; up to 13 columns get
 * smaller pictures (at least 14 px); wider boards become a map of squares, green done and grey open.
 * Shaped boards leave their empty cells empty. The picked tile has a white outline. Drawing it as one
 * component, not one per tile, keeps a 26 x 26 board as cheap as a 5 x 5. Arrow keys move the pick.
 */
final class BoardGrid extends JPanel
{
    /** The box's inside width, sidebar minus panel and box padding (Proposal note 5). */
    static final int INSIDE = 197;
    enum Mode { BIG, SMALL, MAP }

    static final class Tile
    {
        final JsonObject task; final int cell; final boolean done; final int itemId;
        Tile(JsonObject task, int cell)
        {
            this.task = task; this.cell = cell; this.done = Json.flag(task, "done");
            JsonArray ids = Json.array(task, "itemIds");
            int id = ids.size() > 0 && ids.get(0).isJsonPrimitive() ? safeInt(ids.get(0)) : -1;
            this.itemId = id > 0 && id < 100000 ? id : -1;
        }
        private static int safeInt(JsonElement e) { try { return e.getAsInt(); } catch (RuntimeException ex) { return -1; } }
    }

    final int cols, rows, size, gap; final Mode mode;
    private final Tile[] byCell;
    private final List<Tile> tiles = new ArrayList<>();
    private final Map<Integer, Pics.Pic> pictures = new HashMap<>();
    private final IntConsumer picked;
    private int pick = -1;

    BoardGrid(JsonObject board, List<JsonObject> tasks, ItemManager items, int pick, IntConsumer picked) { this(board, tasks, items, pick, picked, 0); }

    /** `fixed` > 0 draws pictures at that size with 1 px gaps whatever the width: the zoom window under a map. */
    BoardGrid(JsonObject board, List<JsonObject> tasks, ItemManager items, int pick, IntConsumer picked, int fixed)
    {
        this.picked = picked; setOpaque(false); setLayout(null);
        cols = (int) Math.max(1, Math.min(26, Json.number(board, "cols", 1)));
        rows = (int) Math.max(1, Math.min(26, Json.number(board, "rows", 1)));
        mode = fixed > 0 ? Mode.SMALL : modeFor(cols);
        size = fixed > 0 ? fixed : sizeFor(mode, cols); gap = fixed > 0 ? 1 : gapFor(mode, cols, size);
        byCell = new Tile[cols * rows];
        for (JsonObject task : tasks)
        {
            int cell = (int) Json.number(task, "cell", -1);
            if (cell < 0 || cell >= byCell.length || byCell[cell] != null) { continue; }
            Tile tile = new Tile(task, cell); byCell[cell] = tile; tiles.add(tile);
            if (mode != Mode.MAP && tile.itemId > 0 && !pictures.containsKey(tile.itemId)) { pictures.put(tile.itemId, Pics.item(tile.itemId, mode == Mode.BIG ? size - 4 : size - 2)); }
        }
        this.pick = pick >= 0 && pick < byCell.length && byCell[pick] != null ? pick : firstOpen();
        Dimension d = new Dimension(cols * size + (cols - 1) * gap, rows * size + (rows - 1) * gap);
        setPreferredSize(d); setMinimumSize(d); setMaximumSize(new Dimension(Integer.MAX_VALUE, d.height)); setAlignmentX(LEFT_ALIGNMENT);
        setFocusable(true); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); ToolTipManager.sharedInstance().registerComponent(this);
        addMouseListener(new MouseAdapter()
        {
            @Override public void mousePressed(MouseEvent e) { int cell = cellAt(e.getX(), e.getY()); if (cell >= 0) { requestFocusInWindow(); choose(cell); } }
        });
        addKeyListener(new KeyAdapter()
        {
            @Override public void keyPressed(KeyEvent e)
            {
                int dx = e.getKeyCode() == KeyEvent.VK_LEFT ? -1 : e.getKeyCode() == KeyEvent.VK_RIGHT ? 1 : 0;
                int dy = e.getKeyCode() == KeyEvent.VK_UP ? -1 : e.getKeyCode() == KeyEvent.VK_DOWN ? 1 : 0;
                if (dx == 0 && dy == 0) { return; }
                int at = BoardGrid.this.pick < 0 ? 0 : BoardGrid.this.pick;
                for (int c = at % cols + dx, r = at / cols + dy; c >= 0 && c < cols && r >= 0 && r < rows; c += dx, r += dy)
                { if (byCell[r * cols + c] != null) { choose(r * cols + c); break; } }
                e.consume();
            }
        });
        addFocusListener(new FocusAdapter() { @Override public void focusGained(FocusEvent e) { repaint(); } @Override public void focusLost(FocusEvent e) { repaint(); } });
        describe();
    }

    static Mode modeFor(int cols) { return cols <= 5 ? Mode.BIG : cols <= 13 ? Mode.SMALL : Mode.MAP; }
    /** Tile size in px: 38 up to 5 columns, then as big as fits with 2 px gaps (at least 14), then map squares with 1 px gaps. */
    static int sizeFor(Mode mode, int cols)
    {
        if (mode == Mode.BIG) { return 38; }
        if (mode == Mode.SMALL) { return Math.max(14, Math.min(30, (INSIDE - (cols - 1) * gapFor(mode, cols, 0)) / cols)); }
        return Math.max(2, (INSIDE - (cols - 1)) / cols);
    }

    /** 1 px between 38 px pictures, 2 px between small ones up to 10 columns, then 1 px; map squares under 4 px touch. */
    static int gapFor(Mode mode, int cols, int size) { return mode == Mode.BIG ? 1 : mode == Mode.SMALL ? (cols <= 10 ? 2 : 1) : size >= 4 || size == 0 ? 1 : 0; }

    /** The zoom window's first row and column and its size, framed in gold on a map; -1 for none. */
    private int frameRow = -1, frameCol = -1, frameSize;
    static final int WINDOW = 8;
    void frame(int row, int col, int n) { frameRow = row; frameCol = col; frameSize = n; repaint(); }
    /** Top-left of an 8 x 8 window around a cell, kept on the board: three rows and columns before it where there is room. */
    static int windowStart(int at, int length) { return Math.max(0, Math.min(length - Math.min(WINDOW, length), at - 3)); }
    /** Move the pick from outside (the zoom window). */
    void pick(int cell) { if (tile(cell) != null) { pick = cell; describe(); repaint(); } }

    /** Cells that match the board's search, or null when nothing is typed: the rest are faded. */
    private Set<Integer> matches;
    void matches(Set<Integer> cells) { matches = cells; repaint(); }
    /** Every tile, for searching. */
    List<Tile> tiles() { return tiles; }

    int picked() { return pick; }
    Tile tile(int cell) { return cell >= 0 && cell < byCell.length ? byCell[cell] : null; }
    int count() { return tiles.size(); }
    int done() { int n = 0; for (Tile t : tiles) { if (t.done) { n++; } } return n; }

    private int firstOpen()
    {
        for (Tile t : tiles) { if (!t.done) { return t.cell; } }
        return tiles.isEmpty() ? -1 : tiles.get(0).cell;
    }
    private void choose(int cell) { pick = cell; describe(); repaint(); picked.accept(cell); }
    private void describe()
    {
        Tile t = tile(pick);
        getAccessibleContext().setAccessibleName("Board, " + cols + " by " + rows + (t == null ? "" : ". Picked: " + Json.text(t.task, "label") + (t.done ? ", done" : ", not done")) + ". Arrow keys move.");
    }
    private int cellAt(int x, int y)
    {
        int step = size + gap, c = x / step, r = y / step;
        if (c < 0 || c >= cols || r < 0 || r >= rows || x % step >= size || y % step >= size) { return -1; }
        int cell = r * cols + c; return byCell[cell] == null ? -1 : cell;
    }
    @Override public String getToolTipText(MouseEvent e)
    {
        Tile t = tile(cellAt(e.getX(), e.getY()));
        return t == null ? null : Ui.plain(Json.text(t.task, "label")) + (t.done ? " (done)" : "");
    }

    @Override protected void paintComponent(Graphics g)
    {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int step = size + gap;
        for (int cell = 0; cell < byCell.length; cell++)
        {
            Tile t = byCell[cell]; if (t == null) { continue; }
            int x = (cell % cols) * step, y = (cell / cols) * step;
            // On a map the pick is a white square (Big boards page); green is done.
            if (mode == Mode.MAP) { g2.setColor(cell == pick ? Color.WHITE : t.done ? Ui.DONE : new Color(74, 74, 74)); g2.fillRect(x, y, size, size); fade(g2, cell, x, y); continue; }
            g2.setColor(Ui.BOX_HEAD); g2.fillRect(x, y, size, size);
            Pics.Pic picture = pictures.get(t.itemId);
            if (picture != null)
            {
                Composite before = g2.getComposite();
                if (t.done) { g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f)); }
                picture.paintIcon(this, g2, x + (size - picture.getIconWidth()) / 2, y + (size - picture.getIconHeight()) / 2); g2.setComposite(before);
            }
            g2.setColor(t.done ? Ui.DONE : Ui.FILL); g2.setStroke(new BasicStroke(t.done && mode == Mode.BIG ? 2f : 1f));
            if (t.done && mode == Mode.BIG) { g2.drawRect(x + 1, y + 1, size - 2, size - 2); } else { g2.drawRect(x, y, size - 1, size - 1); }
            if (t.done && mode == Mode.BIG) { new Ui.Mark(Ui.Mark.Kind.DONE).paintIcon(this, g2, x + size - 12, y + size - 12); }
            fade(g2, cell, x, y);
        }
        Tile p = tile(pick);
        if (p != null && (mode != Mode.MAP || isFocusOwner()))
        {
            int x = (p.cell % cols) * step, y = (p.cell / cols) * step;
            g2.setColor(isFocusOwner() ? Ui.GOLD : Color.WHITE); g2.setStroke(new BasicStroke(mode == Mode.MAP && size < 4 ? 1f : 2f));
            g2.drawRect(x - (size < 4 ? 1 : 0), y - (size < 4 ? 1 : 0), size + (size < 4 ? 1 : -1), size + (size < 4 ? 1 : -1));
        }
        if (frameRow >= 0)
        {
            g2.setColor(Ui.GOLD); g2.setStroke(new BasicStroke(1f));
            // One pixel outside the window where there is room, never off the map's edge.
            int x = Math.max(0, frameCol * step - 1), y = Math.max(0, frameRow * step - 1);
            int x2 = Math.min(getWidth() - 1, (frameCol + frameSize) * step - gap), y2 = Math.min(getHeight() - 1, (frameRow + frameSize) * step - gap);
            g2.drawRect(x, y, x2 - x, y2 - y);
        }
        g2.dispose();
    }

    /** A tile the search doesn't match sits under a dark veil, so the matches stand out. */
    private void fade(Graphics2D g2, int cell, int x, int y)
    {
        if (matches == null || matches.contains(cell)) { return; }
        g2.setColor(new Color(35, 35, 35, 190)); g2.fillRect(x, y, size, size);
    }

    /** For tests: draw offscreen. */
    BufferedImage snapshot()
    {
        Dimension d = getPreferredSize(); setSize(d);
        BufferedImage image = new BufferedImage(Math.max(1, d.width), Math.max(1, d.height), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics(); paint(g); g.dispose(); return image;
    }
}
