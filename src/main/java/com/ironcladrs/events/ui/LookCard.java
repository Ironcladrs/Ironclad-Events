package com.ironcladrs.events.ui;

import javax.swing.*;

/**
 * My look in the My claims tab (user, 2026-12-30): one button sends what your character is wearing
 * to the site's Fashionscape, where it stands on your player cards. Shown only while the site has
 * the outfit upload on; nothing is sent until the member presses the button.
 */
public final class LookCard extends JPanel
{
    static final String PAGE = "https://ironcladrs.com/fashionscape";

    public LookCard(String status, Runnable send)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setAlignmentX(LEFT_ALIGNMENT); setOpaque(false);
        add(Ui.muted("Send the outfit you are wearing now. It shows on your event player cards and in Fashionscape on the site.", Ui.CARD_WIDTH));
        Ui.gap(this, 4);
        // One button per row: side by side both names were cut off ("Send my l...", CJ's screenshot, 2026-12-30).
        add(Ui.fit(Ui.primary("Send my look", send))); Ui.gap(this, 4);
        add(Ui.fit(Ui.button("Open Fashionscape", () -> net.runelite.client.util.LinkBrowser.browse(PAGE)))); Ui.gap(this, 4);
        if (status != null && !status.isEmpty()) { add(Ui.text(status, Ui.CARD_WIDTH)); }
    }
}
