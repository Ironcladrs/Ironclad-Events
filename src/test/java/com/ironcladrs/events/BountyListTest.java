package com.ironcladrs.events;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.progress.ProgressBatcher;
import com.ironcladrs.events.sync.SessionState;
import com.ironcladrs.events.ui.BountyList;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.util.Collections;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** The Bounties tab (CJ, 2026-12-27) and the bounty kill counts the plugin reports ("Plugin KC #1"). */
public class BountyListTest
{
    private static final Instant NOW = Instant.parse("2026-12-27T16:00:00Z");
    private static JsonObject mole(String initial)
    {
        JsonObject bounty = new JsonParser().parse("{\"id\":4,\"state\":\"open\",\"title\":\"1,000 Giant Mole kills\",\"limitations\":\"Only using the hill giant club\","
            + "\"sponsor\":\"MinusMoney\",\"reward\":1,\"pays\":\"first\",\"opensAt\":\"2026-12-26T21:13:00Z\",\"endsAt\":\"2027-02-28T21:13:00Z\",\"hunters\":3,"
            + "\"password\":\"Molebor\",\"url\":\"https://ironcladrs.com/bounties/4\",\"metric\":\"giant_mole\",\"target\":1000}").getAsJsonObject();
        if (initial != null) { bounty.add("me", Json.obj("initial", initial, "final", "none", "kills", Json.obj("count", 688, "source", "plugin"))); }
        return bounty;
    }
    private static JsonObject sync(JsonObject... bounties)
    {
        JsonArray list = new JsonArray(); for (JsonObject b : bounties) { list.add(b); }
        JsonObject sync = new JsonObject(); sync.add("bounties", list); return sync;
    }
    private static void texts(Component c, StringBuilder out)
    {
        if (c instanceof JLabel) { out.append(((JLabel) c).getText()).append('\n'); }
        if (c instanceof JButton) { out.append('[').append(((JButton) c).getText()).append("]\n"); }
        if (c instanceof Container) { for (Component child : ((Container) c).getComponents()) { texts(child, out); } }
    }
    private static String render(JsonArray bounties) throws Exception
    {
        StringBuilder out = new StringBuilder();
        SwingUtilities.invokeAndWait(() -> texts(new BountyList(bounties, NOW), out));
        return out.toString();
    }

