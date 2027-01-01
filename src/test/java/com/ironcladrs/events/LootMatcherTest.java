package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.loot.LootMatcher;
import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class LootMatcherTest
{
    private final Instant now = Instant.parse("2026-11-17T12:00:00Z");
    private JsonArray items() { JsonArray a = new JsonArray(); a.add(Json.obj("id", 4151, "name", "Abyssal whip", "quantity", 2, "priceEach", 500000)); return a; }
    private JsonArray events(JsonObject match)
    { JsonArray a = new JsonArray(); a.add(Json.obj("state", "live", "startsAt", now.minusSeconds(60), "endsAt", now.plusSeconds(60), "match", match)); return a; }
    @Test public void listIdNameAndSourceMatch()
    {
        JsonArray ids = new JsonArray(); ids.add(4151);
        assertTrue(LootMatcher.matches(events(Json.obj("mode", "list", "itemIds", ids)), Long.MAX_VALUE, "Abyssal demon", items(), now));
        JsonArray names = new JsonArray(); names.add(" ABYSSAL WHIP ");
        assertTrue(LootMatcher.matches(events(Json.obj("names", names)), Long.MAX_VALUE, "boss", items(), now));
        JsonArray sources = new JsonArray(); sources.add(" abyssal demon ");
        assertTrue(LootMatcher.matches(events(Json.obj("sources", sources)), Long.MAX_VALUE, "Abyssal demon", items(), now));
    }
    @Test public void hiddenAllStillRequiresLiveWindow()
    {
        JsonArray events = events(Json.obj("mode", "all"));
        assertTrue(LootMatcher.matches(events, Long.MAX_VALUE, "boss", items(), now));
        assertFalse(LootMatcher.matches(events, Long.MAX_VALUE, "boss", items(), now.plusSeconds(60)));
        events.get(0).getAsJsonObject().addProperty("state", "upcoming");
        assertFalse(LootMatcher.matches(events, Long.MAX_VALUE, "boss", items(), now));
    }
    @Test public void exactWallThresholdAndUnmatchedDrop()
    {
        assertTrue(LootMatcher.matches(new JsonArray(), 1000000, "boss", items(), now));
        assertFalse(LootMatcher.matches(new JsonArray(), 1000001, "boss", items(), now));
        assertFalse(LootMatcher.matches(events(new JsonObject()), Long.MAX_VALUE, "boss", items(), now));
    }
    /** CJ, 2027-01-01: "When using plugin, when getting drop, it should auto submit". Only hunts the member joined count. */
    @Test public void aDropABountyHuntIsAfterIsSent()
    {
        JsonObject hunting = Json.obj("state", "open", "huntItem", 4151, "me", Json.obj("initial", "none", "final", "none"));
        JsonObject notJoined = Json.obj("state", "open", "huntItem", 4151);
        JsonObject ended = Json.obj("state", "ended", "huntItem", 4151, "me", Json.obj("final", "pending"));
        JsonObject other = Json.obj("state", "open", "huntItem", 11832, "me", Json.obj("final", "none"));
        JsonArray mine = new JsonArray(); mine.add(hunting);
        JsonArray rest = new JsonArray(); rest.add(notJoined); rest.add(ended); rest.add(other);
        JsonObject sync = new JsonObject(); sync.add("bounties", mine);
        assertTrue(LootMatcher.huntedBounty(sync, items()));
        JsonObject none = new JsonObject(); none.add("bounties", rest);
        assertFalse(LootMatcher.huntedBounty(none, items()));
        assertFalse(LootMatcher.huntedBounty(new JsonObject(), items()));
    }
}
