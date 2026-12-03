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

    LiveProgress(JPanel body, JsonArray rows)
    {
        int count = 0;
        for (JsonElement element : rows)
        {
            if (++count > 100) { break; } if (!element.isJsonObject()) { continue; }
            JsonObject row = element.getAsJsonObject();
            JPanel line = Ui.row(Json.text(row, "label"), "", false); body.add(line);
            JLabel value = (JLabel) ((java.awt.BorderLayout) line.getLayout()).getLayoutComponent(java.awt.BorderLayout.EAST);
            JLabel waiting = Ui.muted("", Ui.WIDTH); body.add(waiting);
            lines.add(new Line(row, value, waiting));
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
                waiting = gained > confirmed ? String.format("%,d", gained - confirmed) + " of it waiting for Wise Old Man" : "";
            }
            if (!value.equals(line.value.getText())) { line.value.setText(Ui.plain(value)); }
            String html = waiting.isEmpty() ? "" : "<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + Ui.html(waiting) + "</body></html>";
            if (!html.equals(line.waiting.getText())) { line.waiting.setText(html); line.waiting.setVisible(!waiting.isEmpty()); }
            else { line.waiting.setVisible(!waiting.isEmpty()); }
        }
    }

    private static String digits(String text)
    {
        try { return String.format("%,d", Long.parseLong(text)); } catch (NumberFormatException ex) { return text; }
    }
}
