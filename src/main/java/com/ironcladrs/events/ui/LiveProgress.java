package com.ironcladrs.events.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The Live progress box: gains since the event started. The site sends each line's start; the plugin
 * counts from it as XP lands (user, 2026-12-02), so the number moves without waiting for the five-minute
 * upload. {@link #live} only changes label text: it never rebuilds the panel.
 */
final class LiveProgress
{
    private static final class Line
    {
        final JsonObject row; final JLabel value; final JLabel waiting;
        Line(JsonObject row, JLabel value, JLabel waiting) { this.row = row; this.value = value; this.waiting = waiting; }
    }
    private final List<Line> lines = new ArrayList<>();
    /** Rows shown before "Show N more". */
    static final int SHOWN = 5;
    /** Text width beside the 32 px picture. */
    private static final int WORDS = Ui.WIDTH - 40;

    LiveProgress(JPanel body, JsonArray rows)
    {
        int count = 0; List<JPanel> extra = new ArrayList<>();
        for (JsonElement element : rows)
        {
            if (++count > 100) { break; } if (!element.isJsonObject()) { continue; }
            JsonObject row = element.getAsJsonObject();
            // One row per skill or kill count: name, the live number in bold, and what is waiting (Proposal note 9).
            // Its height follows its text, which live() changes after it is laid out.
            JPanel group = new JPanel() { @Override public java.awt.Dimension getMaximumSize() { return new java.awt.Dimension(Integer.MAX_VALUE, getPreferredSize().height); } };
            group.setLayout(new javax.swing.BoxLayout(group, javax.swing.BoxLayout.Y_AXIS)); group.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT); group.setOpaque(false); if (count > 1) { group.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 0, 0, 0)); }
            // A 32 px picture beside each row (design canvas): the skill's icon, or crossed swords for a kill count.
            JPanel pictured = new JPanel(new java.awt.BorderLayout(8, 0)); pictured.setOpaque(false); pictured.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
            Pics.Pic skill = Pics.skill(Json.text(row, "metric"), 25);
            pictured.add(Pics.label(skill != null ? skill : Pics.sprite(net.runelite.api.gameval.SpriteID.ICON_SWORDS, 25), 32, 30), java.awt.BorderLayout.WEST);
            JPanel words = Ui.column(); words.setOpaque(false); pictured.add(words, java.awt.BorderLayout.CENTER); group.add(pictured);
            String name = Json.text(row, "label"); name = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
            JPanel line = Ui.row(name + ("xp".equals(Json.text(row, "kind")) && !name.toLowerCase().endsWith("xp") ? " XP" : ""), "", false); words.add(line);
            JLabel value = (JLabel) ((java.awt.BorderLayout) line.getLayout()).getLayoutComponent(java.awt.BorderLayout.EAST);
            value.setFont(net.runelite.client.ui.FontManager.getRunescapeBoldFont()); value.setForeground(java.awt.Color.WHITE);
            JLabel waiting = Ui.muted("", WORDS); Ui.gap(words, 4); words.add(waiting);
            lines.add(new Line(row, value, waiting)); body.add(group);
            if (lines.size() > SHOWN) { group.setVisible(false); extra.add(group); }
        }
        if (!extra.isEmpty())
        {
            javax.swing.JButton more = Ui.textLink("Show " + extra.size() + " more", () -> {});
            more.addActionListener(e -> {
                boolean open = !extra.get(0).isVisible(); for (JPanel g : extra) { g.setVisible(open); }
                more.setText("<html><u>" + (open ? "Show fewer" : "Show " + extra.size() + " more") + "</u></html>"); body.revalidate(); body.repaint();
            });
            Ui.gap(body, 4); body.add(more);
        }
        live(Collections.emptyMap());
    }

    /** Redraw every line from the current totals (metric → value); a metric with no live value keeps the site's figures. */
    void live(Map<String, Long> totals)
    {
        for (Line line : lines)
        {
            JsonObject row = line.row;
            long start = Json.number(row, "start", -1), confirmed = Json.number(row, "confirmed", -1);
            Long now = totals.get(Json.text(row, "metric"));
            String value, waiting;
            if (start < 0 || confirmed < 0)
            {
                // Older site, or no starting point: show what the site wrote.
                value = digits(Json.text(row, "confirmedText"));
                String provisional = Json.text(row, "provisionalText");
                waiting = provisional.isEmpty() ? "" : "+ " + digits(provisional) + " waiting for Wise Old Man";
            }
            else
            {
                long gained = Math.max(0, now != null ? now - start : Json.number(row, "reported", confirmed));
                gained = Math.max(gained, confirmed);
                value = String.format("%,d", gained);
                waiting = gained > confirmed ? String.format("%,d", gained - confirmed) + " waiting for Wise Old Man" : gained > 0 ? "All confirmed" : "";
            }
            if (!value.equals(line.value.getText())) { line.value.setText(Ui.plain(value)); }
            String html = waiting.isEmpty() ? "" : "<html><body style='width:" + Ui.css(WORDS) + "px'>" + Ui.html(waiting) + "</body></html>";
            if (!html.equals(line.waiting.getText())) { line.waiting.setText(html); line.waiting.setVisible(!waiting.isEmpty()); }
            else { line.waiting.setVisible(!waiting.isEmpty()); }
        }
    }

    private static String digits(String text)
    {
        try { return String.format("%,d", Long.parseLong(text)); } catch (NumberFormatException ex) { return text; }
    }
}
