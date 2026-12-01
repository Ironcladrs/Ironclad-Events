package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.account.AccountSnapshot;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.filters.Filters;
import com.ironcladrs.events.filters.Rules;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.queue.*;
import com.ironcladrs.events.sync.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import net.runelite.api.Client;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** One test per finding kept from the 2026-11-28 plugin audit (docs/FIX_PLAN.md). */
public class AuditFixesTest
{
    // ── Fixtures ─────────────────────────────────────────────────────────────
    /** A full-size sync payload: 30 events of 300 tasks, the most the plugin keeps. */
    static SessionState bigState(JsonObject clanPreset)
    {
        JsonArray events = new JsonArray();
        for (int e = 0; e < 30; e++)
        {
            JsonArray tasks = new JsonArray();
            for (int t = 0; t < 300; t++) { tasks.add(Json.obj("id", t, "name", "Task " + t, "points", t % 7, "items", Json.obj("a", t, "b", "x"))); }
            events.add(Json.obj("id", e, "type", "bingo", "state", "live", "tasks", tasks));
        }
        JsonObject sync = Json.obj("events", events);
        if (clanPreset != null) { sync.add("clanPreset", clanPreset); }
        JsonObject features = Json.obj("loot", true, "chat", true, "account", true, "pbs", true);
        return new SessionState(true, "Connected", Instant.now(), Json.obj("features", features), sync);
    }
    static Consent consent(IroncladEventsConfig config, SessionState state, PlayerGuard guard) throws Exception
    {
        Consent consent = new Consent(); SyncService sync = mock(SyncService.class);
        when(guard.identity()).thenReturn(TestSupport.identity()); when(sync.current()).thenReturn(true); when(sync.state()).thenReturn(state);
        TestSupport.inject(consent, "guard", guard); TestSupport.inject(consent, "sync", sync); TestSupport.inject(consent, "config", config);
        return consent;
    }

    // ── SEC-1: the clan preset never turns PK loot on ────────────────────────
    @Test public void pkLootFollowsOnlyTheMembersOwnSwitch() throws Exception
    {
        SessionState state = bigState(Json.obj("version", 1, "filters", Json.obj("sendPkLoot", true)));
        Consent off = consent(new IroncladEventsConfig()
        {
            @Override public boolean connect() { return true; } @Override public boolean useClanSettings() { return true; }
            @Override public boolean wallOfFameDrops() { return true; } @Override public boolean sendPkLoot() { return false; }
        }, state, mock(PlayerGuard.class));
        assertTrue("ordinary drops still go", off.allows("loot"));
        assertFalse("the clan's true never beats the member's false", off.allows("pkLoot"));
        Consent on = consent(new IroncladEventsConfig()
        {
            @Override public boolean connect() { return true; } @Override public boolean wallOfFameDrops() { return true; } @Override public boolean sendPkLoot() { return true; }
        }, state, mock(PlayerGuard.class));
        assertTrue(on.allows("pkLoot"));
        try { Filters.class.getField("sendPkLoot"); fail("Filters must not carry an upload switch"); } catch (NoSuchFieldException expected) { }
    }

