package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.sync.SyncService;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import org.junit.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SyncServiceTest
{
    private SyncService sync;
    private PlayerGuard guard;
    private final List<String> paths = new ArrayList<>();
    private Consumer<ApiClient.Result> callback;
    @Before public void setup() throws Exception
    {
        sync = new SyncService(); guard = mock(PlayerGuard.class); ApiClient api = mock(ApiClient.class);
        when(guard.identity()).thenReturn(TestSupport.identity()); when(guard.generation()).thenReturn(1L);
        TestSupport.inject(sync, "guard", guard); TestSupport.inject(sync, "api", api); TestSupport.inject(sync,"rarity",new com.ironcladrs.events.filters.RarityTable());
        TestSupport.inject(sync, "config", new IroncladEventsConfig() { @Override public boolean connect() { return true; } });
        TestSupport.inject(sync, "notices", mock(ChatNotices.class)); TestSupport.inject(sync, "errors", mock(com.ironcladrs.events.notice.ErrorReports.class));
        doAnswer(call -> { paths.add(call.getArgument(2)); callback = call.getArgument(6); return null; })
            .when(api).request(any(), anyString(), anyString(), any(), nullable(byte[].class), nullable(String.class), any());
    }
    @Test public void helloThenSyncThen304RetainsEvents()
    {
        sync.tick(Instant.now()); assertEquals(Collections.singletonList("/hello"), paths);
        callback.accept(new ApiClient.Result(200, Json.obj("minVersion", "1.0.0", "features", Json.obj("loot", true)), "", true));
        assertEquals("/sync", paths.get(1));
        JsonArray events = new JsonArray(); events.add(Json.obj("id", 91));
        callback.accept(new ApiClient.Result(200, Json.obj("cursor", "n:1", "events", events), "etag", true));
        // Past the idle wait and its random spread (up to a quarter more).
        sync.tick(Instant.now().plusSeconds(751)); callback.accept(new ApiClient.Result(304, new JsonObject(), "", true));
        assertEquals(1, sync.state().events().size()); assertTrue(sync.state().linked);
    }
    @Test public void logoutStopsPollingAndStaleCallbacks()
    {
        sync.tick(Instant.now()); Consumer<ApiClient.Result> old = callback;
        when(guard.identity()).thenReturn(null); when(guard.generation()).thenReturn(2L); sync.tick(Instant.now().plusSeconds(1000));
        old.accept(new ApiClient.Result(200, new JsonObject(), "", true)); assertFalse(sync.state().linked); assertEquals(1, paths.size());
    }
    @Test public void permanentAuthFailureDoesNotLoop()
    {
        sync.tick(Instant.now()); callback.accept(new ApiClient.Result(401, Json.obj("message", "Invalid key."), "", true));
        sync.tick(Instant.now().plusSeconds(3600)); assertEquals(1, paths.size()); assertEquals("Invalid key.", sync.state().message);
    }
    @Test public void exponentialBackoffAndUpgradeChecks()
    {
        assertEquals(20, SyncService.backoff(1)); assertEquals(40, SyncService.backoff(2)); assertEquals(600, SyncService.backoff(100));
        assertTrue(SyncService.compareVersions("1.0.0", "1.1.0") < 0); assertEquals(0, SyncService.compareVersions("1.0.0", "1.0"));
        sync.tick(Instant.now()); callback.accept(new ApiClient.Result(200, Json.obj("minVersion", "2.0.0"), "", true)); assertFalse(sync.state().linked); assertEquals(1, paths.size());
    }
    @Test public void serverSwitchChangesApplyDuringSync()
    {
        sync.tick(Instant.now());
        callback.accept(new ApiClient.Result(200, Json.obj("minVersion", "1.0.0", "features", Json.obj("loot", true)), "", true));
        callback.accept(new ApiClient.Result(200, Json.obj("features", Json.obj("loot", false), "etag", "bad\r\nheader"), "", true));
        assertFalse(sync.state().feature("loot"));
        sync.tick(Instant.now().plusSeconds(751));
        callback.accept(new ApiClient.Result(200, Json.obj("features", Json.obj("loot", true)), "", true));
        assertTrue(sync.state().feature("loot"));
    }

    // 2026-12-01: "the event password flashes with every plugin sync". The codeword at every step of the cycle.
    @Test public void theCodewordStaysThroughEverySync()
    {
        List<String> seen = new ArrayList<>(); sync.listen(state -> seen.add(String.valueOf(com.ironcladrs.events.ui.CodewordOverlayProbe.word(state))));
        sync.tick(Instant.now());
        callback.accept(new ApiClient.Result(200, Json.obj("minVersion", "1.0.0"), "", true));
        JsonArray events = new JsonArray(); events.add(Json.obj("id", 91, "state", "live", "codeword", "Pumpkin"));
        callback.accept(new ApiClient.Result(200, Json.obj("cursor", "n:1", "events", events), "etag", true));
        sync.tick(Instant.now().plusSeconds(601)); callback.accept(new ApiClient.Result(304, new JsonObject(), "", true));
        sync.tick(Instant.now().plusSeconds(1300)); callback.accept(new ApiClient.Result(200, Json.obj("cursor", "n:2", "events", events), "etag2", true));
        sync.tick(Instant.now().plusSeconds(2000)); callback.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        int first = seen.indexOf("Pumpkin"); assertTrue(first > 0);
        for (String word : seen.subList(first, seen.size())) { assertEquals("never blank between syncs, even a failed one", "Pumpkin", word); }
    }

    // 2026-12-07: hundreds of plugins that failed together must not all retry on the same second.
    @Test public void waitsAreSpreadByUpToAQuarter()
    {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int i = 0; i < 2000; i++)
        {
            long wait = SyncService.spread(60); seen.add(wait);
            assertTrue("never shorter", wait >= 60); assertTrue("at most a quarter more", wait <= 75);
        }
        assertTrue("actually spread", seen.size() > 5);
        assertEquals(0, SyncService.spread(0));
    }
}
