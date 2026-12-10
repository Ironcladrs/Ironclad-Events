package com.ironcladrs.events.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import java.awt.BorderLayout;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.FontManager;

/**
 * The My team tab (user, 2026-12-02): who is on your team, captains first. Teams run to 50 and more,
 * so the list folds shut and a search box narrows it as you type, without rebuilding the panel.
 * Captains also see each member's approved claims; the site sends those only to them.
 */
public final class TeamList extends JPanel
{
    /** Teammates shown before "Show all N" (Proposal note 10); search always covers the whole team. */
    static final int FIRST = 10;
    private final JTextField search = new JTextField();
    private final JLabel matches = Ui.muted("", Ui.WIDTH);
    private final List<JPanel> rows = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private final List<JsonObject> members = new ArrayList<>();
    private final JPanel list = Ui.column();
    private JButton more;
    private boolean all, leads;
    private String sort = "claims";
    private long most;

    public TeamList(JsonObject event, String query, Set<String> closed)
    {
        setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(LEFT_ALIGNMENT);
        JsonObject team = Json.object(event, "team");
        if (team.size() == 0)
        {
            JPanel empty = Ui.card(); empty.setBackground(Ui.BOX_HEAD); add(empty);
            empty.add(Ui.bold("No team to show", Ui.CARD_WIDTH));
            empty.add(Ui.muted("This event has no teams, or they haven't been revealed yet. Your teammates show here once they are.", Ui.CARD_WIDTH));
            return;
        }
        leads = Json.flag(team, "leads");
        long size = Json.number(team, "size", 0);

        // ── The team card: name and event, then rank, score and members in three cells ──
        JPanel head = new JPanel(new BorderLayout(8, 0)); head.setOpaque(true); head.setBackground(Ui.BOX_HEAD);
        head.setBorder(BorderFactory.createEmptyBorder(8, Ui.BOX_PAD_H, 8, Ui.BOX_PAD_H));
        head.add(Pics.label(Pics.sprite(net.runelite.api.gameval.SpriteID.ICON_SWORDS, 24), 32, 30), BorderLayout.WEST);
        JPanel words = Ui.column(); words.setOpaque(false);
        JLabel name = Ui.name(Json.text(team, "name")); name.setFont(FontManager.getRunescapeBoldFont()); name.setForeground(Color.WHITE); words.add(name);
        words.add(Ui.muted(Json.text(event, "name"), Ui.BESIDE_ICON)); head.add(words, BorderLayout.CENTER); add(Ui.fit(head));
        JPanel box = Ui.column(); box.setOpaque(true); box.setBackground(Ui.BOX_BODY); box.setBorder(BorderFactory.createEmptyBorder(Ui.BOX_PAD_V, Ui.BOX_PAD_H, Ui.BOX_PAD_V, Ui.BOX_PAD_H)); add(box);
        long rank = Json.number(team, "rank", 0), of = Json.number(team, "of", 0);
        String score = Json.text(team, "scoreText");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*([\\d,]+\\s*/\\s*[\\d,]+|-?[\\d,.]+)\\s*(.*)$").matcher(score);
        boolean split = m.find();
        // "14/25 tiles" shows as 14/25 over "tiles"; a score with no number stays whole.
        String scoreBig = split ? m.group(1).replace(" ", "") : score, scoreWord = split && !m.group(2).isEmpty() ? m.group(2) : "score";
        JPanel cells = new JPanel(new java.awt.GridLayout(1, 3, 4, 0)); cells.setOpaque(false);
        cells.add(cell(rank > 0 ? "#" + rank : "-", rank > 0 ? "of " + of : "rank"));
        cells.add(cell(score.isEmpty() ? "-" : scoreBig, scoreWord));
        cells.add(cell(Long.toString(size), "members"));
        box.add(Ui.fit(cells));
        for (JsonElement value : Json.array(event, "links"))
        {
            if (value.isJsonObject() && "My team".equals(Json.text(value.getAsJsonObject(), "label")))
            { Ui.gap(box, 6); Ui.textLink(box, "Open team page", Json.text(value.getAsJsonObject(), "url")); }
        }

        // ── Teammates: a search box, captains first; captains also sort and see counts ──
        JPanel body = Ui.section(this, "team:" + Json.number(event, "id", -1), "Teammates", Long.toString(size), closed);
        search.setText(query == null ? "" : query);
        search.setToolTipText("Find a teammate by name");
        body.add(Ui.searchBox(search, "Find a teammate")); body.add(matches); Ui.gap(body, 4);
        for (JsonElement value : Json.array(team, "members"))
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject member = value.getAsJsonObject(); members.add(member); most = Math.max(most, Json.number(member, "approved", 0));
        }
        if (leads)
        {
            JPanel sortRow = new JPanel(new BorderLayout(6, 0)); sortRow.setOpaque(false);
            JLabel by = new JLabel("Sort by"); by.setForeground(Ui.MUTED); by.setFont(FontManager.getRunescapeSmallFont()); sortRow.add(by, BorderLayout.WEST);
            JPanel segs = new JPanel(new java.awt.GridLayout(1, 2, 3, 0)); segs.setOpaque(false); sortRow.add(segs, BorderLayout.EAST);
            Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                segs.removeAll();
                segs.add(Ui.seg("Claims", "claims".equals(sort), () -> { sort = "claims"; paint[0].run(); fill(); }));
                segs.add(Ui.seg("Name", "name".equals(sort), () -> { sort = "name"; paint[0].run(); fill(); }));
                segs.revalidate(); segs.repaint();
            };
            paint[0].run(); body.add(Ui.fit(sortRow)); Ui.gap(body, 4);
        }
        list.setOpaque(false); body.add(list);
        // "Show all 54" is a full-width button here (design canvas), not a link.
        more = Ui.button("Show all", () -> { all = !all; filter(); }); Ui.gap(body, 6);
        body.add(Ui.fit(more));
        if (size > members.size()) { body.add(Ui.muted("Showing " + members.size() + " of " + size + ". The team page has everyone.", Ui.WIDTH)); }
        if (leads) { Ui.gap(body, 4); body.add(Ui.muted("The number is each member's approved claims. Only captains see it.", Ui.WIDTH)); }
        search.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e) { filter(); }
            @Override public void removeUpdate(DocumentEvent e) { filter(); }
            @Override public void changedUpdate(DocumentEvent e) { filter(); }
        });
        fill();
    }

    private static JPanel cell(String big, String small)
    {
        JPanel c = Ui.column(); c.setOpaque(true); c.setBackground(Ui.BOX_HEAD); c.setBorder(BorderFactory.createEmptyBorder(8, 0, 6, 0));
        JLabel top = new JLabel(Ui.plain(big), javax.swing.SwingConstants.CENTER); top.setFont(FontManager.getRunescapeBoldFont()); top.setForeground(Color.WHITE);
        JLabel under = new JLabel(Ui.plain(small), javax.swing.SwingConstants.CENTER); under.setFont(FontManager.getRunescapeSmallFont()); under.setForeground(Ui.MUTED);
        for (JLabel l : new JLabel[]{top, under}) { l.setAlignmentX(CENTER_ALIGNMENT); l.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, l.getPreferredSize().height)); c.add(l); }
        return c;
    }

    /** Lays the rows out in the chosen order: captains first, then by claims (captains' choice) or name. */
    private void fill()
    {
        List<JsonObject> order = new ArrayList<>(members);
        java.util.Comparator<JsonObject> byRole = java.util.Comparator.comparingInt(mm -> "captain".equals(Json.text(mm, "role")) ? 0 : "co-captain".equals(Json.text(mm, "role")) ? 1 : 2);
        java.util.Comparator<JsonObject> byName = java.util.Comparator.comparing(mm -> Json.text(mm, "rsn").toLowerCase(Locale.ROOT));
        if (leads && "claims".equals(sort)) { order.sort(byRole.thenComparing(java.util.Comparator.comparingLong((JsonObject mm) -> -Json.number(mm, "approved", 0))).thenComparing(byName)); }
        else if (leads) { order.sort(byRole.thenComparing(byName)); }
        rows.clear(); names.clear(); list.removeAll();
        for (JsonObject member : order)
        {
            String rsn = Json.text(member, "rsn");
            JPanel row = row(member, rsn, leads, most); rows.add(row); names.add(rsn.toLowerCase(Locale.ROOT)); list.add(row);
        }
        filter();
    }

    /** One teammate: the name, a Captain or Co-captain tag, You on your own filled row, and for captains the count and a bar. */
    private static JPanel row(JsonObject member, String rsn, boolean leads, long most)
    {
        boolean you = Json.flag(member, "you");
        String role = Json.text(member, "role");
        JPanel row = Ui.column(); row.setOpaque(you); row.setBackground(Ui.FILL); row.setBorder(BorderFactory.createEmptyBorder(3, 4, 4, 4));
        JPanel top = new JPanel(new BorderLayout(4, 0)); top.setOpaque(false);
        JLabel label = Ui.name(rsn + (you ? " (you)" : ""));
        label.setForeground(you ? Color.WHITE : Ui.TEXT);
        if (you) { label.setFont(FontManager.getRunescapeBoldFont()); }
        top.add(Ui.line(label, "captain".equals(role) ? Ui.pill("Captain", Ui.GOLD) : "co-captain".equals(role) ? Ui.pill("Co-captain", Ui.GOLD) : null), BorderLayout.CENTER);
        long approved = Json.number(member, "approved", 0);
        if (leads)
        {
            JLabel count = new JLabel(Long.toString(approved)); count.setForeground(approved == 0 ? Ui.MUTED : Color.WHITE);
            count.setToolTipText(approved + " approved claim" + (approved == 1 ? "" : "s"));
            top.add(count, BorderLayout.EAST);
        }
        row.add(Ui.fit(top));
        if (leads) { Ui.gap(row, 4); JComponent bar = Ui.track(most > 0 ? (double) approved / most : 0, you ? Color.WHITE : Ui.DONE); bar.setPreferredSize(new java.awt.Dimension(10, 4)); bar.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 4)); row.add(bar); }
        row.getAccessibleContext().setAccessibleName(rsn + (role.isEmpty() ? "" : ", " + role) + (you ? ", you" : "")
            + (leads ? ", " + approved + " approved" : ""));
        return Ui.fit(row);
    }

    private void filter()
    {
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        int matched = 0, shown = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            boolean match = q.isEmpty() || names.get(i).contains(q);
            if (match) { matched++; }
            boolean visible = match && (!q.isEmpty() || all || shown < FIRST);
            if (visible) { shown++; }
            rows.get(i).setVisible(visible);
        }
        matches.setVisible(!q.isEmpty());
        if (!q.isEmpty())
        {
            String text = matched == 0 ? "No teammate matches \"" + search.getText().trim() + "\"" : matched + " of " + rows.size() + " match";
            matches.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + Ui.html(text) + "</body></html>");
        }
        if (more != null)
        {
            more.setVisible(q.isEmpty() && rows.size() > FIRST);
            more.setText(all ? "Show fewer" : "Show all " + rows.size());
        }
        revalidate(); repaint();
    }

    /** What is typed in the search box, kept when a sync redraws the list. */
    public String query() { return search.getText(); }
    /** For tests: the teammates currently shown. */
    public int shown() { int n = 0; for (JPanel row : rows) { if (row.isVisible()) { n++; } } return n; }
    /** For tests: type into the search box. */
    public void type(String text) { search.setText(text); }
}
