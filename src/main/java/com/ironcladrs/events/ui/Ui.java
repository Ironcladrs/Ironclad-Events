package com.ironcladrs.events.ui;

import java.awt.*;
import java.awt.event.*;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import javax.swing.*;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.LinkBrowser;

/**
 * Shared sidebar building blocks. Swing components receive text, never server-supplied HTML or
 * arbitrary browser origins. Glyphs stay inside Latin-1 because the RuneScape fonts lack most symbols,
 * and every colour is paired with a word so status never depends on colour alone.
 */
public final class Ui
{
    private Ui() {}

    // ── Colours ──────────────────────────────────────────────────────────────
    public static final Color TEXT = new Color(220, 220, 220);
    public static final Color MUTED = ColorScheme.LIGHT_GRAY_COLOR;
    public static final Color GOOD = ColorScheme.PROGRESS_COMPLETE_COLOR;
    public static final Color BAD = ColorScheme.PROGRESS_ERROR_COLOR;
    public static final Color ACCENT = ColorScheme.BRAND_ORANGE;
    /** The clan's gold (the helm's trim), for the one main action and the team's own row. */
    public static final Color GOLD = new Color(230, 172, 30);
    public static final Color CARD_EDGE = new Color(60, 60, 60);
    // The 2026-12 redesign (Proposal note 14): RuneLite's greys, one gold for "picked or main",
    // green for done, orange only for waiting on Wise Old Man, and a red text that passes contrast.
    public static final Color BOX_HEAD = new Color(30, 30, 30);
    public static final Color BOX_BODY = new Color(35, 35, 35);
    public static final Color FILL = new Color(60, 60, 60);
    public static final Color EDGE = new Color(120, 120, 120);
    public static final Color DONE = new Color(55, 240, 70);
    public static final Color WAITING = new Color(220, 138, 0);
    public static final Color RED_TEXT = new Color(255, 100, 100);
    public static final Color SILVER = new Color(190, 196, 204);
    public static final Color BRONZE = new Color(196, 128, 72);
    /** Spacing (Proposal note 13), in one place so it can be tuned after a preview. */
    public static final int SIDE = 8, BETWEEN_BOXES = 12, BOX_PAD_V = 8, BOX_PAD_H = 6, ROW_GAP = 8;
    /**
     * Wrapped-text widths in real pixels: the sidebar column, a padded card, and beside a 36 px item picture.
     * Swing's HTML renderer scales CSS px by 1.3, so {@link #css} converts before writing the style.
     */
    public static final int WIDTH = 190, CARD_WIDTH = 180, BESIDE_ICON = 150;
    public static int css(int pixels) { return pixels * 10 / 13; }