    // ── PERF-1 / PERF-2: one rules build per state, no identity refresh ──────
    @Test public void rulesAreBuiltOncePerStateAndConsentOnlyReads() throws Exception
    {
        SessionState state = bigState(null); PlayerGuard guard = mock(PlayerGuard.class);
        IroncladEventsConfig config = new IroncladEventsConfig()
        { @Override public boolean connect() { return true; } @Override public boolean relayClanChat() { return true; } @Override public boolean autoDrops() { return true; } };
        Consent consent = consent(config, state, guard);
        // What one check used to cost: two full copies of the payload.
        long before = System.nanoTime();
        for (int i = 0; i < 200; i++) { state.sync(); state.hello(); }
        long oldPerCall = (System.nanoTime() - before) / 200;

        consent.allows("chat"); long builds = Rules.builds();
        long start = System.nanoTime();
        for (int i = 0; i < 10_000; i++) { assertTrue(consent.allows(i % 2 == 0 ? "chat" : "loot")); }
        long newPerCall = (System.nanoTime() - start) / 10_000;
        assertEquals("10,000 checks reuse one build", builds, Rules.builds());
        verify(guard, never()).refresh();
        System.out.println("Consent.allows: was ~" + oldPerCall / 1000 + " us per call (payload copies), now ~" + newPerCall / 1000.0 + " us");
        assertTrue("a check is far cheaper than copying the payload", newPerCall * 20 < oldPerCall);

        Rules.configChanged(); consent.allows("chat");
        assertEquals("a settings change rebuilds once", builds + 1, Rules.builds());
        SessionState next = bigState(null); assertSame(Filters.of(config, next), Filters.of(config, next));
        assertEquals("a new state rebuilds once", builds + 2, Rules.builds());
    }
    @Test public void viewsHandOutTheStateWithoutCopying()
    {
        SessionState state = bigState(Json.obj("version", 1, "filters", Json.obj("levelMinimum", 70)));
        assertSame(state.eventsView(), state.eventsView());
        assertEquals(30, state.eventsView().size());
        assertEquals(70, Json.number(Json.object(state.clanPreset(), "filters"), "levelMinimum", 0));
        assertEquals("an unknown preset version is ignored", 0, bigState(Json.obj("version", 2)).clanPreset().size());
        assertEquals(state.sync(), state.syncView());
    }

    // ── BUG-2 and PERF-5: the outbox ─────────────────────────────────────────
    static final class Box
    {
        final Outbox outbox = new Outbox(); final ApiClient api = mock(ApiClient.class); final Consent consent = mock(Consent.class);
        final List<byte[]> images = new ArrayList<>(); Consumer<ApiClient.Result> last;
        Box(IroncladEventsConfig config) throws Exception
        {
            PlayerGuard guard = mock(PlayerGuard.class);
            when(consent.allowsFor(anyString(), any())).thenAnswer(a -> consent.allows(a.getArgument(0))); when(consent.allows(anyString())).thenReturn(true); when(guard.identity()).thenReturn(TestSupport.identity()); when(guard.generation()).thenReturn(1L);
            TestSupport.inject(outbox, "api", api); TestSupport.inject(outbox, "consent", consent); TestSupport.inject(outbox, "guard", guard);
            TestSupport.inject(outbox, "config", config); TestSupport.inject(outbox, "notices", mock(ChatNotices.class)); TestSupport.inject(outbox, "errors", mock(com.ironcladrs.events.notice.ErrorReports.class));
            doAnswer(call -> { images.add(call.getArgument(4)); last = call.getArgument(7); return null; })
                .when(api).request(any(), anyString(), anyString(), any(), nullable(byte[].class), nullable(String.class), anyBoolean(), any());
        }
    }
    @Test public void everyDiscardTellsItsOwnerOnce() throws Exception
    {
        Box box = new Box(new IroncladEventsConfig() {});
        List<ApiClient.Result> expired = new ArrayList<>(), withdrawn = new ArrayList<>(), unpictured = new ArrayList<>();
        // The first entry goes out at once; hold it in flight so the others wait in the queue.
        box.outbox.submit("loot", "/loot", new JsonObject(), null, r -> {});
        box.outbox.submit("loot", "/loot", new JsonObject(), null, expired::add);
        box.last.accept(new ApiClient.Result(200, new JsonObject(), "", true));
        box.outbox.pump(Instant.now().plusSeconds(901));
        assertEquals(1, expired.size()); assertFalse(expired.get(0).success());

        box.outbox.submit("pbs", "/pb", new JsonObject(), null, withdrawn::add);
        box.last.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        when(box.consent.allows("pbs")).thenReturn(false);
        box.outbox.pump(Instant.now().plusSeconds(60));
        assertEquals(1, withdrawn.size()); assertFalse(withdrawn.get(0).success());

        box.outbox.submit("prechecks", "/precheck", new JsonObject(), null, unpictured::add);
        box.outbox.pump(Instant.now().plusSeconds(60)); // past the retry wait the 503 above set
        assertEquals(1, unpictured.size()); assertFalse(unpictured.get(0).success());
        assertEquals(0, box.outbox.size());
    }
    @Test public void queuedScreenshotsStayUnderTheBudget() throws Exception
    {
        Box box = new Box(new IroncladEventsConfig() { @Override public boolean screenshots() { return true; } });
        for (int i = 0; i < 10; i++) { assertTrue(box.outbox.submit("loot", "/loot", new JsonObject(), new byte[1_500_000], r -> {})); }
        for (int i = 0; i < 9; i++) { box.last.accept(new ApiClient.Result(200, new JsonObject(), "", true)); box.outbox.pump(Instant.now()); }
        box.last.accept(new ApiClient.Result(200, new JsonObject(), "", true));
        assertEquals("all ten drops were sent", 10, box.images.size());
        assertEquals("only as many pictures as fit in 8 MB", 5, box.images.stream().filter(Objects::nonNull).count());
    }

