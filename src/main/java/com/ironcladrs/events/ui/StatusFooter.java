package com.ironcladrs.events.ui;

import com.ironcladrs.events.sync.SessionState;
import java.awt.Component;
import java.time.*;
import javax.swing.*;

/** The timer updates this small label, never rebuilds event/task lists per frame. */
public final class StatusFooter extends JPanel
{
    private final JLabel label;
    private SessionState state;
    private int unsent;
    public StatusFooter(SessionState state, int unsent, Runnable sync)
    {
        this.state = state; this.unsent = unsent; setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(Component.LEFT_ALIGNMENT);
        setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        // Footer (Proposal note 12): a dot and when it last synced, and "What is sent". Sync now is the
        // header's round-arrow button.
        label = Ui.muted("", Ui.WIDTH - 90); label.setIcon(new Dot()); label.setIconTextGap(5);
        JButton sent = Ui.textLink("What is sent", () -> net.runelite.client.util.LinkBrowser.browse("https://ironcladrs.com/privacy#plugin"));
        JPanel row = new JPanel(new java.awt.BorderLayout(6, 0)); row.setOpaque(false); row.add(label, java.awt.BorderLayout.CENTER); row.add(sent, java.awt.BorderLayout.EAST);
        // Text first, then a height that follows it: fixing the height while the label was empty cut the line off.
        update(); add(Ui.grows(row));
    }
    public void state(SessionState state) { this.state = state; update(); }
    public void unsent(int count) { unsent = count; update(); }
    public void update()
    {
        String synced = state.syncedAt == null ? "Not synced yet" : "Synced " + Ui.ago(state.syncedAt, Instant.now());
        String text = "<html>" + synced + (unsent > 0 ? "<br>" + unsent + " waiting to send" : "") + "</html>";
        if (!text.equals(label.getText())) { label.setText(text); revalidate(); }
    }
    /** Green while synced, grey before the first sync. */
    private final class Dot implements Icon
    {
        @Override public int getIconWidth() { return 7; }
        @Override public int getIconHeight() { return 7; }
        @Override public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y)
        {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create(); g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(state.syncedAt == null ? Ui.MUTED : Ui.DONE); g2.fillOval(x, y, 7, 7); g2.dispose();
        }
    }
}