    @Test public void aPosterShowsTheTemplateAndTheMembersHunt() throws Exception
    {
        JsonObject shots = mole("approved"); shots.remove("metric");
        String text = render(Json.array(sync(shots), "bounties"));
        assertTrue(text, text.contains("1,000 Giant Mole kills")); assertTrue(text, text.contains("Only using the hill giant club"));
        assertTrue(text, text.contains("Bounty: 1 GP")); assertTrue(text, text.contains("Sponsor MinusMoney"));
        assertTrue(text, text.contains("First to finish. 3 hunters"));
        assertTrue(text, text.contains("Your hunt")); assertTrue(text, text.contains("Approved")); assertTrue(text, text.contains("Not sent"));
        assertTrue(text, text.contains("Counted so far: 688 of 1,000 (our plugin)"));
        assertTrue(text, text.contains("Type Molebor in your chat box"));
        assertTrue(text, text.contains("[Send a screenshot]")); assertTrue(text, text.contains("[Open the bounty board]"));
    }
    @Test public void aCountShowsWithoutAGoalAndAHuntWithoutOneSaysWhatToExpect() throws Exception
    {
        JsonObject noGoal = mole("approved"); noGoal.remove("target");
        String text = render(Json.array(sync(noGoal), "bounties"));
        assertTrue(text, text.contains("Counted so far: 688 (our plugin)"));
        JsonObject fresh = mole("pending"); fresh.getAsJsonObject("me").add("kills", com.google.gson.JsonNull.INSTANCE);
        text = render(Json.array(sync(fresh), "bounties"));
        assertTrue(text, text.contains("No screenshots needed: kills count from when you joined"));
    }
    // CJ, 2027-01-01: a description box, drops that skip the start screenshot, and plugin drops that need no password.
    @Test public void aDropBountyShowsItsDescriptionAndNeedsNoStartOrPassword() throws Exception
    {
        JsonObject zenyte = mole("none"); zenyte.remove("metric"); zenyte.remove("target");
        zenyte.addProperty("title", "Most Zenyte shards in a week");
        zenyte.addProperty("description", "Zenyte is the clan's weakest log slot.\n\nGo get shards!");
        zenyte.addProperty("pictures", "final"); zenyte.addProperty("huntItem", 19529);
        String text = render(Json.array(sync(zenyte), "bounties"));
        assertTrue(text, text.contains("Go get shards!"));
        assertFalse(text, text.contains("Initial screenshot"));
        assertTrue(text, text.contains("Final screenshot"));
        assertTrue(text, text.contains("Your drops of this item are sent for you while Event tile drops is on. No password needed."));
        assertTrue(text, text.contains("For a screenshot you send yourself, type Molebor"));
    }
    // CJ, 2026-12-29: "can we have the plugin live update the unofficial progress and then confirm every 5 minutes?"
    @Test public void killsSinceTheSitesReadingShowAtOnce() throws Exception
    {
        JsonObject hunt = mole("none"); hunt.getAsJsonObject("me").getAsJsonObject("kills").addProperty("total", 1200);
        StringBuilder out = new StringBuilder();
        SwingUtilities.invokeAndWait(() -> texts(new BountyList(Json.array(sync(hunt), "bounties"), NOW, "", Collections.singletonMap("giant_mole", 1203L)), out));
        assertTrue(out.toString(), out.toString().contains("Counted so far: 691 of 1,000 (our plugin)"));
        assertTrue(out.toString(), out.toString().contains("3 of these are new"));
        assertEquals(0, BountyList.waiting(hunt.getAsJsonObject("me").getAsJsonObject("kills"), 1199L));
        assertEquals(0, BountyList.waiting(mole("none").getAsJsonObject("me").getAsJsonObject("kills"), 5000L));
    }
    // CJ, 2026-12-28: "For the kill count ones, there is not starting and ending prechecks".
    @Test public void aKillCountBountyShowsNoScreenshotsOrPasswordAndFinishesAtTheGoal() throws Exception
    {
        String text = render(Json.array(sync(mole("none")), "bounties"));
        assertTrue(text, text.contains("Counted so far: 688 of 1,000 (our plugin)"));
        assertFalse(text, text.contains("Initial screenshot")); assertFalse(text, text.contains("Molebor"));
        assertFalse(text, text.contains("[Send a screenshot]")); assertTrue(text, text.contains("[See on the site]"));
        JsonObject done = mole("none"); done.getAsJsonObject("me").addProperty("final", "approved");
        assertTrue(render(Json.array(sync(done), "bounties")).contains("Finished: you reached the goal"));
    }
    @Test public void aHuntSaysWhyThePluginIsntSendingKills() throws Exception
    {
        StringBuilder out = new StringBuilder();
        SwingUtilities.invokeAndWait(() -> texts(new BountyList(Json.array(sync(mole("approved")), "bounties"), NOW, "The plugin isn't sending your kills: turn on Live event progress"), out));
        assertTrue(out.toString(), out.toString().contains("turn on Live event progress"));
    }
    @Test public void notHuntingOffersToJoinOnTheSite() throws Exception
    {
        String text = render(Json.array(sync(mole(null)), "bounties"));
        assertTrue(text, text.contains("[Join on the site]")); assertFalse(text, text.contains("Your hunt"));
    }
    @Test public void anEmptyBoardSaysSo() throws Exception
    {
        String text = render(new JsonArray());
        assertTrue(text, text.contains("No open bounties right now")); assertTrue(text, text.contains("[Open the bounty board]"));
    }
    @Test public void rewardsAndTimesReadLikeTheSite()
    {
        assertEquals("1 GP", BountyList.gp(1)); assertEquals("1,000 GP", BountyList.gp(1000)); assertEquals("50M GP", BountyList.gp(50_000_000));
        assertEquals("1.5B GP", BountyList.gp(1_500_000_000L));
        assertEquals("Open until someone claims it", BountyList.timeframe(Json.obj("opensAt", "2026-12-26T00:00:00Z"), NOW));
        assertTrue(BountyList.timeframe(mole(null), NOW).endsWith("left)"));
    }
    @Test public void aBondBountyNamesTheItemAndItsValue()
    {
        JsonObject bond = mole(null); bond.addProperty("reward", 9_200_000L);
        bond.add("rewardItem", Json.obj("id", 13190, "name", "Old school bond", "count", 1));
        assertEquals("1 x Old school bond (about 9.2M GP)", BountyList.reward(bond));
        assertEquals("1 GP", BountyList.reward(mole(null)));
    }
    @Test public void onlyBountiesBeingHuntedAddTheirBossToTheKillCountsSent()
    {
        // Every boss hunt sends, screenshot or not (the site decides who counts); a denied one or not joining sends nothing.
        assertEquals(Collections.singleton("giant mole"), ProgressBatcher.bountyMetrics(sync(mole("pending"))));
        assertEquals(Collections.singleton("giant mole"), ProgressBatcher.bountyMetrics(sync(mole("approved"))));
        assertTrue(ProgressBatcher.bountyMetrics(sync(mole("denied"))).isEmpty());
        assertEquals(Collections.singleton("giant mole"), ProgressBatcher.bountyMetrics(sync(mole("none"))));
        assertTrue(ProgressBatcher.bountyMetrics(sync(mole(null))).isEmpty());
        // Kills before the plugin hears of a join are sent too; the site ignores them for a member not hunting.
        assertEquals(Collections.singleton("giant mole"), ProgressBatcher.bountyMetrics(sync(mole(null)), false));
        assertTrue(ProgressBatcher.bountyMetrics(sync(mole("denied")), false).isEmpty());
        JsonObject ended = mole("approved"); ended.addProperty("state", "ended");
        assertTrue(ProgressBatcher.bountyMetrics(sync(ended)).isEmpty());
        assertTrue(ProgressBatcher.bountyMetrics(new JsonObject()).isEmpty());
    }
    @Test public void everyKillMessageOfABountyBossIsKeptWithItsTime()
    {
        // The site takes a hunt's start from these, so the kills before the first report count too.
        com.ironcladrs.events.progress.KillCountCollector kc = new com.ironcladrs.events.progress.KillCountCollector();
        kc.accept("Your Giant Mole kill count is: 500.", 1);
        kc.accept("Your Giant Mole kill count is: 501.", 9);
        java.util.List<long[]> seen = kc.seen("giant mole");
        assertEquals(2, seen.size()); assertEquals(500, seen.get(0)[0]); assertEquals(501, seen.get(1)[0]);
        assertTrue(seen.get(1)[1] >= seen.get(0)[1]);
        kc.reset(); assertTrue(kc.seen("giant mole").isEmpty());
    }
    @Test public void theTabShowsOnlyWhileTheSiteSendsBounties()
    {
        // The bounty_board switch off: no list, so no tab. The cap never invents an empty one.
        assertFalse(new SessionState(true, "", NOW, new JsonObject(), new JsonObject()).syncView().has("bounties"));
        assertTrue(new SessionState(true, "", NOW, new JsonObject(), sync()).syncView().has("bounties"));
    }
}
