package com.ironcladrs.events.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import javax.swing.*;
import net.runelite.api.Skill;

/**
 * Game pictures for the panel (the design canvas puts "item pictures throughout"): items, sprites and
 * skill icons, each drawn into a fixed square so rows line up before the picture has loaded. The plugin
 * hands over its managers while it runs ({@link #use}); without them (tests, the preview) pictures are
 * simply empty squares.
 */
public final class Pics
{
    private Pics() {}

    /** Where pictures come from. Callbacks may arrive on any thread. */
    public interface Source
    {
        void item(int id, Consumer<BufferedImage> got);
        void sprite(int id, Consumer<BufferedImage> got);
        BufferedImage skill(Skill skill);
    }
    private static volatile Source source;
    /** Set while the plugin runs; null when it stops. */
    public static void use(Source s) { source = s; }

    /** A picture fitted into a square, kept sharp; it repaints whatever showed it once it loads. */
    public static final class Pic implements Icon
    {
        private final int box; private volatile Image image; private volatile Component owner; private float alpha = 1f;
        Pic(int box) { this.box = box; }
        Pic dim(float a) { alpha = a; return this; }
        void set(Image picture) { image = picture; SwingUtilities.invokeLater(() -> { Component c = owner; if (c != null) { c.repaint(); } }); }
        boolean loaded() { return image != null; }
        @Override public int getIconWidth() { return box; }
        @Override public int getIconHeight() { return box; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y)
        {
            owner = c; Image picture = image; if (picture == null) { return; }
            int w = picture.getWidth(null), h = picture.getHeight(null); if (w <= 0 || h <= 0) { return; }
            double scale = Math.min(1.0, Math.min((double) box / w, (double) box / h)); int dw = Math.max(1, (int) (w * scale)), dh = Math.max(1, (int) (h * scale));
            Graphics2D g2 = (Graphics2D) g.create(); g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            if (alpha < 1f) { g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)); }
            g2.drawImage(picture, x + (box - dw) / 2, y + (box - dh) / 2, dw, dh, null); g2.dispose();
        }
    }

    /** An item's inventory picture. */
    public static Pic item(int id, int box)
    {
        Pic pic = new Pic(box); Source s = source;
        if (s != null && id > 0 && id < 100000) { try { s.item(id, pic::set); } catch (RuntimeException ignored) { /* A picture is optional. */ } }
        return pic;
    }
    /** A game sprite by its gameval id (frame 0). */
    public static Pic sprite(int id, int box)
    {
        Pic pic = new Pic(box); Source s = source;
        if (s != null) { try { s.sprite(id, image -> { if (image != null) { pic.set(image); } }); } catch (RuntimeException ignored) { /* optional */ } }
        return pic;
    }
    /** A skill's icon from a metric name ("fishing", "runecrafting"), or null when it isn't a skill. */
    public static Pic skill(String metric, int box)
    {
        Skill skill = skillOf(metric); if (skill == null) { return null; }
        Pic pic = new Pic(box); Source s = source;
        if (s != null) { try { BufferedImage image = s.skill(skill); if (image != null) { pic.image = image; } } catch (RuntimeException ignored) { /* optional */ } }
        return pic;
    }
    /** Minigames named without their skill, for precheck and task pictures. */
    private static final String[][] MINIGAMES = {
        {"guardians of the rift", "RUNECRAFT"}, {"rewards guardian", "RUNECRAFT"}, {"giants foundry", "SMITHING"}, {"giants' foundry", "SMITHING"},
        {"mahogany homes", "CONSTRUCTION"}, {"tempoross", "FISHING"}, {"fishing trawler", "FISHING"}, {"wintertodt", "FIREMAKING"},
        {"hallowed sepulchre", "AGILITY"}, {"pyramid plunder", "THIEVING"}, {"volcanic mine", "MINING"}, {"motherlode", "MINING"},
        {"zalcano", "MINING"}, {"tithe farm", "FARMING"}, {"brimhaven", "AGILITY"}};
    /** The skill a line of text is about: a minigame it names, else the first skill word in it. Null for none. */
    public static Pic skillIn(String text, int box)
    {
        String lower = text == null ? "" : text.toLowerCase();
        for (String[] m : MINIGAMES) { if (lower.contains(m[0])) { return skill(m[1], box); } }
        for (String word : lower.split("[^a-z]+")) { Pic pic = skill(word, box); if (pic != null) { return pic; } }
        return null;
    }
    static Skill skillOf(String metric)
    {
        String key = metric == null ? "" : metric.trim().toUpperCase().replace(' ', '_').replaceFirst("_XP$", "");
        if (key.equals("RUNECRAFTING")) { key = "RUNECRAFT"; }
        try { return key.isEmpty() ? null : Skill.valueOf(key); } catch (IllegalArgumentException ex) { return null; }
    }

    /** A fixed-size label holding a picture, centred. */
    public static JLabel label(Icon icon, int width, int height)
    {
        JLabel label = new JLabel("", icon, SwingConstants.CENTER); Dimension d = new Dimension(width, height);
        label.setPreferredSize(d); label.setMinimumSize(d); label.setMaximumSize(d);
        label.setHorizontalAlignment(SwingConstants.CENTER); label.setVerticalAlignment(SwingConstants.CENTER); return label;
    }
    /** The 38 px inventory slot: dark square, grey edge, picture in the middle, an optional yellow quantity top left. */
    public static JComponent slot(Icon icon, int size, String quantity)
    {
        JPanel slot = new JPanel(null)
        {
            @Override protected void paintComponent(Graphics g)
            {
                g.setColor(Ui.BOX_HEAD); g.fillRect(0, 0, getWidth(), getHeight()); g.setColor(Ui.FILL); g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
                if (icon != null) { icon.paintIcon(this, g, (getWidth() - icon.getIconWidth()) / 2, (getHeight() - icon.getIconHeight()) / 2); }
                if (quantity != null && !quantity.isEmpty())
                {
                    g.setFont(net.runelite.client.ui.FontManager.getRunescapeSmallFont()); int base = 2 + g.getFontMetrics().getAscent() - 2;
                    g.setColor(Color.BLACK); g.drawString(quantity, 3, base + 1); g.setColor(Color.YELLOW); g.drawString(quantity, 2, base);
                }
            }
        };
        Dimension d = new Dimension(size, size); slot.setPreferredSize(d); slot.setMinimumSize(d); slot.setMaximumSize(d); slot.setOpaque(false);
        return slot;
    }

    /** A task's first item, or -1. */
    public static int firstItem(JsonObject task)
    {
        JsonArray ids = Json.array(task, "itemIds");
        for (JsonElement e : ids) { try { int id = e.getAsInt(); if (id > 0 && id < 100000) { return id; } } catch (RuntimeException ignored) { /* skip */ } }
        return -1;
    }
    /**
     * The item of the task a line of text is about: the longest task name found in it ("Zulrah uniques: 1/3",
     * "B12 Zulrah uniques" for a claim). -1 when none matches.
     */
    public static int itemFor(JsonArray tasks, String text)
    {
        String hay = text == null ? "" : text.toLowerCase(); int best = -1, length = 0;
        for (JsonElement e : tasks)
        {
            if (!e.isJsonObject()) { continue; } JsonObject task = e.getAsJsonObject(); String name = Json.text(task, "label").toLowerCase();
            if (name.length() > length && name.length() >= 3 && hay.contains(name)) { int id = firstItem(task); if (id > 0) { best = id; length = name.length(); } }
        }
        return best;
    }
}
