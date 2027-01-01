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
    // CJ, 2027-01-01: "everything classified as solo and times are just from ocellus". The total line is the
    // game's own (as Dink's tests quote it); only it may go with the Fractured Archive's count.
    @Test public void theFracturedArchiveTakesOnlyItsTotalLine()
    {
        PersonalBestListener.Timing ocellus = PersonalBestListener.parseTiming("Challenge complete: Ocellus. Duration: 6:41.40 (new personal best)");
        PersonalBestListener.Timing total = PersonalBestListener.parseTiming("The Fractured Archive: Total completion time: 25:21.60 (new personal best)");
        assertFalse(ocellus.archive); assertTrue(total.archive); assertEquals(1521600, total.ms); assertTrue(total.newBest);
        assertFalse("Ocellus's time never goes with the raid's count", PersonalBestListener.fits(ocellus, "Fractured Archive"));
        assertTrue(PersonalBestListener.fits(total, "Fractured Archive"));
        assertFalse(PersonalBestListener.fits(total, "Vorkath"));
        assertTrue(PersonalBestListener.fits(ocellus, "Vorkath"));
        assertSame(total, PersonalBestListener.latest(ocellus, total));
        assertSame("a room line after the total does not replace it", total, PersonalBestListener.latest(total, ocellus));
        PersonalBestListener.Timing old = PersonalBestListener.parseTiming("The Fractured Archive: Total completion time: 25:21.80. Personal best: 25:21.60");
        assertTrue(old.archive); assertFalse(old.newBest);
        assertTrue(PersonalBestListener.isArchive("The Fractured Archive")); assertFalse(PersonalBestListener.isArchive("Ocellus"));
    }
}