    // ── BUG-1: a failed account upload is sent again ─────────────────────────
    @Test public void failedAccountUploadIsResent() throws Exception
    {
        AccountSnapshot account = new AccountSnapshot(); Consent consent = mock(Consent.class); Outbox outbox = mock(Outbox.class);
        when(consent.allows(anyString())).thenReturn(true); when(consent.accountPart(anyString())).thenReturn(true);
        TestSupport.inject(account, "client", mock(Client.class)); TestSupport.inject(account, "consent", consent); TestSupport.inject(account, "outbox", outbox);
        List<JsonObject> payloads = new ArrayList<>(); List<Consumer<ApiClient.Result>> callbacks = new ArrayList<>();
        when(outbox.submit(eq("account"), eq("/account"), any(), isNull(), any())).thenAnswer(call -> {
            payloads.add(call.getArgument(2, JsonObject.class).deepCopy()); callbacks.add(call.getArgument(4)); return true; });
        TestSupport.inject(account, "dirty", false);
        JsonObject levels = Json.obj("ATTACK", 99);
        account.part("levels", levels);
        account.tick(Instant.now()); assertEquals(1, payloads.size());
        account.part("levels", levels); account.tick(Instant.now());
        assertEquals("nothing new while the first is in flight", 1, payloads.size());
        callbacks.get(0).accept(new ApiClient.Result(400, new JsonObject(), "", true));
        TestSupport.inject(account, "dirty", false);
        account.tick(Instant.now());
        assertEquals("the same levels go again", 2, payloads.size());
        assertEquals(payloads.get(0).get("levels"), payloads.get(1).get("levels"));
        callbacks.get(1).accept(new ApiClient.Result(200, new JsonObject(), "", true));
        account.part("levels", levels); account.tick(Instant.now());
        assertEquals("accepted values are not sent twice", 2, payloads.size());
    }

    // ── BUG-4 and BUG-6: syncing and server text ─────────────────────────────
    @Test public void onlyKeyAccountOrVersionErrorsStopSyncing()
    {
        for (int status : new int[]{401, 403, 426}) { assertTrue(Integer.toString(status), SyncService.blocks(status)); }
        for (int status : new int[]{0, 400, 404, 413, 429, 500, 503}) { assertFalse(Integer.toString(status), SyncService.blocks(status)); }
    }
    @Test public void oddlyShapedNoticeIsSkippedNotThrown() throws Exception
    {
        ChatNotices notices = new ChatNotices(); Client client = mock(Client.class);
        TestSupport.inject(notices, "client", client); TestSupport.inject(notices, "notifier", mock(net.runelite.client.Notifier.class)); TestSupport.inject(notices, "config", new IroncladEventsConfig() { @Override public boolean chatNotices() { return true; } });
        notices.accept(new JsonArray());
        JsonArray lines = new JsonArray(); lines.add(new JsonObject());
        JsonArray batch = new JsonArray(); batch.add(Json.obj("id", "n1", "kind", "claim_approved", "item", "Twisted bow", "label", "Tile 1", "lines", lines));
        notices.accept(batch);
        verify(client).addChatMessage(any(), eq(""), contains("Twisted bow approved for Tile 1."), isNull());
    }
}
