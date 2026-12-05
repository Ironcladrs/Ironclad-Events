package com.ironcladrs.events;

import com.google.gson.*;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.queue.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import org.junit.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class OutboxTest
{
    private Outbox outbox;
    private ApiClient api;
    private Consent consent;
    private PlayerGuard guard;
    private final List<JsonObject> sent = new ArrayList<>();
    private Consumer<ApiClient.Result> callback;
    @Before public void setup() throws Exception
    {
        outbox = new Outbox(); api = mock(ApiClient.class); consent = mock(Consent.class); guard = mock(PlayerGuard.class);
        when(consent.allowsFor(anyString(), any())).thenAnswer(a -> consent.allows(a.getArgument(0))); when(consent.allows(anyString())).thenReturn(true); when(guard.identity()).thenReturn(TestSupport.identity()); when(guard.generation()).thenReturn(1L);
        TestSupport.inject(outbox, "api", api); TestSupport.inject(outbox, "consent", consent); TestSupport.inject(outbox, "guard", guard);
        TestSupport.inject(outbox, "config", new IroncladEventsConfig() {}); TestSupport.inject(outbox, "notices", mock(ChatNotices.class)); TestSupport.inject(outbox, "errors", mock(com.ironcladrs.events.notice.ErrorReports.class));
        doAnswer(call -> { sent.add(call.getArgument(3, JsonObject.class).deepCopy()); callback = call.getArgument(7); return null; })
            .when(api).request(any(), anyString(), anyString(), any(), nullable(byte[].class), nullable(String.class), anyBoolean(), any());
    }
    @Test public void retryReusesIdempotencyKeyAndPayload()
    {
        assertTrue(outbox.submit("loot", "/loot", Json.obj("occurredAt", "fixed"), null, ignored -> {}));
        callback.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        outbox.pump(Instant.now().plusSeconds(6)); assertEquals(2, sent.size()); assertEquals(sent.get(0), sent.get(1));
        callback.accept(new ApiClient.Result(200, new JsonObject(), "", true)); assertEquals(0, outbox.size());
    }
    @Test public void boundedAndNoUploadWithoutConsent()
    {
        for (int i = 0; i < 30; i++) { assertTrue(outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {})); }
        assertFalse(outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {})); assertEquals(30, outbox.size());
        when(consent.allows(anyString())).thenReturn(false);
        callback.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        for (int i = 0; i < 40; i++) { outbox.pump(Instant.now().plusSeconds(10)); }
        assertEquals("each one is withdrawn when its switch goes off", 0, outbox.size()); assertEquals(1, sent.size());
        assertFalse(outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {})); assertEquals(1, sent.size());
    }
    // 2026-12-01: a drop followed by a logout was lost. Uploads go as the account they were captured on.
    @Test public void aLogoutKeepsTheQueueAndEachUploadGoesAsItsOwnAccount()
    {
        List<PlayerGuard.Identity> as = new ArrayList<>();
        doAnswer(call -> { as.add(call.getArgument(0)); callback = call.getArgument(7); return null; })
            .when(api).request(any(), anyString(), anyString(), any(), nullable(byte[].class), nullable(String.class), anyBoolean(), any());
        PlayerGuard.Identity me = TestSupport.identity();
        outbox.submit("loot", "/loot", Json.obj("n", 1), null, ignored -> {});
        outbox.submit("loot", "/loot", Json.obj("n", 2), null, ignored -> {});
        Consumer<ApiClient.Result> inFlight = callback;
        when(guard.identity()).thenReturn(null); when(guard.generation()).thenReturn(2L);   // logged out
        List<ApiClient.Result> told = new ArrayList<>();
        assertTrue("captured before the logout, sent after it", outbox.submit(me, "deaths", "/death", Json.obj("n", 3), null, told::add));
        inFlight.accept(new ApiClient.Result(200, new JsonObject(), "", true));                // the answer still lands
        outbox.pump(Instant.now()); callback.accept(new ApiClient.Result(200, new JsonObject(), "", true));
        outbox.pump(Instant.now()); callback.accept(new ApiClient.Result(200, new JsonObject(), "", true));
        assertEquals(0, outbox.size()); assertEquals(1, told.size());
        assertEquals(Arrays.asList(me, me, me), as);
    }
    @Test public void nonRetryableFailureIsDropped()
    { outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {}); callback.accept(new ApiClient.Result(403, new JsonObject(), "", true)); assertEquals(0, outbox.size()); }
    @Test public void deathImagesHaveIndependentConsentFromDropImages() throws Exception
    {
        TestSupport.inject(outbox,"config",new IroncladEventsConfig() { @Override public boolean deathScreenshots(){return true;} });
        byte[] image = new byte[]{1,2,3};
        assertTrue(outbox.submit("deaths","/death",Json.obj("at",Instant.now()),image,ignored -> {}));
        verify(api).request(any(),eq("POST"),eq("/death"),any(),eq(image),isNull(),anyBoolean(),any());
    }

    // 2026-11-30: "couldn't reach the site" filled chat when the site only asked to slow down.
    @Test public void slowDownIsNotAnOutageAndIsReported() throws Exception
    {
        ChatNotices notices = mock(ChatNotices.class); com.ironcladrs.events.notice.ErrorReports errors = mock(com.ironcladrs.events.notice.ErrorReports.class);
        TestSupport.inject(outbox, "notices", notices); TestSupport.inject(outbox, "errors", errors);
        outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {});
        callback.accept(new ApiClient.Result(429, Json.obj("error", "slow_down"), "", true));
        verify(notices, never()).queued(anyInt()); assertEquals(1, outbox.size());
        verify(errors).upload(eq("upload_retrying"), eq("loot"), eq("/loot"), any(), eq(1), any(), eq(1));
    }
    // 2026-11-30: a screenshot drop the site was still filing showed "couldn't reach the site".
    @Test public void stillFilingIsNotAnOutage() throws Exception
    {
        ChatNotices notices = mock(ChatNotices.class); com.ironcladrs.events.notice.ErrorReports errors = mock(com.ironcladrs.events.notice.ErrorReports.class);
        TestSupport.inject(outbox, "notices", notices); TestSupport.inject(outbox, "errors", errors);
        outbox.submit("loot", "/loot", new JsonObject(), null, ignored -> {});
        JsonObject filing = Json.obj("error", "in_progress"); filing.addProperty("retryAfterSec", 5);
        callback.accept(new ApiClient.Result(503, filing, "", true));
        verify(notices, never()).queued(anyInt()); verifyNoInteractions(errors); assertEquals(1, outbox.size());
    }
    @Test public void anOutageIsToldOnceUntilTheQueueEmpties() throws Exception
    {
        ChatNotices notices = mock(ChatNotices.class); TestSupport.inject(outbox, "notices", notices);
        outbox.submit("loot", "/loot", Json.obj("n", 1), null, ignored -> {}); outbox.submit("loot", "/loot", Json.obj("n", 2), null, ignored -> {});
        callback.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        outbox.pump(Instant.now().plusSeconds(6)); callback.accept(new ApiClient.Result(200, new JsonObject(), "", true));
        outbox.pump(Instant.now().plusSeconds(7)); callback.accept(new ApiClient.Result(0, new JsonObject(), "", false));
        verify(notices, times(1)).queued(anyInt());
        outbox.pump(Instant.now().plusSeconds(30)); callback.accept(new ApiClient.Result(200, new JsonObject(), "", true)); assertEquals(0, outbox.size());
        outbox.submit("loot", "/loot", Json.obj("n", 3), null, ignored -> {}); outbox.pump(Instant.now().plusSeconds(60));
        callback.accept(new ApiClient.Result(503, new JsonObject(), "", true));
        verify(notices, times(2)).queued(anyInt());
    }
    @Test public void aRefusedProgressSnapshotIsDroppedAndItsOwnerTold()
    {
        List<ApiClient.Result> told = new ArrayList<>();
        outbox.submit("progress", "/progress", new JsonObject(), null, told::add);
        callback.accept(new ApiClient.Result(429, Json.obj("retryAfterSec", 120), "", true));
        assertEquals(0, outbox.size()); assertEquals(1, told.size()); assertEquals(429, told.get(0).status);
    }
}
