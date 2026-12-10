package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;
import javax.swing.*;
import net.runelite.client.game.ItemManager;

/**
 * The Prechecks box's inside (Proposal note 4, bank check merged in): each precheck is one row with its
 * name, a one-line hint and two icon buttons, Take screenshot and Open on site. Bank counts for a
 * precheck appear inside its own row once the bank is opened. A screenshot shows a preview, an optional
 * number and note, Send picture and Discard, and stays on this machine until Send is pressed.
 */
public final class PrecheckList extends JPanel
{
    /** Whether a bank check can be answered from the game: the site offers it, and the member's own switch is on. */
    public enum Bank { OFF_ON_SITE, SWITCH_OFF, READY }
    private final long eventId;
    private final IroncladPanel.Actions actions;
    private final ItemManager items;
    /** Where each precheck's bank counts go, by precheck id. */
    private final Map<Long, JPanel> countSlots = new HashMap<>();
    private final Map<Long, JComponent> actionRows = new HashMap<>();
    private boolean countsReady;

    public PrecheckList(long eventId, JsonArray prechecks, IroncladPanel.Actions actions, boolean picturesAvailable, Bank bank)
    { this(eventId, prechecks, actions, picturesAvailable, bank, null); }

    public PrecheckList(long eventId, JsonArray prechecks, IroncladPanel.Actions actions, boolean picturesAvailable, Bank bank, ItemManager items)
    {
        this.eventId = eventId; this.actions = actions; this.items = items;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        int count = 0;
        for (JsonElement value : prechecks)
        {
            if (++count > 100) { break; } if (!value.isJsonObject()) { continue; }
            JsonObject precheck = value.getAsJsonObject(); long id = Json.number(precheck, "id", -1);
            JPanel row = Ui.column(); row.setOpaque(false);
            row.setBorder(count > 1 ? BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Ui.FILL), BorderFactory.createEmptyBorder(8, 0, 8, 0))
                : BorderFactory.createEmptyBorder(0, 0, 8, 0));
            add(row);
            String kind = Json.text(precheck, "kind");
            // A 20 px picture beside the name (design canvas): the bank, the first item it counts, or its skill.
            JPanel title = new JPanel(new BorderLayout(8, 0)); title.setOpaque(false);
            // No picture, no gap: the name starts at the edge rather than after an empty square.
            Icon picture = picture(precheck, kind);
            if (picture != null) { title.add(Pics.label(picture, 20, 20), BorderLayout.WEST); }
            JLabel name = Ui.text(Json.text(precheck, "label"), Ui.WIDTH - (picture != null ? 28 : 0)); name.setForeground(Color.WHITE); title.add(name, BorderLayout.CENTER);
            row.add(Ui.fit(title));
            String instructions = Json.text(precheck, "instructions");
            if (!instructions.isEmpty()) { Ui.gap(row, 4); row.add(Ui.muted(instructions, Ui.WIDTH)); }
            boolean pictures = kind.equals("picture") || Json.flag(precheck, "picture");
            JPanel counts = Ui.column(); counts.setOpaque(false); row.add(counts); countSlots.put(id, counts);
            JPanel preview = Ui.column(); preview.setOpaque(false);
            // A picture is always accepted, also for a precheck the plugin can count (user, 2026-12-07);
            // the site sends picture:true for those. Older sites send only kind "picture".
            String hint = kind.equals("bank")
                ? (bank == Bank.READY ? "Open your bank to send counts" + (pictures ? ", or take a screenshot." : ".")
                    : bank == Bank.SWITCH_OFF ? "Turn on Bank prechecks in the plugin settings, under Events, then open your bank."
                    : "Plugin bank checks are not available yet. Use the site.")
                : kind.equals("collection") ? "Account sync can provide collection evidence."
                : pictures ? (picturesAvailable ? "Take a screenshot to send." : "Plugin picture uploads are not available yet. Use the site.") : "Send this on the site.";
            JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
            line.add(Ui.muted(hint, 130), BorderLayout.CENTER);
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0)); buttons.setOpaque(false);
            String label = Json.text(precheck, "label");
            if (pictures)
            {
                JButton capture = Ui.icon(new Ui.Glyph(Ui.Glyph.Kind.CAMERA, Color.WHITE, 16), 26, "Take screenshot for " + Ui.plain(label), () -> actions.capture(bytes -> showCapture(preview, line, id, bytes)));
                capture.setEnabled(picturesAvailable); buttons.add(capture);
            }
            String url = Json.text(precheck, "url");
            if (Ui.allowedLink(url)) { buttons.add(Ui.icon(new Ui.Glyph(Ui.Glyph.Kind.OPEN, Color.WHITE, 16), 26, "Open " + Ui.plain(label) + " on the site", () -> net.runelite.client.util.LinkBrowser.browse(url))); }
            if (buttons.getComponentCount() > 0) { line.add(buttons, BorderLayout.EAST); }
            Ui.gap(row, 4); row.add(Ui.fit(line)); row.add(preview); actionRows.put(id, line);
        }
    }

    /** The precheck's picture: the bank for bank counts, else the first item it counts, else a skill named in it. */
    static Icon picture(JsonObject precheck, String kind)
    {
        if (kind.equals("bank")) { return Pics.sprite(net.runelite.api.gameval.SpriteID.Mapfunction.BANK, 20); }
        JsonObject ask = Json.object(precheck, "ask"); int item = Pics.firstItem(ask);
        if (item > 0) { return Pics.item(item, 20); }
        return Pics.skillIn(Json.text(precheck, "label") + " " + Json.text(precheck, "instructions"), 20);
    }

    /** The screenshot preview with an optional number and note, Send picture and Discard. */
    private void showCapture(JPanel preview, JComponent line, long id, byte[] bytes)
    {
        preview.removeAll();
        if (bytes == null) { preview.add(Ui.muted("Capture unavailable. Check your connection and try again.", Ui.WIDTH)); }
        else
        {
            line.setVisible(false);
            Ui.gap(preview, 6); preview.add(new ScreenshotPreview(bytes)); Ui.gap(preview, 6);
            JTextField number = new JTextField(), note = new JTextField();
            preview.add(Ui.searchField(number, "Number (optional)")); Ui.gap(preview, 4);
            preview.add(Ui.searchField(note, "Note for staff (optional)")); Ui.gap(preview, 4);
            preview.add(Ui.muted("Includes your whole game window and chat. Only you and reviewing staff can see it.", Ui.WIDTH)); Ui.gap(preview, 6);
            preview.add(Ui.buttons(Ui.primary("Send picture", () -> {
                actions.picture(eventId, id, number.getText(), note.getText(), bytes);
                preview.removeAll();
                JLabel sent = Ui.muted("Picture sent. Waiting for staff.", Ui.WIDTH); sent.setIcon(new Ui.Mark(Ui.Mark.Kind.DONE)); sent.setIconTextGap(6);
                preview.add(sent); preview.revalidate(); preview.repaint();
            }), Ui.button("Discard", () -> { preview.removeAll(); line.setVisible(true); preview.revalidate(); preview.repaint(); })));
        }
        preview.revalidate(); preview.repaint();
    }

    /** Bank counts waiting to be sent: each goes into its own precheck's row. */
    public void bank(Map<String, JsonObject> cards)
    {
        countsReady = false;
        for (JPanel slot : countSlots.values()) { slot.removeAll(); }
        for (JComponent line : actionRows.values()) { line.setVisible(true); }
        for (JsonObject card : cards.values())
        {
            if (Json.number(card, "eventId", -1) != eventId) { continue; }
            long precheck = Json.number(card, "precheckId", -1);
            JPanel slot = countSlots.get(precheck); if (slot == null) { continue; }
            Ui.gap(slot, 6); slot.add(new BankSendCard(card, items, actions)); countsReady = true;
            JComponent line = actionRows.get(precheck); if (line != null) { line.setVisible(false); }
        }
        revalidate(); repaint();
    }
    /** Whether bank counts are waiting in one of the rows. */
    public boolean countsReady() { return countsReady; }
}
