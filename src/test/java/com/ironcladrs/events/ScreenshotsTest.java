package com.ironcladrs.events;

import com.ironcladrs.events.capture.Screenshots;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScreenshotsTest
{
    @Test public void jpegIsInMemoryScaledAndNeverOverLimit() throws Exception
    {
        byte[] bytes = Screenshots.encode(new BufferedImage(2000, 1000, BufferedImage.TYPE_INT_RGB), 1500000);
        assertNotNull(bytes); assertEquals(1600, ImageIO.read(new ByteArrayInputStream(bytes)).getWidth());
        assertNull(Screenshots.encode(new BufferedImage(2000, 1000, BufferedImage.TYPE_INT_RGB), 1));
    }

    @Test public void missingFrameFallsBackOnceAndCancelsItsTimeout() throws Exception
    {
        Screenshots capture = new Screenshots(); PlayerGuard guard = org.mockito.Mockito.mock(PlayerGuard.class);
        org.mockito.Mockito.when(guard.identity()).thenReturn(TestSupport.identity()); org.mockito.Mockito.when(guard.generation()).thenReturn(1L);
        com.ironcladrs.events.capture.WorkExecutor work=org.mockito.Mockito.mock(com.ironcladrs.events.capture.WorkExecutor.class);
        java.util.concurrent.ScheduledFuture<?> timeout=org.mockito.Mockito.mock(java.util.concurrent.ScheduledFuture.class);
        final Runnable[] deadline=new Runnable[1];
        org.mockito.Mockito.doAnswer(call->{deadline[0]=call.getArgument(0);return timeout;}).when(work).schedule(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq(5L));
        com.ironcladrs.events.sync.SyncService sync=org.mockito.Mockito.mock(com.ironcladrs.events.sync.SyncService.class);
        org.mockito.Mockito.when(sync.state()).thenReturn(com.ironcladrs.events.sync.SessionState.empty("Test"));
        TestSupport.inject(capture,"guard",guard);TestSupport.inject(capture,"work",work);TestSupport.inject(capture,"sync",sync);TestSupport.inject(capture,"config",new IroncladEventsConfig(){});
        TestSupport.inject(capture,"clientThread",TestSupport.immediateThread());TestSupport.inject(capture,"drawManager",new net.runelite.client.ui.DrawManager());
        TestSupport.inject(capture,"client",org.mockito.Mockito.mock(net.runelite.api.Client.class));
        java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        capture.capture(bytes->{assertNull(bytes);calls.incrementAndGet();});deadline[0].run();deadline[0].run();assertEquals(1,calls.get());
        org.mockito.Mockito.verify(timeout).cancel(false);
    }

    // ── Hide PMs in screenshots (user, 2026-12-05) ──
    private static final class Rig
    {
        final Screenshots capture = new Screenshots();
        final net.runelite.api.widgets.Widget pms = org.mockito.Mockito.mock(net.runelite.api.widgets.Widget.class);
        final net.runelite.client.ui.DrawManager draw = org.mockito.Mockito.mock(net.runelite.client.ui.DrawManager.class);
        final Runnable[] deadline = new Runnable[1];
        final net.runelite.client.util.ImageCapture window = org.mockito.Mockito.mock(net.runelite.client.util.ImageCapture.class);
        Rig(boolean hide, boolean pmsShowing) throws Exception { this(hide, pmsShowing, false); }
        Rig(boolean hide, boolean pmsShowing, boolean withWindow) throws Exception
        {
            PlayerGuard guard = org.mockito.Mockito.mock(PlayerGuard.class);
            org.mockito.Mockito.when(guard.identity()).thenReturn(TestSupport.identity()); org.mockito.Mockito.when(guard.generation()).thenReturn(1L);
            com.ironcladrs.events.capture.WorkExecutor work = org.mockito.Mockito.mock(com.ironcladrs.events.capture.WorkExecutor.class);
            org.mockito.Mockito.doAnswer(call -> { deadline[0] = call.getArgument(0); return org.mockito.Mockito.mock(java.util.concurrent.ScheduledFuture.class); })
                .when(work).schedule(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(5L));
            org.mockito.Mockito.doAnswer(call -> { ((Runnable) call.getArgument(0)).run(); return null; }).when(work).execute(org.mockito.ArgumentMatchers.any());
            com.ironcladrs.events.sync.SyncService sync = org.mockito.Mockito.mock(com.ironcladrs.events.sync.SyncService.class);
            org.mockito.Mockito.when(sync.state()).thenReturn(com.ironcladrs.events.sync.SessionState.empty("Test"));
            net.runelite.api.Client client = org.mockito.Mockito.mock(net.runelite.api.Client.class);
            org.mockito.Mockito.when(client.getWidget(net.runelite.api.gameval.InterfaceID.PmChat.CONTAINER)).thenReturn(pms);
            org.mockito.Mockito.when(pms.isHidden()).thenReturn(!pmsShowing);
            TestSupport.inject(capture, "guard", guard); TestSupport.inject(capture, "work", work); TestSupport.inject(capture, "sync", sync);
            TestSupport.inject(capture, "config", new IroncladEventsConfig()
            {
                @Override public boolean hidePrivateMessages() { return hide; }
                @Override public boolean screenshotFrame() { return withWindow; }
            });
            TestSupport.inject(capture, "imageCapture", window);
            TestSupport.inject(capture, "clientThread", TestSupport.immediateThread()); TestSupport.inject(capture, "drawManager", draw);
            TestSupport.inject(capture, "client", client);
        }
        @SuppressWarnings("unchecked")
        java.util.function.Consumer<java.awt.Image> frameListener()
        {
            org.mockito.ArgumentCaptor<java.util.function.Consumer<java.awt.Image>> listener = org.mockito.ArgumentCaptor.forClass(java.util.function.Consumer.class);
            org.mockito.Mockito.verify(draw).requestNextFrameListener(listener.capture()); return listener.getValue();
        }
    }

    @Test public void splitPmsAreHiddenForTheFrameAndShownAgainOnce() throws Exception
    {
        Rig rig = new Rig(true, true);
        rig.capture.capture(bytes -> {});
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(rig.pms, rig.draw);
        order.verify(rig.pms).setHidden(true);
        order.verify(rig.draw).requestNextFrameListener(org.mockito.ArgumentMatchers.any());
        rig.frameListener().accept(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        org.mockito.Mockito.verify(rig.pms).setHidden(false);
        rig.deadline[0].run(); rig.capture.reset();
        org.mockito.Mockito.verify(rig.pms, org.mockito.Mockito.times(1)).setHidden(false);
    }

    @Test public void aMissedFrameOrShutdownStillShowsThemAgain() throws Exception
    {
        Rig timedOut = new Rig(true, true); timedOut.capture.capture(bytes -> {}); timedOut.deadline[0].run();
        org.mockito.Mockito.verify(timedOut.pms).setHidden(false);
        Rig shutDown = new Rig(true, true); shutDown.capture.capture(bytes -> {}); shutDown.capture.shutdown();
        org.mockito.Mockito.verify(shutDown.pms).setHidden(false);
    }

    @Test public void nothingTheGameHidOrTheMemberChoseIsTouched() throws Exception
    {
        Rig alreadyHidden = new Rig(true, false); alreadyHidden.capture.capture(bytes -> {}); alreadyHidden.deadline[0].run();
        org.mockito.Mockito.verify(alreadyHidden.pms, org.mockito.Mockito.never()).setHidden(org.mockito.ArgumentMatchers.anyBoolean());
        Rig settingOff = new Rig(false, true); settingOff.capture.capture(bytes -> {}); settingOff.deadline[0].run();
        org.mockito.Mockito.verify(settingOff.pms, org.mockito.Mockito.never()).setHidden(org.mockito.ArgumentMatchers.anyBoolean());
        assertTrue("on by default", new IroncladEventsConfig() {}.hidePrivateMessages());
    }

    // ── Include RuneLite window (user, 2026-12-08; on by default from 2026-12-10, after testing it in game) ──
    private static int sentWidth(byte[] bytes) throws Exception { return ImageIO.read(new ByteArrayInputStream(bytes)).getWidth(); }

    @Test public void theWindowIsAddedOnlyWhileTheSettingIsOn() throws Exception
    {
        assertTrue("on by default", new IroncladEventsConfig() {}.screenshotFrame());
        BufferedImage game = new BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB);

        Rig off = new Rig(true, false, false); byte[][] plain = new byte[1][];
        off.capture.capture(bytes -> plain[0] = bytes); off.frameListener().accept(game);
        org.mockito.Mockito.verifyNoInteractions(off.window);
        assertEquals("only the game is sent", 100, sentWidth(plain[0]));

        Rig on = new Rig(true, false, true); byte[][] framed = new byte[1][];
        org.mockito.Mockito.when(on.window.addClientFrame(org.mockito.ArgumentMatchers.any())).thenReturn(new BufferedImage(140, 80, BufferedImage.TYPE_INT_ARGB));
        on.capture.capture(bytes -> framed[0] = bytes); on.frameListener().accept(game);
        org.mockito.Mockito.verify(on.window).addClientFrame(org.mockito.ArgumentMatchers.any());
        assertEquals("the framed picture is sent", 140, sentWidth(framed[0]));
    }

    @Test public void aWindowThatCannotBeDrawnStillSendsTheGame() throws Exception
    {
        Rig broken = new Rig(true, false, true); byte[][] sent = new byte[1][];
        org.mockito.Mockito.when(broken.window.addClientFrame(org.mockito.ArgumentMatchers.any())).thenThrow(new IllegalStateException("no window"));
        broken.capture.capture(bytes -> sent[0] = bytes); broken.frameListener().accept(new BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB));
        assertEquals(100, sentWidth(sent[0]));
    }

    // ── Out of memory (117 HD shut down, 2026-12-23) ──
    @Test public void runningOutOfMemoryLosesThePictureNotTheUpload() throws Exception
    {
        Rig window = new Rig(true, false, true); byte[][] sent = new byte[1][];
        org.mockito.Mockito.when(window.window.addClientFrame(org.mockito.ArgumentMatchers.any())).thenThrow(new OutOfMemoryError("test"));
        window.capture.capture(bytes -> sent[0] = bytes); window.frameListener().accept(new BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB));
        assertEquals("the game picture alone", 100, sentWidth(sent[0]));

        // A frame that can't be read at all: nothing may escape into RuneLite's draw call.
        java.awt.Image frame = org.mockito.Mockito.mock(java.awt.Image.class);
        org.mockito.Mockito.when(frame.getWidth(null)).thenReturn(100).thenThrow(new OutOfMemoryError("test"));
        org.mockito.Mockito.when(frame.getHeight(null)).thenReturn(50);
        Rig broken = new Rig(true, false); int[] calls = new int[1];
        broken.capture.capture(bytes -> { assertNull(bytes); calls[0]++; }); broken.frameListener().accept(frame);
        assertEquals("delivered once, without a picture", 1, calls[0]);
    }

    @Test public void theFrameIsNotCopiedOnTheDrawThread() throws Exception
    {
        Rig rig = new Rig(true, false, true); BufferedImage game = new BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB);
        rig.capture.capture(bytes -> {}); rig.frameListener().accept(game);
        org.mockito.Mockito.verify(rig.window).addClientFrame(org.mockito.ArgumentMatchers.same(game));
    }
}
