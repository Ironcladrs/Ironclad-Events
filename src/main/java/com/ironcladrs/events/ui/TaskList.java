package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import net.runelite.client.ui.FontManager;
import javax.swing.event.*;
import net.runelite.client.game.ItemManager;

/**
 * The task list (Proposal note 6): a search box, then each task as one row with its item picture, its
 * name and Done or Open on the right, grouped under the site's headings. It starts with the first 12
 * and "Show all N"; search always covers every task. Under each heading open tasks come first and done
 * ones after them (2026-12-20), and "Hide done" takes the done ones out of the list and the search; that
 * choice lives in the panel's `memory`, so a sync keeps it. Searching, Show all and Hide done only hide or
 * show rows the list already has, so none of them rebuilds the panel.
 * A task the site marks `finished` is done for good (a bingo or Advent tile, a captured race target): its
 * tracking is clutter (user, 2026-12-31), so its "Counts" line goes and done tasks start hidden whenever one
 * is finished. A tile a team only holds (Domination, Tug) is done but never finished, so it keeps showing.
 */
public final class TaskList extends JPanel
{
    static final int FIRST = 12;
    private final List<JComponent> rows = new ArrayList<>();
    private final List<Runnable> builders = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final List<JComponent> headings = new ArrayList<>();
    private final List<Integer> headingOf = new ArrayList<>();
    private final List<Boolean> doneRows = new ArrayList<>();
    private final JButton more;
    private final JButton hideDoneLink;
    private final JLabel allDone = Ui.muted("Every task is done.", Ui.WIDTH);
    private final Map<String, String> memory;
    private final String hideKey;
    private int doneCount, finishedCount;
    private final JLabel matches = Ui.muted("", Ui.WIDTH);
    private boolean all;
    private String query = "";
    public TaskList(JsonArray tasks, ItemManager items) { this(tasks, items, new HashMap<>(), ""); }
    /** `memory` and `key` are the event card's: Hide done is kept under `key + "hideDone"`. */
    public TaskList(JsonArray tasks, ItemManager items, Map<String, String> memory, String key)
    {
        this.memory = memory; this.hideKey = key + "hideDone";
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        JTextField search = new JTextField(); search.setToolTipText("Search by task, boss, item or activity");
        add(Ui.searchBox(search, "Search tasks"));
        hideDoneLink = Ui.textLink("Hide done", () -> { memory.put(hideKey, hidingDone() ? "0" : "1"); filter(); });
        add(hideDoneLink); add(matches); add(allDone); Ui.gap(this, 4);
        String category = null; int count = 0;
        for (JsonObject task : byCategory(tasks))
        {
            if (++count > 300) { break; }
            String nextCategory = heading(task);
            if (!nextCategory.equals(category))
            {
                category = nextCategory;
                if (!category.isEmpty())
                {
                    JLabel title = new JLabel(Ui.plain(category)); title.setFont(FontManager.getRunescapeSmallFont()); title.setForeground(Ui.GOLD);
                    title.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0)); title.setAlignmentX(Component.LEFT_ALIGNMENT); add(title); headings.add(title);
                }
            }
            String title = Json.text(task, "label"); boolean isDone = Json.flag(task, "done"); String accepts = Json.text(task, "accepts");
            // A row is drawn the first time it shows (filter), not for every task on every redraw: most of a long
            // list sits behind "Show all" (CJ, 2027-01-01: "its also just slowing my computer down").
            JPanel holder = Ui.column(); holder.setOpaque(false); holder.setVisible(false);
            builders.add(() -> holder.add(row(task, items)));
            rows.add(holder); labels.add(Json.norm(title + " " + category + " " + Json.text(task, "category") + " " + Json.text(task, "search") + " " + accepts)); headingOf.add(headings.size() - 1); doneRows.add(isDone); if (isDone) { doneCount++; } if (Json.flag(task, "finished")) { finishedCount++; } add(holder);
        }
        more = Ui.textLink("Show all", () -> { all = !all; filter(); });
        add(more);
        search.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
            @Override public void removeUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
            @Override public void changedUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
        });
        filter();
    }
    /** One task's row: picture, name, progress, and what counts. */
    private static JComponent row(JsonObject task, ItemManager items)
    {
        String title = Json.text(task, "label"); boolean isDone = Json.flag(task, "done");
        JPanel row = new JPanel(new BorderLayout(6, 0)); row.setOpaque(false); row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        row.add(icon(task, items), BorderLayout.WEST);
        JLabel name = Ui.linked(Ui.text(title, 118), Json.text(task, "url")); name.setForeground(isDone ? Ui.MUTED : Color.WHITE);
        row.add(name, BorderLayout.CENTER);
        String progress = Json.text(task, "progressText"), shortText = shortProgress(progress);
        JLabel value = new JLabel(isDone ? "Done" : shortText.isEmpty() ? "Open" : shortText); value.setFont(FontManager.getRunescapeSmallFont());
        value.setForeground(isDone ? Ui.DONE : Ui.MUTED); value.setToolTipText(progress.isEmpty() ? null : Ui.plain(progress)); row.add(value, BorderLayout.EAST);
        Ui.fit(row);
        JComponent wrapped = row;
        JPanel stack = null;
        if (shortText.isEmpty() && !progress.isEmpty() && !isDone)
        { stack = Ui.column(); stack.setOpaque(false); stack.add(row); JLabel line = Ui.muted(progress, Ui.WIDTH - 26); line.setBorder(BorderFactory.createEmptyBorder(0, 26, 2, 0)); stack.add(line); }
        // What counts for it, in the staff's own words (2026-11-27: "show what is accepted"), cut to the first three
        // so a raid's dozen uniques doesn't fill the list (2026-12-09); the full list is in the tooltip and the search.
        String accepts = Json.text(task, "accepts");
        if (!accepts.isEmpty() && !Json.flag(task, "finished"))
        {
            if (stack == null) { stack = Ui.column(); stack.setOpaque(false); stack.add(row); }
            JLabel counts = Ui.muted("Counts: " + shortCounts(accepts), Ui.WIDTH - 26); counts.setBorder(BorderFactory.createEmptyBorder(0, 26, 2, 0));
            counts.setToolTipText("<html><body style='width:220px'>Counts: " + Ui.html(Ui.plain(accepts)) + "</body></html>"); stack.add(counts);
        }
        if (stack != null) { wrapped = Ui.fit(stack); }
        return wrapped;
    }
    /** "a, b, c, d, e" → "a, b, c and 2 more"; three or fewer stay whole. */
    static String shortCounts(String accepts)
    {
        String[] parts = accepts.split(",\\s*");
        if (parts.length <= 3) { return accepts; }
        return parts[0] + ", " + parts[1] + ", " + parts[2] + " and " + (parts.length - 3) + " more";
    }
    /** "your team 3 of 10" → "3/10"; anything else stays as a line under the task. */
    static String shortProgress(String text)
    {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:your team |you )?([\\d,]+) of ([\\d,]+)$").matcher(text == null ? "" : text.trim());
        return m.find() ? m.group(1) + "/" + m.group(2) : "";
    }
    /** The member's own choice ("1" hide, "0" show) wins; with none, done tasks start hidden once any is finished. */
    private boolean hidingDone() { String choice = memory.get(hideKey); return choice == null ? finishedCount > 0 : "1".equals(choice); }
    private void filter()
    {
        boolean hide = hidingDone() && doneCount > 0;
        boolean[] headingUsed = new boolean[headings.size()];
        int matched = 0, shown = 0, listed = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            boolean kept = !(hide && doneRows.get(i));
            if (kept) { listed++; }
            boolean match = kept && labels.get(i).contains(query);
            if (match) { matched++; }
            boolean visible = match && (!query.isEmpty() || all || shown < FIRST);
            if (visible) { shown++; }
            if (visible && builders.get(i) != null) { builders.get(i).run(); builders.set(i, null); }
            rows.get(i).setVisible(visible); if (visible && headingOf.get(i) >= 0) { headingUsed[headingOf.get(i)] = true; }
        }
        for (int h = 0; h < headings.size(); h++) { headings.get(h).setVisible(headingUsed[h]); }
        String toggle = hide ? "Show done (" + doneCount + ")" : "Hide done (" + doneCount + ")";
        hideDoneLink.setVisible(doneCount > 0); hideDoneLink.setText("<html><u>" + toggle + "</u></html>"); hideDoneLink.getAccessibleContext().setAccessibleName(toggle);
        allDone.setVisible(hide && listed == 0);
        more.setVisible(query.isEmpty() && listed > FIRST);
        more.setText("<html><u>" + (all ? "Show fewer" : "Show all " + listed) + "</u></html>");
        matches.setVisible(!query.isEmpty());
        if (!query.isEmpty())
        { matches.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + (matched == 0 ? "No task matches" : matched + " of " + listed + " match") + (hide ? " (done tasks hidden)" : "") + "</body></html>"); }
        revalidate(); repaint();
    }
    /** The site's own grouping (board, region, rope, column, level, floor), or the category before it sent one. */
    public static String heading(JsonObject task) { String group = Json.text(task, "group"); return group.isEmpty() ? Json.text(task, "category") : group; }
    /**
     * One heading per category, in the order each category first appears. Inside a heading the open tasks
     * come first and the done ones after them, each in the site's order.
     */
    public static List<JsonObject> byCategory(JsonArray tasks)
    {
        Map<String, List<JsonObject>> open = new LinkedHashMap<>(), done = new HashMap<>();
        for (JsonElement value : tasks)
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject task = value.getAsJsonObject(); String heading = heading(task);
            open.computeIfAbsent(heading, key -> new ArrayList<>());
            (Json.flag(task, "done") ? done.computeIfAbsent(heading, key -> new ArrayList<>()) : open.get(heading)).add(task);
        }
        List<JsonObject> result = new ArrayList<>();
        for (Map.Entry<String, List<JsonObject>> group : open.entrySet()) { result.addAll(group.getValue()); result.addAll(done.getOrDefault(group.getKey(), Collections.emptyList())); }
        return result;
    }
    /** A 20 px slot with the task's item picture, empty when it has none, so the names line up. */
    private static JLabel icon(JsonObject task, ItemManager items)
    {
        // The item, else the skill an XP or minigame task is about ("Crafting XP").
        int id = Pics.firstItem(task);
        Icon picture = id > 0 ? Pics.item(id, 20) : Pics.skillIn(Json.text(task, "label") + " " + Json.text(task, "metric"), 20);
        return Pics.label(picture, 20, 20);
    }
}
