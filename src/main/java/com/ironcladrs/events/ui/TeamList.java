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
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * The My team tab (user, 2026-12-02): who is on your team, captains first. Teams run to 50 and more,
 * so the list folds shut and a search box narrows it as you type, without rebuilding the panel.
 * Captains also see each member's approved claims; the site sends those only to them.
 */
public final class TeamList extends JPanel
{
    private final JTextField search = new JTextField();
    private final JLabel matches = Ui.muted("", Ui.WIDTH);
    private final List<JPanel> rows = new ArrayList<>();
    private final List<String> names = new ArrayList<>();

    public TeamList(JsonObject event, String query, Set<String> closed)
    {
        setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(LEFT_ALIGNMENT);
        JsonObject team = Json.object(event, "team");
        if (team.size() == 0)
        {
            JPanel empty = Ui.card(); add(empty);
            empty.add(Ui.bold("No team to show", Ui.CARD_WIDTH));
            empty.add(Ui.muted("This event has no teams, or they haven't been revealed yet. Your teammates show here once they are.", Ui.CARD_WIDTH));
            return;
        }
        boolean leads = Json.flag(team, "leads");
        long size = Json.number(team, "size", 0);

        // ── The team: name, rank and size ──
        JPanel box = Ui.card(); add(box);
        box.add(Ui.muted("Your team", Ui.CARD_WIDTH));
        JPanel top = new JPanel(new BorderLayout(6, 0)); top.setOpaque(false);
        JLabel name = Ui.name(Json.text(team, "name")); name.setFont(FontManager.getRunescapeBoldFont()); name.setForeground(Color.WHITE);
        top.add(name, BorderLayout.CENTER);
        long rank = Json.number(team, "rank", 0), of = Json.number(team, "of", 0);
        if (rank > 0) { top.add(Ui.pill("#" + rank + " of " + of, Ui.MUTED), BorderLayout.EAST); }
        box.add(Ui.fit(top));
        String score = Json.text(team, "scoreText");
        if (!score.isEmpty()) { box.add(Ui.row("Score", score, false)); }
        box.add(Ui.row("Members", Long.toString(size), false));
        for (JsonElement value : Json.array(event, "links"))
        {
            if (value.isJsonObject() && "My team".equals(Json.text(value.getAsJsonObject(), "label")))
            { Ui.gap(box, 2); Ui.link(box, "Open team page", Json.text(value.getAsJsonObject(), "url")); }
        }

        // ── Teammates: folds shut; search narrows it ──
        JPanel body = Ui.section(this, "team:" + Json.number(event, "id", -1), "Teammates", Long.toString(size), closed);
        if (leads)
        {
            body.add(Ui.muted("The number is each member's approved claims. Only captains see it.", Ui.WIDTH)); Ui.gap(body, 4);
        }
        search.setText(query == null ? "" : query);
        search.setToolTipText("Find a teammate by name");
        search.getAccessibleContext().setAccessibleName("Find a teammate");
        search.setBackground(ColorScheme.DARKER_GRAY_COLOR); search.setForeground(Color.WHITE); search.setCaretColor(Color.WHITE);
        search.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.CARD_EDGE), BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        body.add(Ui.muted("Find a teammate", Ui.WIDTH)); body.add(Ui.fit(search)); body.add(matches); Ui.gap(body, 2);

        for (JsonElement value : Json.array(team, "members"))
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject member = value.getAsJsonObject();
            String rsn = Json.text(member, "rsn");
            JPanel row = row(member, rsn, leads);
            rows.add(row); names.add(rsn.toLowerCase(Locale.ROOT)); body.add(row);
        }
        if (size > rows.size())
        {
            body.add(Ui.muted("Showing " + rows.size() + " of " + size + ". The team page has everyone.", Ui.WIDTH));
        }
        search.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override public void insertUpdate(DocumentEvent e) { filter(); }
            @Override public void removeUpdate(DocumentEvent e) { filter(); }
            @Override public void changedUpdate(DocumentEvent e) { filter(); }
        });
        filter();
    }

    /** One teammate: the name, a Captain or Co-captain tag, You on your own line, and for captains the count. */
    private static JPanel row(JsonObject member, String rsn, boolean leads)
    {
        boolean you = Json.flag(member, "you");
        String role = Json.text(member, "role");
        JPanel row = new JPanel(new BorderLayout(4, 0));
        row.setOpaque(you); row.setBackground(ColorScheme.MEDIUM_GRAY_COLOR);
        row.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
        JLabel label = Ui.name(rsn + (you ? " (you)" : ""));
        label.setForeground(you ? Color.WHITE : Ui.TEXT);
        if (you) { label.setFont(FontManager.getRunescapeBoldFont()); }
        JPanel left = Ui.line(label, "captain".equals(role) ? Ui.pill("Captain", Ui.GOLD) : "co-captain".equals(role) ? Ui.pill("Co-captain", Ui.GOLD) : null);
        row.add(left, BorderLayout.CENTER);
        if (leads)
        {
            long approved = Json.number(member, "approved", 0);
            JLabel count = new JLabel(Long.toString(approved)); count.setForeground(approved == 0 ? Ui.MUTED : Color.WHITE);
            count.setToolTipText(approved + " approved claim" + (approved == 1 ? "" : "s"));
            row.add(count, BorderLayout.EAST);
        }
        row.getAccessibleContext().setAccessibleName(rsn + (role.isEmpty() ? "" : ", " + role) + (you ? ", you" : "")
            + (leads ? ", " + Json.number(member, "approved", 0) + " approved" : ""));
        return Ui.fit(row);
    }

    private void filter()
    {
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (int i = 0; i < rows.size(); i++)
        {
            boolean match = q.isEmpty() || names.get(i).contains(q);
            rows.get(i).setVisible(match); if (match) { shown++; }
        }
        matches.setVisible(!q.isEmpty());
        if (!q.isEmpty())
        {
            String text = shown == 0 ? "No teammate matches \"" + search.getText().trim() + "\"" : shown + " of " + rows.size() + " match";
            matches.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + Ui.html(text) + "</body></html>");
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
