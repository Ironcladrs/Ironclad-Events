/*
 * BSD 2-Clause License. See LICENSE.
 */
package com.ironcladrs.events.preview;

import com.google.gson.*;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.ui.IroncladPanel;
import com.ironcladrs.events.sync.SessionState;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.FileReader;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Development only (never packaged): draws the side panel offscreen from a saved sync payload so a
 * layout change can be looked at without starting the game client. Usage: PanelPreview sync.json out.png [view]
 */
public final class PanelPreview
{
	private static void layout(Component c)
	{
		c.doLayout();
		if (c instanceof Container) { for (Component child : ((Container) c).getComponents()) { layout(child); } }
	}

	public static void main(String[] args) throws Exception
	{
		JsonObject sync = new JsonParser().parse(new FileReader(args[0])).getAsJsonObject();
		IroncladEventsConfig config = (IroncladEventsConfig) Proxy.newProxyInstance(IroncladEventsConfig.class.getClassLoader(),
			new Class<?>[]{IroncladEventsConfig.class}, (proxy, method, a) -> method.isDefault()
				? java.lang.invoke.MethodHandles.privateLookupIn(IroncladEventsConfig.class, java.lang.invoke.MethodHandles.lookup())
				.unreflectSpecial(method, IroncladEventsConfig.class).bindTo(proxy).invokeWithArguments(a == null ? new Object[0] : a)
				: null);
		IroncladPanel.Actions actions = new IroncladPanel.Actions()
		{
			public void sync() {}
			public void bank(long e, long p, boolean auto) {}
			public void dismissBank(long e, long p) {}
			public void capture(Consumer<byte[]> preview) {}
			public void picture(long e, long p, String v, String n, byte[] b) {}
			public void respond(long id, String r) {}
		};
		JsonObject hello = new JsonObject();
		JsonObject features = new JsonObject();
		for (String f : new String[]{"loot", "prechecks", "bankPrechecks", "captain", "progress", "account", "pbs", "chat", "deaths", "pets", "milestones", "clues"}) { features.addProperty(f, true); }
		hello.add("features", features);
		hello.addProperty("clanName", "Ironclad");
		String view = args.length > 2 ? args[2] : "";
		// Draw with RuneLite's own look, so colours match the client (a gold button read fine in Java's
		// default look but not in RuneLite, 2026-11-27).
		SwingUtilities.invokeAndWait(() -> { try { javax.swing.UIManager.setLookAndFeel(new net.runelite.client.ui.laf.RuneLiteLAF()); } catch (Exception ex) { throw new IllegalStateException(ex); } });
		final BufferedImage[] shot = new BufferedImage[1];
		// No game cache here: pictures are stand-in squares, so their place and size can still be checked.
		com.ironcladrs.events.ui.Pics.use(new com.ironcladrs.events.ui.Pics.Source()
		{
			private BufferedImage square(java.awt.Color c, int w, int h)
			{ BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); java.awt.Graphics2D g = b.createGraphics(); g.setColor(c); g.fillRect(2, 2, w - 4, h - 4); g.dispose(); return b; }
			@Override public void item(int id, java.util.function.Consumer<BufferedImage> got) { got.accept(square(new java.awt.Color(150, 110, 60), 36, 32)); }
			@Override public void sprite(int id, java.util.function.Consumer<BufferedImage> got) { got.accept(square(new java.awt.Color(90, 130, 170), 24, 24)); }
			@Override public BufferedImage skill(net.runelite.api.Skill skill) { return square(new java.awt.Color(80, 160, 90), 25, 25); }
		});
		SwingUtilities.invokeAndWait(() -> {
			IroncladPanel panel = new IroncladPanel(config, null, actions); panel.onActivate();
			// "setup" draws the first-run screen: not connected yet.
			panel.update("setup".equals(view) ? SessionState.empty("Add your plugin key to connect.") : new SessionState(true, "Synced", Instant.now(), hello, sync), 0, actions);
			// Optional "previewBank": {key: card} draws bank answers waiting to be sent.
			if (sync.has("previewBank")) { java.util.Map<String, JsonObject> cards = new java.util.LinkedHashMap<>(); sync.getAsJsonObject("previewBank").entrySet().forEach(e -> cards.put(e.getKey(), e.getValue().getAsJsonObject())); panel.bank(cards); }
			if (!view.isEmpty() && !"setup".equals(view)) { panel.showTab(view); }
			// Optional "previewOpen": [key, ...] opens folded rows (Domination kingdoms) for the picture.
			if (sync.has("previewOpen")) { for (JsonElement k : sync.getAsJsonArray("previewOpen")) { panel.showOpen(k.getAsString()); } }
			JComponent root = panel;
			int width = 242;
			root.setSize(width, 6000); layout(root);
			int height = Math.min(6000, Math.max(300, root.getPreferredSize().height));
			root.setSize(width, height); layout(root);
			BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = image.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			root.printAll(g); g.dispose(); shot[0] = image; panel.stop();
		});
		ImageIO.write(shot[0], "png", new java.io.File(args[1]));
		System.exit(0);
	}
}
