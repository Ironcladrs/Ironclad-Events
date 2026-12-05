package com.ironcladrs.events;

import com.ironcladrs.events.pb.PersonalBestListener;
import org.junit.Test;
import static org.junit.Assert.*;

public class PersonalBestListenerTest
{
    @Test public void parsesOnlyNewRecords()
    {
        assertEquals(Long.valueOf(83400), PersonalBestListener.parseNewBest("Duration: 1:23.40 (new personal best)"));
        assertEquals(Long.valueOf(732300), PersonalBestListener.parseNewBest("Challenge time: 12:12.30 (new personal best)"));
        assertEquals(Long.valueOf(14400), PersonalBestListener.parseNewBest("Subdued in: 0:14.40 (new personal best)"));
        assertNull(PersonalBestListener.parseNewBest("Duration: 1:30. Personal best: 1:23.40"));
        assertNull(PersonalBestListener.parseNewBest("Personal best: 1:23.40"));
        assertNull(PersonalBestListener.parseNewBest("Duration: garbage (new personal best)"));
    }

    // User, 2026-12-05: a 7:04 "solo raid" was the Wardens room's PB, posted before the raid's own line.
    @Test public void theLastTimeLineCountsAsInDink()
    {
        PersonalBestListener.Timing room = PersonalBestListener.parseTiming("Challenge complete: The Wardens. Duration: 7:04.20 (new personal best)");
        PersonalBestListener.Timing raid = PersonalBestListener.parseTiming("Tombs of Amascut: Expert Mode total completion time: 33:12.00. Personal best: 30:01.80");
        assertTrue(room.newBest); assertFalse(raid.newBest);
        PersonalBestListener.Timing kept = PersonalBestListener.latest(PersonalBestListener.latest(null, room), raid);
        assertEquals(1992000, kept.ms); assertFalse("the raid was not a PB, so nothing is sent", kept.newBest);
        PersonalBestListener.Timing record = PersonalBestListener.parseTiming("Tombs of Amascut: Expert Mode total completion time: 29:50.40 (new personal best)");
        assertEquals(1790400, PersonalBestListener.latest(room, record).ms);
    }
    @Test public void tobKeepsItsWaveLinesRaidTime()
    {
        PersonalBestListener.Timing wave = PersonalBestListener.parseTiming("Wave 'The Final Challenge' (Normal Mode) complete! Duration: 2:00.00 Theatre of Blood completion time: 20:30.00 (new personal best)");
        assertTrue(wave.tob); assertEquals(1230000, wave.ms); assertTrue(wave.newBest);
        PersonalBestListener.Timing total = PersonalBestListener.parseTiming("Theatre of Blood total completion time: 24:00.00. Personal best: 23:00.00");
        assertSame(wave, PersonalBestListener.latest(wave, total));
        assertNull(PersonalBestListener.parseTiming("Preparation time: 1:00 (new personal best)"));
    }
}
