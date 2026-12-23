package com.ironcladrs.events.capture;

import org.junit.Test;
import static org.junit.Assert.*;

/** When the heap is nearly full no frame is asked for (117 HD shut down, 2026-12-23). */
public class ScreenshotRoomTest
{
    private static final long MB = 1L << 20;
    @Test public void aNearlyFullHeapTakesNoPicture()
    {
        assertFalse(Screenshots.roomFor(1920, 1080, 20 * MB));
        assertTrue(Screenshots.roomFor(1920, 1080, 64 * MB));
        assertTrue("an ordinary 768 MB client", Screenshots.roomFor(1920, 1080, 300 * MB));
    }
    @Test public void aLargeWindowNeedsMoreRoom()
    {
        assertFalse(Screenshots.roomFor(3840, 2160, 80 * MB));
        assertTrue(Screenshots.roomFor(3840, 2160, 100 * MB));
        assertFalse("no overflow", Screenshots.roomFor(40000, 40000, 1000 * MB));
    }
}
