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
 * A row the site marks `finished` counts only for tasks done for good (user, 2026-12-31: "hide tracking on
 * completed tiles"): those go last, folded behind "Show N finished", and keep counting in case one is opened.
 * Domination and other held or repeatable tasks never send it, so their running totals stay in view.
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

    /** The rows still being worked on, for the box's count. */
    static int open(JsonArray rows)
    {
        int n = 0; for (JsonElement e : rows) { if (e.isJsonObject() && !Json.flag(e.getAsJsonObject(), "finished")) { n++; } } return n;
    }

    LiveProgress(JPanel body, JsonArray rows)
    {
        int count = 0; List<JPanel> extra = new ArrayList<>(), finished = new ArrayList<>();
        List<JsonObject> ordered = new ArrayList<>(), done = new ArrayList<>();
        for (JsonElement element : rows)
        {
            if (ordered.size() + done.size() >= 100) { break; } if (!element.isJsonObject()) { continue; }
            JsonObject row = element.getAsJsonObject(); (Json.flag(row, "finished") ? done : ordered).add(row);
        }
        int openRows = ordered.size(); ordered.addAll(done);
        if (openRows == 0) { body.add(Ui.muted("Every task this counts for is done.", Ui.WIDTH)); }
        for (JsonObject row : ordered)
        {
            // The open rows' "Show N more" sits under them, above the folded finished ones.
            if (++count == openRows + 1) { fold(body, extra, " more", "Show fewer"); }
            // One row per skill or kill count: name, the live number in bold, and what is waiting (Proposal note 9).
            // Its height follows its text, which live() changes after it is laid out.
            JPanel group = new JPanel() { @Override public java.awt.Dimension getMaximumSize() { return new java.awt.Dimension(Integer.MAX_VALUE, getPreferredSize().height); } };
            group.setLayout(new javax.swing.BoxLayout(group, javax.swing.BoxLayout.Y_AXIS)); group.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT); group.setOpaque(false); if (count > 1 || openRows == 0) { group.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 0, 0, 0)); }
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
            if (count > openRows) { group.setVisible(false); finished.add(group); }
            else if (count > SHOWN) { group.setVisible(false); extra.add(group); }
        }
        if (count == openRows) { fold(body, extra, " more", "Show fewer"); }
        fold(body, finished, " finished", "Hide finished");
        live(Collections.emptyMap());
    }

    /** A "Show N more" or "Show N finished" link that opens and shuts `groups`. */
    private static void fold(JPanel body, List<JPanel> groups, String what, String shut)
    {
        if (groups.isEmpty()) { return; }
        javax.swing.JButton link = Ui.textLink("Show " + groups.size() + what, () -> {});
        link.addActionListener(e -> {
            boolean open = !groups.get(0).isVisible(); for (JPanel g : groups) { g.setVisible(open); }
            link.setText("<html><u>" + (open ? shut : "Show " + groups.size() + what) + "</u></html>"); body.revalidate(); body.repaint();
        });
        Ui.gap(body, 4); body.add(link);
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