    // ── Text ─────────────────────────────────────────────────────────────────
    public static String html(String text)
    { return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    public static String plain(String text) { return text == null ? "" : dashes(text).replace('<', '‹').replace('>', '›'); }
    /** The RuneScape fonts have no en or em dash (they drew as a box, 2026-12-09), so both become a hyphen. */
    static String dashes(String text) { return text.replace('\u2013', '-').replace('\u2014', '-'); }
    private static String bounded(String text)
    { return text == null ? "" : dashes(text.substring(0, Math.min(1000, text.length()))).replace('’', '\'').replace('‘', '\''); }

    public static JLabel name(String text)
    {
        String safe = plain(text); JLabel label = new JLabel(safe.length() > 32 ? safe.substring(0, 31) + "…" : safe);
        label.setToolTipText("<html>" + html(safe) + "</html>"); label.setAlignmentX(Component.LEFT_ALIGNMENT); return label;
    }
    public static JLabel text(String text) { return text(text, WIDTH); }
    public static JLabel text(String text, int width)
    {
        String value = bounded(text);
        JLabel label = new JLabel("<html><body style='width:" + css(width) + "px'>" + html(value) + "</body></html>");
        // The text is shown wrapped in full, so no tooltip repeating it (it ran off the panel as one long line).
        // Only text cut at 1,000 characters keeps one, wrapped.
        if (text != null && text.length() > 1000) { label.setToolTipText("<html><body style='width:220px'>" + html(dashes(text.substring(0, Math.min(4000, text.length())))) + "</body></html>"); }
        label.setAlignmentX(Component.LEFT_ALIGNMENT); label.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0)); return label;
    }
    /**
     * Wrapped text that measures itself at the width it is actually given, so it never needs a guessed width
     * and is never cut off when the game's font or the sidebar is narrower than expected. `hint` is the width
     * used only before the first layout.
     */
    public static final class Wrap extends JLabel
    {
        private final int hint;
        public Wrap(String text, int hint)
        {
            super("<html>" + html(bounded(text)) + "</html>"); this.hint = hint;
            setAlignmentX(Component.LEFT_ALIGNMENT); setVerticalAlignment(SwingConstants.TOP); setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        }
        @Override public Dimension getPreferredSize()
        {
            javax.swing.text.View view = (javax.swing.text.View) getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey);
            if (view == null) { return super.getPreferredSize(); }
            Insets in = getInsets(); int width = Math.max(20, (getWidth() > 0 ? getWidth() : hint) - in.left - in.right);
            view.setSize(width, 0);
            return new Dimension(width + in.left + in.right, (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS)) + in.top + in.bottom);
        }
        @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public void setBounds(int x, int y, int w, int h)
        {
            int old = getWidth(); super.setBounds(x, y, w, h);
            // A new width means a new height: lay the parents out again once this pass is over.
            if (old != w) { SwingUtilities.invokeLater(this::revalidate); }
        }
    }
    /** A column whose height always follows its content (Ui.fit fixes it once, when built). */
    public static JPanel grows(JPanel panel)
    {
        JPanel holder = new JPanel(new BorderLayout())
        {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        holder.setOpaque(false); holder.setAlignmentX(Component.LEFT_ALIGNMENT); holder.add(panel, BorderLayout.CENTER); return holder;
    }
    /** New words for a label made by text(), wrapped at the same width. */
    public static void retext(JLabel label, String text, int width) { label.setText("<html><body style='width:" + css(width) + "px'>" + html(bounded(text)) + "</body></html>"); }
    public static JLabel muted(String text, int width) { JLabel label = text(text, width); label.setForeground(MUTED); return label; }
    public static JLabel bold(String text, int width)
    { JLabel label = text(text, width); label.setFont(FontManager.getRunescapeBoldFont()); label.setForeground(Color.WHITE); return label; }

    // ── Layout ───────────────────────────────────────────────────────────────
    public static JPanel column()
    {
        JPanel result = new JPanel(); result.setLayout(new BoxLayout(result, BoxLayout.Y_AXIS));
        result.setBackground(ColorScheme.DARK_GRAY_COLOR); result.setAlignmentX(Component.LEFT_ALIGNMENT); return result;
    }
    /** One box level: a darker panel for a thing read as a unit (the event, the team, a precheck). */
    public static JPanel card()
    {
        JPanel card = column(); card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        card.setBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8)); return card;
    }
    public static void gap(JPanel parent, int height) { parent.add(Box.createVerticalStrut(height)); }
    /** Stops BoxLayout from stretching a row taller than its content. */
    public static <T extends JComponent> T fit(T component)
    {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height)); return component;
    }
    /** Name on the left, value on the right, on one line. */
    public static JPanel row(String left, String right, boolean strong)
    {
        JPanel row = new JPanel(new BorderLayout(6, 0)); row.setOpaque(false);
        JLabel name = name(left), value = new JLabel(plain(right));
        name.setForeground(strong ? Color.WHITE : TEXT); value.setForeground(strong ? Color.WHITE : MUTED);
        if (strong) { name.setFont(FontManager.getRunescapeBoldFont()); value.setFont(FontManager.getRunescapeBoldFont()); }
        row.add(name, BorderLayout.CENTER); row.add(value, BorderLayout.EAST);
        row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0)); return fit(row);
    }
    /** Buttons side by side, sharing the width. */
    public static JPanel buttons(JButton... buttons)
    {
        JPanel row = new JPanel(new GridLayout(1, buttons.length, 4, 0)); row.setOpaque(false);
        for (JButton button : buttons) { row.add(button); }
        return fit(row);
    }

    // ── Headings and sections ────────────────────────────────────────────────
    public static void heading(JPanel parent, String label)
    {
        JLabel title = name(label); title.setFont(FontManager.getRunescapeBoldFont()); title.setForeground(Color.WHITE);
        gap(parent, 8); parent.add(title); gap(parent, 2);
    }
    /**
     * A titled section that folds open and shut. Folding only hides the body, so it never rebuilds lists;
     * the closed set lives on the panel, so a section stays as the member left it after each sync.
     */
    public static JPanel section(JPanel parent, String key, String title, Set<String> closed) { return section(parent, key, title, null, closed); }
    /** A titled section that folds open and shut; `count` ("2 of 16") sits on the right of the bar. */
    public static JPanel section(JPanel parent, String key, String title, String count, Set<String> closed) { return section(parent, key, title, count, MUTED, closed); }
    /**
     * A box (Proposal note 13): a 30 px header in the darkest grey with a fold arrow and a count on the
     * right (gold when it asks for something), over a body in the box grey with 8 px padding and rows.
     */
    public static JPanel section(JPanel parent, String key, String title, String count, Color countColor, Set<String> closed)
    {
        JPanel body = column(); body.setOpaque(true); body.setBackground(BOX_BODY); body.setBorder(BorderFactory.createEmptyBorder(BOX_PAD_V, BOX_PAD_H, BOX_PAD_V, BOX_PAD_H));
        JButton header = new JButton(); header.setLayout(new BorderLayout(6, 0));
        JLabel name = new JLabel(plain(title)); name.setFont(FontManager.getRunescapeBoldFont()); name.setForeground(Color.WHITE);
        JLabel right = new JLabel(count == null ? "" : plain(count)); right.setFont(FontManager.getRunescapeSmallFont()); right.setForeground(countColor == null ? MUTED : countColor);
        header.add(name, BorderLayout.CENTER); header.add(right, BorderLayout.EAST);
        header.setContentAreaFilled(false); header.setOpaque(true); header.setBackground(BOX_HEAD); header.setFocusPainted(false);
        header.setBorder(BorderFactory.createEmptyBorder(7, 6, 7, 7)); header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        header.getAccessibleContext().setAccessibleName(plain(title));
        Runnable paint = () -> {
            boolean open = !closed.contains(key);
            name.setIcon(new Chevron(open)); header.setToolTipText(open ? "Hide" : "Show"); body.setVisible(open);
        };
        header.addActionListener(event -> {
            if (!closed.remove(key)) { closed.add(key); }
            paint.run(); parent.revalidate(); parent.repaint();
        });
        header.addMouseListener(new MouseAdapter()
        {
            @Override public void mouseEntered(MouseEvent e) { header.setBackground(ColorScheme.DARK_GRAY_HOVER_COLOR); }
            @Override public void mouseExited(MouseEvent e) { header.setBackground(BOX_HEAD); }
        });
        paint.run(); gap(parent, BETWEEN_BOXES); parent.add(fit(header)); parent.add(body); return body;
    }

    /**
     * A small fold-open row inside a box (Domination's kingdoms, user 2026-12-09: "small drop down menus
     * for territories"): arrow, name, a tag on the right, a line under it; shut until opened. Its open
     * state lives in the same set as the boxes, as "open:" + key, so a sync never folds it again.
     */
    public static JPanel fold(JPanel parent, String key, String title, JComponent tag, String line, Set<String> closed, java.util.function.Consumer<JPanel> fill)
    {
        String openKey = "open:" + key;
        JPanel wrap = column(); wrap.setOpaque(false);
        JPanel body = column(); body.setOpaque(true); body.setBackground(BOX_HEAD); body.setBorder(BorderFactory.createEmptyBorder(4, 16, 6, 4));
        JButton head = new JButton(); head.setLayout(new BorderLayout(6, 0));
        JLabel name = new JLabel(plain(title)); name.setForeground(Color.WHITE); name.setFont(FontManager.getRunescapeFont());
        head.add(name, BorderLayout.CENTER); if (tag != null) { head.add(tag, BorderLayout.EAST); }
        head.setContentAreaFilled(false); head.setOpaque(false); head.setFocusPainted(false); head.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        head.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JLabel under = line == null || line.isEmpty() ? null : muted(line, WIDTH - 16);
        if (under != null) { under.setBorder(BorderFactory.createEmptyBorder(0, 16, 2, 0)); }
        // The rows are built the first time the fold opens, not on every redraw: a Domination map is
        // about 75 territories, nearly all shut (CJ, 2027-01-01: "its also just slowing my computer down").
        boolean[] filled = {false};
        Runnable paint = () -> {
            boolean open = closed.contains(openKey);
            if (open && !filled[0]) { filled[0] = true; fill.accept(body); }
            name.setIcon(new Chevron(open)); name.setIconTextGap(6); body.setVisible(open);
            head.getAccessibleContext().setAccessibleName(plain(title) + (open ? ", open" : ", shut")); head.setToolTipText(open ? "Hide territories" : "Show territories");
        };
        head.addActionListener(e -> { if (!closed.remove(openKey)) { closed.add(openKey); } paint.run(); parent.revalidate(); parent.repaint(); });
        paint.run(); wrap.add(fit(head)); if (under != null) { wrap.add(under); } wrap.add(body); parent.add(wrap); return body;
    }

    /** A drawn icon button (Sync, open site, screenshot), 22 or 26 px, with a tooltip and a screen-reader name. */
    public static JButton icon(Icon glyph, int size, String name, Runnable action)
    {
        JButton b = new JButton(glyph); b.setPreferredSize(new Dimension(size, size)); b.setMaximumSize(b.getPreferredSize()); b.setMinimumSize(b.getPreferredSize());
        b.setFocusPainted(false); b.setContentAreaFilled(false); b.setOpaque(true); b.setBackground(FILL);
        b.setBorder(BorderFactory.createLineBorder(EDGE)); b.setToolTipText(name); b.getAccessibleContext().setAccessibleName(name);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addMouseListener(new MouseAdapter()
        {
            @Override public void mouseEntered(MouseEvent e) { b.setBackground(ColorScheme.DARK_GRAY_HOVER_COLOR); }
            @Override public void mouseExited(MouseEvent e) { b.setBackground(FILL); }
        });
        b.addFocusListener(new FocusAdapter()
        {
            @Override public void focusGained(FocusEvent e) { b.setBorder(BorderFactory.createLineBorder(Color.WHITE)); }
            @Override public void focusLost(FocusEvent e) { b.setBorder(BorderFactory.createLineBorder(EDGE)); }
        });
        b.addActionListener(e -> action.run()); return b;
    }
    /**
     * Line glyphs drawn in code (no image files): the icon buttons (sync, open site, camera), the search
     * box's magnifier, and the three tab icons (Proposal note 2: a flag for Event, two people for My team,
     * a list for My claims). `color` dims the icon of a tab that isn't open.
     */
    public static final class Glyph implements Icon
    {
        public enum Kind { SYNC, OPEN, CAMERA, SEARCH }
        private final Kind kind; private final Color color; private final int size;
        public Glyph(Kind kind) { this(kind, Color.WHITE, 14); }
        public Glyph(Kind kind, Color color, int size) { this.kind = kind; this.color = color; this.size = size; }
        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y); g2.scale(size / 14.0, size / 14.0);
            g2.setColor(color); g2.setStroke(new BasicStroke(1.4f));
            switch (kind)
            {
                case SYNC: g2.drawArc(2, 2, 10, 10, 40, 290); g2.drawPolyline(new int[]{11, 11, 8}, new int[]{1, 4, 4}, 3); break;
                case OPEN: g2.drawPolyline(new int[]{8, 12, 12}, new int[]{2, 2, 6}, 3); g2.drawLine(12, 2, 6, 8); g2.drawPolyline(new int[]{10, 10, 2, 2, 5}, new int[]{9, 12, 12, 4, 4}, 5); break;
                case CAMERA: g2.drawRect(1, 4, 12, 8); g2.drawPolyline(new int[]{4, 5, 9, 10}, new int[]{4, 2, 2, 4}, 4); g2.drawOval(5, 6, 4, 4); break;
                default: g2.drawOval(1, 1, 8, 8); g2.drawLine(8, 8, 12, 12); break;
            }
            g2.dispose();
        }
    }
    /** A claim's or precheck's state as a symbol, so status never rests on colour alone: tick, clock or cross. */
    public static final class Mark implements Icon
    {
        public enum Kind { DONE, WAITING, DENIED }
        private final Kind kind;
        public Mark(Kind kind) { this.kind = kind; }
        @Override public int getIconWidth() { return 11; }
        @Override public int getIconHeight() { return 11; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y); g2.setColor(kind == Kind.DONE ? DONE : kind == Kind.WAITING ? WAITING : RED_TEXT); g2.fillOval(0, 0, 11, 11);
            g2.setColor(BOX_HEAD); g2.setStroke(new BasicStroke(1.6f));
            if (kind == Kind.DONE) { g2.drawPolyline(new int[]{3, 5, 8}, new int[]{6, 8, 3}, 3); }
            else if (kind == Kind.WAITING) { g2.drawPolyline(new int[]{5, 5, 8}, new int[]{2, 6, 6}, 3); }
            else { g2.drawLine(3, 3, 8, 8); g2.drawLine(8, 3, 3, 8); }
            g2.dispose();
        }
    }
    /** A claim status word ("approved", "pending", "denied") as its mark. */
    public static Mark.Kind markOf(String status)
    { return "approved".equals(status) ? Mark.Kind.DONE : "denied".equals(status) || "rejected".equals(status) ? Mark.Kind.DENIED : Mark.Kind.WAITING; }

    /**
     * One choice of a few side by side (Board / List, On it / Done / Can't, All / Pending / Denied): the
     * picked one is lighter with a gold edge and bold text, and says so to screen readers.
     */
    public static JButton seg(String text, boolean on, Runnable action)
    {
        JButton b = new JButton(plain(text)); b.setFocusPainted(false); b.setContentAreaFilled(false); b.setOpaque(true);
        segOn(b, on); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run()); return b;
    }
    /** Shows a segment button as chosen or not, at once, without waiting for the next sync. */
    public static void segOn(JButton b, boolean on)
    {
        b.setBackground(on ? FILL : BOX_HEAD); b.setForeground(on ? Color.WHITE : MUTED);
        b.setFont(on ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
        b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(on ? GOLD : CARD_EDGE), BorderFactory.createEmptyBorder(5, 2, 5, 2)));
        b.getAccessibleContext().setAccessibleName(b.getText() + (on ? ", chosen" : ""));
    }
    /** A row of segment buttons sharing the width. */
    public static JPanel segs(JButton... parts)
    {
        JPanel row = new JPanel(new GridLayout(1, parts.length, 3, 0)); row.setOpaque(false);
        for (JButton part : parts) { row.add(part); }
        return fit(row);
    }
    /** A search box with the magnifier inside and a hint while empty (RuneLite's look draws the hint). */
    public static JPanel searchBox(JTextField field, String hint)
    {
        field.putClientProperty("JTextField.placeholderText", hint); field.getAccessibleContext().setAccessibleName(hint);
        field.setBackground(BOX_HEAD); field.setForeground(Color.WHITE); field.setCaretColor(Color.WHITE); field.setBorder(BorderFactory.createEmptyBorder(3, 2, 3, 2));
        JPanel box = new JPanel(new BorderLayout(5, 0)); box.setOpaque(true); box.setBackground(BOX_HEAD);
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE), BorderFactory.createEmptyBorder(0, 6, 0, 4)));
        box.add(new JLabel(new Glyph(Glyph.Kind.SEARCH, MUTED, 14)), BorderLayout.WEST); box.add(field, BorderLayout.CENTER);
        return fit(box);
    }
    /** A plain text field in the box style, with a hint while empty. */
    public static JTextField searchField(JTextField field, String hint)
    {
        field.putClientProperty("JTextField.placeholderText", hint); field.getAccessibleContext().setAccessibleName(hint);
        field.setBackground(BOX_HEAD); field.setForeground(Color.WHITE); field.setCaretColor(Color.WHITE);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(EDGE), BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        return fit(field);
    }
    /** A plain underlined text link inside a box ("Open board on site", "Show all 25"). */
    public static JButton textLink(String text, Runnable action)
    {
        JButton b = new JButton("<html><u>" + html(plain(text)) + "</u></html>"); b.setFocusPainted(true); b.setContentAreaFilled(false); b.setOpaque(false);
        b.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0)); b.setForeground(Color.WHITE); b.setFont(FontManager.getRunescapeSmallFont());
        b.setHorizontalAlignment(SwingConstants.LEFT); b.setAlignmentX(Component.LEFT_ALIGNMENT); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.getAccessibleContext().setAccessibleName(plain(text)); b.addActionListener(e -> action.run()); return b;
    }
    /** A clan-site link as an underlined text link; nothing for any other address. */
    public static void textLink(JPanel parent, String text, String url)
    { if (allowedLink(url)) { parent.add(fit(textLink(text, () -> LinkBrowser.browse(url)))); } }
    /** A filled bar on the redesign's track grey: `fraction` in `fill`, 5 px tall. */
    public static JComponent track(double fraction, Color fill)
    {
        double f = Double.isNaN(fraction) ? 0 : Math.max(0, Math.min(1, fraction));
        JComponent bar = new JComponent()
        {
            @Override protected void paintComponent(Graphics g)
            {
                g.setColor(FILL); g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(fill); g.fillRect(0, 0, (int) Math.round(getWidth() * f), getHeight());
            }
        };
        bar.setPreferredSize(new Dimension(10, 5)); bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 5)); bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setToolTipText(Math.round(f * 100) + "%"); return bar;
    }
    /** The first number in a score text ("34 points", "14/25") → 34, or NaN. */
    public static double leading(String text)
    {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("-?\\d[\\d,]*(?:\\.\\d+)?").matcher(text == null ? "" : text);
        return m.find() ? Double.parseDouble(m.group().replace(",", "")) : Double.NaN;
    }

    // ── Drawn shapes (the RuneScape fonts have no symbols) ───────────────────
    /** A small triangle: pointing down when open, right when shut. */
    public static final class Chevron implements Icon
    {
        private final boolean open;
        public Chevron(boolean open) { this.open = open; }
        @Override public int getIconWidth() { return 10; }
        @Override public int getIconHeight() { return 10; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g2.setColor(MUTED);
            Polygon p = open ? new Polygon(new int[]{x + 1, x + 9, x + 5}, new int[]{y + 3, y + 3, y + 8}, 3) : new Polygon(new int[]{x + 3, x + 8, x + 3}, new int[]{y + 1, y + 5, y + 9}, 3);
            g2.fill(p); g2.dispose();
        }
    }
    /** A task's state: a green tick in a filled circle when done, an empty ring when open. */
    public static final class StateDot implements Icon
    {
        private final boolean done;
        public StateDot(boolean done) { this.done = done; }
        @Override public int getIconWidth() { return 12; }
        @Override public int getIconHeight() { return 12; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (done)
            {
                g2.setColor(GOOD); g2.fillOval(x, y, 11, 11); g2.setColor(ColorScheme.DARKER_GRAY_COLOR); g2.setStroke(new BasicStroke(1.8f));
                g2.drawPolyline(new int[]{x + 3, x + 5, x + 8}, new int[]{y + 6, y + 8, y + 3}, 3);
            }
            else { g2.setColor(ColorScheme.MEDIUM_GRAY_COLOR.brighter()); g2.setStroke(new BasicStroke(1.4f)); g2.drawOval(x + 1, y + 1, 9, 9); }
            g2.dispose();
        }
    }
    /** A thin bar: `fraction` of it filled in `fill`. */
    public static JComponent bar(double fraction, Color fill)
    {
        double f = Double.isNaN(fraction) ? 0 : Math.max(0, Math.min(1, fraction));
        JComponent bar = new JComponent()
        {
            @Override protected void paintComponent(Graphics g)
            {
                g.setColor(ColorScheme.DARK_GRAY_COLOR); g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(fill); g.fillRect(0, 0, (int) Math.round(getWidth() * f), getHeight());
            }
        };
        bar.setPreferredSize(new Dimension(10, 5)); bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 5)); bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setToolTipText(Math.round(f * 100) + "%");
        return bar;
    }
    /** "3 of 16" / "3/16" in a score text → 3/16, or NaN. */
    public static double fraction(String text)
    {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d[\\d,]*)\\s*(?:of|/)\\s*(\\d[\\d,]*)").matcher(text == null ? "" : text);
        if (!m.find()) { return Double.NaN; }
        double have = Double.parseDouble(m.group(1).replace(",", "")), need = Double.parseDouble(m.group(2).replace(",", ""));
        return need <= 0 ? Double.NaN : have / need;
    }
    /** A small rounded tag ("Bingo", "Live") in a colour, with its word always written. */
    public static JLabel pill(String text, Color color)
    {
        // Drawn by hand: the RuneScape font keeps room under its letters, so Swing's own centring sat the word
        // low in the outline (2026-12-09). The icon and the letters' ink are centred instead.
        JLabel label = new JLabel(plain(text))
        {
            @Override public Dimension getPreferredSize()
            {
                FontMetrics fm = getFontMetrics(getFont()); Icon icon = getIcon();
                int w = 12 + fm.stringWidth(getText()) + (icon == null ? 0 : icon.getIconWidth() + getIconTextGap());
                int h = Math.max(15, icon == null ? 0 : icon.getIconHeight() + 4);
                return new Dimension(w, h);
            }
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override public Dimension getMaximumSize() { return getPreferredSize(); }
            @Override protected void paintComponent(Graphics g)
            {
                Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 45)); g2.fillRoundRect(0, 0, w - 1, h - 1, 8, 8);
                g2.setColor(color); g2.drawRoundRect(0, 0, w - 1, h - 1, 8, 8);
                int x = 6; Icon icon = getIcon();
                if (icon != null) { icon.paintIcon(this, g2, x, (h - icon.getIconHeight()) / 2); x += icon.getIconWidth() + getIconTextGap(); }
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
                g2.setFont(getFont()); g2.setColor(getForeground());
                int[] ink = ink(getFont(), getText(), g2.getRenderingHints());
                int baseline = (h - (ink[1] - ink[0] + 1)) / 2 - ink[0];
                g2.drawString(getText(), x, baseline); g2.dispose();
            }
        };
        label.setFont(FontManager.getRunescapeSmallFont()); label.setForeground(color.brighter()); return label;
    }
    private static final java.util.Map<String, int[]> INK = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * The rows a word's letters really cover, as {top, bottom} relative to the baseline, found by drawing it
     * once: the font's own measurements put RuneScape letters a pixel or two low in a tag (2026-12-09).
     */
    static int[] ink(Font font, String text, java.util.Map<?, ?> hints)
    {
        // Measured with the same text smoothing the panel paints with: RuneLite's differs from a blank image's.
        Object aa = hints.get(RenderingHints.KEY_TEXT_ANTIALIASING), fm0 = hints.get(RenderingHints.KEY_FRACTIONALMETRICS);
        return INK.computeIfAbsent(font.getName() + font.getSize() + "|" + aa + "|" + fm0 + "|" + text, k -> {
            java.awt.image.BufferedImage probe = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D pg = probe.createGraphics(); FontMetrics fm = pg.getFontMetrics(font); pg.dispose();
            int w = Math.max(1, fm.stringWidth(text) + 4), h = fm.getAscent() + fm.getDescent() + 4, base = fm.getAscent() + 2;
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics(); g.addRenderingHints(hints); g.setFont(font); g.setColor(Color.WHITE); g.drawString(text, 2, base); g.dispose();
            int top = -1, bottom = -1;
            for (int y = 0; y < h; y++) { for (int x = 0; x < w; x++) { if ((img.getRGB(x, y) >>> 24) > 100) { if (top < 0) { top = y; } bottom = y; break; } } }
            return top < 0 ? new int[]{-fm.getAscent(), 0} : new int[]{top - base, bottom - base};
        });
    }
    /** Tags or small parts side by side on one line. */
    public static JPanel line(JComponent... parts)
    {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)); row.setOpaque(false);
        for (JComponent part : parts) { if (part != null) { row.add(part); } }
        row.setBorder(BorderFactory.createEmptyBorder(0, -4, 0, 0)); return fit(row);
    }
    /** An on/off switch drawn in RuneLite's colours; the label beside it always says On or Off. */
    public static final class Switch extends JComponent
    {
        private boolean on;
        public Switch(boolean on, java.util.function.Consumer<Boolean> changed)
        {
            this.on = on; setPreferredSize(new Dimension(30, 16)); setMaximumSize(getPreferredSize()); setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); setToolTipText(on ? "On" : "Off");
            Runnable flip = () -> { this.on = !this.on; setToolTipText(this.on ? "On" : "Off"); repaint(); changed.accept(this.on); };
            addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { flip.run(); } });
            addKeyListener(new KeyAdapter() { @Override public void keyPressed(KeyEvent e) { if (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER) { flip.run(); } } });
            addFocusListener(new FocusAdapter() { @Override public void focusGained(FocusEvent e) { repaint(); } @Override public void focusLost(FocusEvent e) { repaint(); } });
        }
        @Override protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(on ? GOOD.darker() : ColorScheme.MEDIUM_GRAY_COLOR); g2.fillRoundRect(0, 2, 28, 12, 12, 12);
            // Off still has to look clickable on a dark card (2026-11-27), so it gets a gold outline.
            if (isFocusOwner() || !on) { g2.setColor(isFocusOwner() ? Color.WHITE : GOLD); g2.drawRoundRect(0, 2, 28, 12, 12, 12); }
            g2.setColor(on ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR); g2.fillOval(on ? 15 : 1, 1, 14, 14); g2.dispose();
        }
    }

    // ── Buttons and links ────────────────────────────────────────────────────
    public static JButton button(String text, Runnable action) { return styled(new JButton(plain(text)), action, false); }
    /**
     * The one main action on a screen: dark fill, gold outline and gold text. Not a gold fill: RuneLite's
     * look-and-feel can repaint button text light, which vanished on gold in the client (2026-11-27).
     */
    public static JButton primary(String text, Runnable action) { return styled(new JButton(plain(text)), action, true); }
    /** Flat buttons in RuneLite's own greys, with a hover shade and a visible keyboard focus ring. */
    private static JButton styled(JButton button, Runnable action, boolean main)
    {
        Color base = main ? ColorScheme.DARKER_GRAY_COLOR : ColorScheme.DARKER_GRAY_COLOR.brighter(), hover = ColorScheme.DARK_GRAY_HOVER_COLOR;
        button.setAlignmentX(Component.LEFT_ALIGNMENT); button.setFocusPainted(false); button.setContentAreaFilled(false); button.setOpaque(true);
        button.setBackground(base); button.setForeground(main ? GOLD : Color.WHITE); button.setFont(main ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(main ? GOLD : ColorScheme.MEDIUM_GRAY_COLOR, main ? 2 : 1), BorderFactory.createEmptyBorder(main ? 4 : 5, 8, main ? 4 : 5, 8)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter()
        {
            @Override public void mouseEntered(MouseEvent e) { if (button.isEnabled()) { button.setBackground(hover); } }
            @Override public void mouseExited(MouseEvent e) { button.setBackground(base); }
        });
        button.addFocusListener(new FocusAdapter()
        {
            @Override public void focusGained(FocusEvent e) { button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Color.WHITE, main ? 2 : 1), BorderFactory.createEmptyBorder(main ? 4 : 5, 8, main ? 4 : 5, 8))); }
            @Override public void focusLost(FocusEvent e) { button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(main ? GOLD : ColorScheme.MEDIUM_GRAY_COLOR, main ? 2 : 1), BorderFactory.createEmptyBorder(main ? 4 : 5, 8, main ? 4 : 5, 8))); }
        });
        button.addActionListener(event -> action.run()); return button;
    }
    public static boolean allowedLink(String url)
    {
        try { URI uri = URI.create(url); return "https".equalsIgnoreCase(uri.getScheme()) && "ironcladrs.com".equalsIgnoreCase(uri.getHost()) && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443); }
        catch (RuntimeException ex) { return false; }
    }
    public static void link(JPanel parent, String label, String url)
    { if (allowedLink(url)) { parent.add(fit(button(label, () -> LinkBrowser.browse(url)))); } }
    /** Makes a label open a clan link when clicked or activated from the keyboard. */
    public static JLabel linked(JLabel label, String url)
    {
        if (!allowedLink(url)) { return label; }
        label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); label.setFocusable(true);
        label.setToolTipText("Open on ironcladrs.com");
        label.addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { LinkBrowser.browse(url); } });
        label.addKeyListener(new KeyAdapter()
        { @Override public void keyPressed(KeyEvent e) { if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) { LinkBrowser.browse(url); } } });
        return label;
    }

    // ── Status words and times ───────────────────────────────────────────────
    /** A claim or precheck status as a word in its colour. */
    public static JLabel status(String status)
    {
        String word = status == null ? "" : status.equals("pending") ? "waiting" : status;
        JLabel label = new JLabel(word.isEmpty() ? "" : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        label.setFont(FontManager.getRunescapeBoldFont());
        label.setForeground(word.equals("approved") ? GOOD : word.equals("denied") ? BAD : ACCENT); return label;
    }
    /** "2d 4h", "3h 12m" or "12m". */
    public static String span(long minutes)
    {
        long m = Math.max(0, minutes), days = m / 1440, hours = (m % 1440) / 60;
        return days > 0 ? days + "d " + hours + "h" : hours > 0 ? hours + "h " + m % 60 + "m" : m % 60 + "m";
    }
    /** "just now", "4 min ago", "2 h ago". */
    public static String ago(Instant then, Instant now)
    {
        // Hours only for today; then Yesterday, days, and a date for anything older (2026-12-09: "3126 h ago").
        long seconds = Math.max(0, Duration.between(then, now).getSeconds());
        if (seconds < 60) { return "just now"; }
        if (seconds < 3600) { return seconds / 60 + " min ago"; }
        if (seconds < 86400) { return seconds / 3600 + " h ago"; }
        if (seconds < 2 * 86400) { return "Yesterday"; }
        if (seconds < 14 * 86400) { return seconds / 86400 + " days ago"; }
        java.time.ZonedDateTime when = then.atZone(java.time.ZoneId.systemDefault());
        return when.format(java.time.format.DateTimeFormatter.ofPattern(when.getYear() == now.atZone(java.time.ZoneId.systemDefault()).getYear() ? "d MMM" : "d MMM yyyy", java.util.Locale.ENGLISH));
    }
}
