package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;

/** Capture previews stay local until the member presses Send. */
public final class PrecheckList extends JPanel
{
    /** Whether a bank check can be answered from the game: the site offers it, and the member's own switch is on. */
    public enum Bank { OFF_ON_SITE, SWITCH_OFF, READY }
    public PrecheckList(long eventId, JsonArray prechecks, IroncladPanel.Actions actions, boolean picturesAvailable, Bank bank)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        int count = 0;
        for (JsonElement value : prechecks)
        {
            if (++count > 100) { break; } if (!value.isJsonObject()) { continue; }
            JsonObject precheck = value.getAsJsonObject(); long id = Json.number(precheck, "id", -1);
            if (count > 1) { add(Box.createVerticalStrut(6)); }
            add(Ui.bold(Json.text(precheck, "label"), Ui.WIDTH)); add(Ui.muted(Json.text(precheck, "instructions"), Ui.WIDTH));
            String kind = Json.text(precheck, "kind");
            if (kind.equals("bank"))
            {
                // The member's switch counts too: with it off, opening the bank shows nothing (2026-11-30).
                add(Ui.text(bank == Bank.READY ? "Open your bank to send your counts, or send a screenshot below."
                    : bank == Bank.SWITCH_OFF ? "Turn on Bank prechecks in the plugin settings, under Events, then open your bank. Or send a screenshot below."
                    : "Plugin bank checks are not available yet. Use the site."));
            }
            else if (kind.equals("collection")) { add(Ui.text("Account sync can provide collection evidence.")); }
            // A picture is always accepted, also for a precheck the plugin can count (user, 2026-12-07);
            // the site sends picture:true for those. Older sites send only kind "picture".
            if (kind.equals("picture") || Json.flag(precheck, "picture"))
            {
                JPanel preview = Ui.column(); add(preview);
                JButton capture = Ui.button("Take screenshot", () -> actions.capture(bytes -> {
                    preview.removeAll();
                    if (bytes == null) { preview.add(Ui.text("Capture unavailable. Check your connection and try again.")); }
                    else
                    {
                        preview.add(new ScreenshotPreview(bytes));
                        JTextField number = new JTextField(), note = new JTextField();
                        number.setMaximumSize(new Dimension(190, 26)); note.setMaximumSize(new Dimension(190, 26));
                        preview.add(Ui.text("Number (optional)")); preview.add(number); preview.add(Ui.text("Note (optional)")); preview.add(note);
                        preview.add(Ui.text("Includes your whole game window and chat. Only you and reviewing staff can see it."));
                        preview.add(Ui.fit(Ui.button("Send picture", () -> {
                            actions.picture(eventId, id, number.getText(), note.getText(), bytes);
                            preview.removeAll(); preview.add(Ui.text("Sending. The result shows at the bottom of this panel.")); preview.revalidate(); preview.repaint();
                        })));
                        preview.add(Ui.fit(Ui.button("Discard", () -> { preview.removeAll(); preview.revalidate(); preview.repaint(); })));
                    }
                    preview.revalidate(); preview.repaint();
                })); capture.setEnabled(picturesAvailable); add(Ui.fit(capture));
                if (!picturesAvailable) { add(Ui.text("Plugin picture uploads are not available yet. Use the site.")); }
            }
            Ui.link(this, "Open on site", Json.text(precheck, "url"));
        }
    }
}
