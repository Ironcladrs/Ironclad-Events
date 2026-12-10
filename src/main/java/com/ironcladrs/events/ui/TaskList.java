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
 * and "Show all N"; search always covers every task. Searching and Show all only hide or show rows the
 * list already has, so neither rebuilds the panel.
 */
public final class TaskList extends JPanel
{
    static final int FIRST = 12;
    private final List<JComponent> rows = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final List<JComponent> headings = new ArrayList<>();
    private final List<Integer> headingOf = new ArrayList<>();
    private final JButton more;
    private final JLabel matches = Ui.muted("", Ui.WIDTH);
    private boolean all;
    private String query = "";
    public TaskList(JsonArray tasks, ItemManager items)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        JTextField search = new JTextField(); search.setToolTipText("Search by task, boss, item or activity");
        add(Ui.searchBox(search, "Search tasks")); add(matches); Ui.gap(this, 4);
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
            if (!accepts.isEmpty())
            {
                if (stack == null) { stack = Ui.column(); stack.setOpaque(false); stack.add(row); }
                JLabel counts = Ui.muted("Counts: " + shortCounts(accepts), Ui.WIDTH - 26); counts.setBorder(BorderFactory.createEmptyBorder(0, 26, 2, 0));
                counts.setToolTipText("<html><body style='width:220px'>Counts: " + Ui.html(Ui.plain(accepts)) + "</body></html>"); stack.add(counts);
            }
            if (stack != null) { wrapped = Ui.fit(stack); }
            rows.add(wrapped); labels.add(Json.norm(title + " " + category + " " + Json.text(task, "category") + " " + Json.text(task, "search") + " " + accepts)); headingOf.add(headings.size() - 1); add(wrapped);
        }
        more = Ui.textLink("Show all " + rows.size(), () -> { all = !all; filter(); });
        add(more);
        search.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
            @Override public void removeUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
            @Override public void changedUpdate(DocumentEvent e) { query = Json.norm(search.getText()); filter(); }
        });
        filter();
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
    private void filter()
    {
        boolean[] headingUsed = new boolean[headings.size()];
        int matched = 0, shown = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            boolean match = labels.get(i).contains(query);
            if (match) { matched++; }
            boolean visible = match && (!query.isEmpty() || all || shown < FIRST);
            if (visible) { shown++; }
            rows.get(i).setVisible(visible); if (visible && headingOf.get(i) >= 0) { headingUsed[headingOf.get(i)] = true; }
        }
        for (int h = 0; h < headings.size(); h++) { headings.get(h).setVisible(headingUsed[h]); }
        more.setVisible(query.isEmpty() && rows.size() > FIRST);
        more.setText("<html><u>" + (all ? "Show fewer" : "Show all " + rows.size()) + "</u></html>");
        matches.setVisible(!query.isEmpty());
        if (!query.isEmpty())
        { matches.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + (matched == 0 ? "No task matches" : matched + " of " + rows.size() + " match") + "</body></html>"); }
        revalidate(); repaint();
    }
    /** One heading per category, in the order each category first appears; tasks keep their order inside it. */
    /** The site's own grouping (board, region, rope, column, level, floor), or the category before it sent one. */
    public static String heading(JsonObject task) { String group = Json.text(task, "group"); return group.isEmpty() ? Json.text(task, "category") : group; }
    public static List<JsonObject> byCategory(JsonArray tasks)
    {
        Map<String, List<JsonObject>> groups = new LinkedHashMap<>();
        for (JsonElement value : tasks)
        { if (value.isJsonObject()) { JsonObject task = value.getAsJsonObject(); groups.computeIfAbsent(heading(task), key -> new ArrayList<>()).add(task); } }
        List<JsonObject> result = new ArrayList<>(); groups.values().forEach(result::addAll); return result;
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
