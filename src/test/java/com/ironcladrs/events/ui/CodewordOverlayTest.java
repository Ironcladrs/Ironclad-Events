package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.sync.SessionState;
import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class CodewordOverlayTest
{
    private static SessionState state(String... events)
    {
        JsonArray list = new JsonArray();
        for (String event : events) { list.add(new JsonParser().parse(event)); }
        JsonObject sync = new JsonObject(); sync.add("events", list);
        return new SessionState(true, "", Instant.now(), new JsonObject(), sync);
    }
    @Test public void theLiveEventsPasswordIsShownFirst()
    {
        assertEquals("Pumpkin", CodewordOverlay.codeword(state("{\"state\":\"upcoming\",\"codeword\":\"Next week\"}", "{\"state\":\"live\",\"codeword\":\"Pumpkin\"}")));
        assertEquals("Next week", CodewordOverlay.codeword(state("{\"state\":\"upcoming\",\"codeword\":\"Next week\"}", "{\"state\":\"live\"}")));
        assertNull("no password yet: nothing on screen", CodewordOverlay.codeword(state("{\"state\":\"live\"}")));
    }
    @Test public void markupAndControlCharactersAreStripped()
    { assertEquals("Pumpkin", CodewordOverlay.codeword(state("{\"state\":\"live\",\"codeword\":\"<col=ff0000>Pumpkin\\n\"}"))); }
    @Test public void theStampReadsLikeWiseOldMans()
    { assertEquals("01/12/2026 01:13 UTC", CodewordOverlay.STAMP.format(Instant.parse("2026-01-12T01:13:42Z"))); }
}
