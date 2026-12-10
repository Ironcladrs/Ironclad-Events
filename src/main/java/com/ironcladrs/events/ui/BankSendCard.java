package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import javax.swing.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;

/**
 * Bank counts inside their precheck's row (Proposal note 4): each asked item as a bank slot with its
 * count in yellow, then Send automatically (off by default, this event only), Send and Not now. Only
 * the exact asked counts are shown.
 */
public final class BankSendCard extends JPanel
{
    private static final Color QTY = new Color(255, 255, 0);
    public BankSendCard(JsonObject card, ItemManager items, IroncladPanel.Actions actions)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setAlignmentX(Component.LEFT_ALIGNMENT); setOpaque(false);
        long eventId = Json.number(card, "eventId", -1), precheckId = Json.number(card, "precheckId", -1);
        Json.object(card, "counts").entrySet().forEach(entry -> {
            String name = Json.text(Json.object(card, "names"), entry.getKey()); if (name.isEmpty()) { name = entry.getKey(); }
            long qty = entry.getValue().getAsLong();
            JPanel row = new JPanel(new BorderLayout(8, 0)); row.setOpaque(false); row.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
            row.add(slot(entry.getKey(), qty, items), BorderLayout.WEST);
            JLabel what = Ui.name(name); what.setForeground(Ui.TEXT); row.add(what, BorderLayout.CENTER);
            JLabel n = new JLabel(String.format("%,d", qty)); n.setForeground(Ui.MUTED); n.setFont(FontManager.getRunescapeSmallFont()); row.add(n, BorderLayout.EAST);
            add(Ui.fit(row));
        });
        add(Ui.muted("From your bank, inventory and equipment only.", Ui.WIDTH));
        // A drawn switch, not a checkbox: RuneLite's checkbox was hard to see on this card (2026-11-27).
        final boolean[] automatic = {false};
        JLabel state = new JLabel("Send automatically: Off"); state.setFont(FontManager.getRunescapeSmallFont()); state.setForeground(Ui.MUTED);
        Ui.Switch toggle = new Ui.Switch(false, on -> { automatic[0] = on; state.setText("Send automatically: " + (on ? "On" : "Off")); state.setForeground(on ? Ui.GOOD : Ui.MUTED); });
        toggle.setToolTipText("For the rest of this event only; forgotten on logout or restart.");
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4)); row.setOpaque(false); row.add(toggle); row.add(state);
        add(Ui.fit(row));
        add(Ui.buttons(Ui.primary("Send", () -> actions.bank(eventId, precheckId, automatic[0])), Ui.button("Not now", () -> actions.dismissBank(eventId, precheckId))));
    }

    /** A 38 px bank slot: the item's picture with its count in yellow at the top left, as in the bank. */
    private static JComponent slot(String key, long qty, ItemManager items)
    {
        int id; try { id = Integer.parseInt(key); } catch (NumberFormatException ex) { id = -1; }
        return Pics.slot(id > 0 ? Pics.item(id, 34) : null, 38, qty >= 100000 ? qty / 1000 + "K" : Long.toString(qty));
    }
}
