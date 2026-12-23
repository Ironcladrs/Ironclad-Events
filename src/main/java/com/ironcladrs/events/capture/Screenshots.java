package com.ironcladrs.events.capture;

import com.ironcladrs.events.PlayerGuard;
import com.ironcladrs.events.sync.SyncService;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.util.ImageCapture;

/**
 * Frames and JPEG output stay in memory; encoding never runs on the client thread.
 * Split private messages are hidden for the one captured frame (Hide PMs in
 * screenshots, as Dink does) and shown again after it, on a timeout or on reset;
 * only a box this class hid is ever shown again, so nothing the game hid is revealed.
 * Include RuneLite window (off by default) draws RuneLite's own window around the game
 * picture with ImageCapture.addClientFrame, as the Screenshot plugin's "Include client frame" does.
 * Running out of memory while RuneLite draws a frame takes the GPU plugin (117 HD) down with it, because
 * DrawManager only catches exceptions (2026-12-23). So nothing large is allocated on that thread here, and
 * no frame is asked for when the heap is nearly full: the upload then goes without a picture.
 */
@Slf4j
@Singleton
public class Screenshots
{
    @Inject private Client client;
    @Inject private DrawManager drawManager;
    @Inject private ImageCapture imageCapture;
    @Inject private WorkExecutor work;
    @Inject private ClientThread clientThread;
    @Inject private PlayerGuard guard;
    @Inject private SyncService sync;
    @Inject private com.ironcladrs.events.IroncladEventsConfig config;
    /** Free heap below which no picture is taken, whatever the window size. */
    static final long MIN_FREE = 64L << 20;
    private int pending;
    private final List<Capture> captures = new ArrayList<>();
    public void capture(Consumer<byte[]> callback)
    {
        if (pending >= 3 || guard.identity() == null) { callback.accept(null); return; }
        if (!roomFor(client.getCanvasWidth(), client.getCanvasHeight(), freeHeap()))
        { log.debug("Screenshot skipped: RuneLite is nearly out of memory"); callback.accept(null); return; }
        long generation = guard.generation(); pending++;
        Capture capture = new Capture(generation, callback); captures.add(capture);
        capture.timeout = work.schedule(() -> clientThread.invoke(() -> finish(capture, null)), 5);
        int limit = sync.state().limit("screenshotBytes", 1_500_000, 64_000, 1_500_000);
        int scale = com.ironcladrs.events.filters.Filters.of(config, sync.state()).screenshotScale;
        boolean withWindow = config.screenshotFrame();
        capture.pmsHidden = hidePrivateMessages();
        drawManager.requestNextFrameListener(frame -> {
            clientThread.invoke(() -> showPrivateMessages(capture));
            if (capture.done.get() || generation != guard.generation() || frame.getWidth(null) <= 0 || frame.getHeight(null) <= 0) { return; }
            // The frame is already RuneLite's own copy, made for listeners to use later from other threads
            // (Hooks.screenshot, and the GPU plugins' screenshot()). It is shared with them: read it, never draw on it.
            work.execute(() -> {
                byte[] result;
                try { result = encode(withWindow ? withWindow(frame) : frame, limit, scale); }
                catch (Exception | OutOfMemoryError ex) { log.debug("Screenshot failed", ex); result = null; }
                final byte[] bytes = result;
                clientThread.invoke(() -> {
                    finish(capture, bytes);
                });
            });
        });
    }
    private void finish(Capture capture, byte[] bytes)
    {
        if (!capture.done.compareAndSet(false, true)) { return; }
        if (capture.timeout != null) { capture.timeout.cancel(false); }
        showPrivateMessages(capture);
        captures.remove(capture); pending = Math.max(0, pending - 1);
        // Delivered even after a logout (the drop it belongs to still goes); a frame after the session
        // changed is never taken, so that capture comes back without a picture.
        capture.callback.accept(bytes);
    }
    /** A session change: captures under way finish by themselves (frame or 5 s timeout). */
    public void reset() {}
    /** The plugin is turned off: nothing is delivered. */
    public void shutdown()
    {
        for (Capture capture : captures)
        { capture.done.set(true); if (capture.timeout != null) { capture.timeout.cancel(false); } showPrivateMessages(capture); }
        captures.clear(); pending = 0;
    }
    // Work thread, never the client thread or Swing's: RuneLite paints its window on Swing's thread and waits.
    // If that fails the game picture is sent alone, as before the setting existed.
    private Image withWindow(Image game)
    {
        try { BufferedImage framed = imageCapture.addClientFrame(game); return framed != null ? framed : game; }
        catch (RuntimeException | OutOfMemoryError ex) { return game; }
    }
    /** Heap still available, counting what the JVM may yet grow to. */
    private static long freeHeap()
    {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        return heap.getMax() < 0 ? Long.MAX_VALUE : heap.getMax() - heap.getUsed(); // -1: the JVM names no limit.
    }
    /** Room for the frame, the window drawn around it and the shrunk copy, at 4 bytes a pixel each. */
    static boolean roomFor(int width, int height, long free)
    { return free >= Math.max(MIN_FREE, 12L * Math.max(0, width) * Math.max(0, height)); }
    private static final class Capture
    {
        final long generation; final Consumer<byte[]> callback; final AtomicBoolean done = new AtomicBoolean();
        ScheduledFuture<?> timeout;
        boolean pmsHidden; final AtomicBoolean pmsShown = new AtomicBoolean();
        Capture(long generation, Consumer<byte[]> callback) { this.generation = generation; this.callback = callback; }
    }
    // Client thread. True only when this call hid a box that was showing.
    private boolean hidePrivateMessages()
    {
        if (!config.hidePrivateMessages()) { return false; }
        Widget pms = client.getWidget(InterfaceID.PmChat.CONTAINER);
        if (pms == null || pms.isHidden()) { return false; }
        pms.setHidden(true); return true;
    }
    // Client thread; once per capture, and only if this capture hid it.
    private void showPrivateMessages(Capture capture)
    {
        if (!capture.pmsHidden || !capture.pmsShown.compareAndSet(false, true)) { return; }
        Widget pms = client.getWidget(InterfaceID.PmChat.CONTAINER);
        if (pms != null) { pms.setHidden(false); }
    }
    public static byte[] encode(Image input, int limit) throws java.io.IOException { return encode(input, limit, 100); }
    /** JPEG at most `limit` bytes, shrunk to `percent` of the window first (Screenshot size). */
    public static byte[] encode(Image input, int limit, int percent) throws java.io.IOException
    {
        int width = Math.max(1, Math.min(1600, input.getWidth(null) * Math.max(25, Math.min(100, percent)) / 100));
        int height = Math.max(1, input.getHeight(null) * width / input.getWidth(null));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scaled.createGraphics(); graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(input, 0, 0, width, height, null); graphics.dispose();
        for (float quality : new float[]{0.85f, 0.7f})
        {
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
            if (!writers.hasNext()) { return null; }
            ImageWriter writer = writers.next(); ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(buffer))
            {
                writer.setOutput(output); ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT); param.setCompressionQuality(quality);
                writer.write(null, new IIOImage(scaled, null, null), param); output.flush();
            }
            finally { writer.dispose(); }
            if (buffer.size() <= limit) { return buffer.toByteArray(); }
        }
        return null; // Never exceed the advertised upload limit.
    }
}
