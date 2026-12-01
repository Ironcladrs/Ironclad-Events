package com.ironcladrs.events.notice;

import com.google.gson.*;
import com.ironcladrs.events.PlayerGuard;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.queue.Consent;
import java.lang.reflect.Field;
import java.time.Instant;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import org.junit.*;
import org.mockito.ArgumentCaptor;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ErrorReportsTest
{
    private ErrorReports errors;
    private ApiClient api;
    private Consent consent;

    @Before public void setup() throws Exception
    {
        errors = new ErrorReports(); api = mock(ApiClient.class); consent = mock(Consent.class); Client client = mock(Client.class);
        when(consent.allows("diagnostics")).thenReturn(true); when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
        inject("api", api); inject("consent", consent); inject("client", client); inject("guard", mock(PlayerGuard.class));
    }
    private void inject(String name, Object value) throws Exception
    { Field field = ErrorReports.class.getDeclaredField(name); field.setAccessible(true); field.set(errors, value); }
    private JsonObject sent()
    {
        ArgumentCaptor<JsonObject> payload = ArgumentCaptor.forClass(JsonObject.class);
        verify(api).request(any(), eq("POST"), eq("/diagnostics"), payload.capture(), isNull(), isNull(), any());
        return payload.getValue();
    }

    @Test public void repeatsAreCountedAndSentTogetherWithWhatIsNeededToFixThem()
    {
        ApiClient.Result down = new ApiClient.Result(503, Json.obj("error", "unavailable", "message", "The plugin service is temporarily unavailable.", "incidentId", "PLG-ABC123"), "", true);
        Instant queued = Instant.now().minusSeconds(20);
        errors.upload("upload_retrying", "loot", "/loot", down, 1, queued, 2);
        errors.upload("upload_retrying", "loot", "/loot", down, 2, queued, 2);
        errors.exception("pulse", new IllegalStateException("could hold game text"));
        errors.tick(Instant.now());
        verify(api, never()).request(any(), any(), any(), any(), any(), any(), any());
        errors.tick(Instant.now().plusSeconds(ErrorReports.FIRST_DELAY_SEC + 1));
        JsonObject payload = sent(); JsonArray reports = payload.getAsJsonArray("reports");
        assertEquals(2, reports.size()); assertEquals("LOGGED_IN", Json.text(payload, "gameState"));
        JsonObject upload = reports.get(0).getAsJsonObject();
        assertEquals("upload_retrying", Json.text(upload, "kind")); assertEquals("/loot", Json.text(upload, "route"));
        assertEquals(503, Json.number(upload, "status", 0)); assertEquals("unavailable", Json.text(upload, "errorCode"));
        assertEquals(2, Json.number(upload, "count", 0)); assertEquals(2, Json.number(upload, "attempts", 0));
        assertEquals("PLG-ABC123", Json.text(upload, "siteIncident")); assertTrue(Json.number(upload, "queuedSec", 0) >= 20);
        JsonObject bug = reports.get(1).getAsJsonObject();
        assertEquals("java.lang.IllegalStateException", Json.text(bug, "exception"));
        assertFalse("an exception's message can hold game text, so it is never sent", payload.toString().contains("could hold game text"));
        assertEquals(0, errors.pending());
    }
    @Test public void nothingIsHeldOrSentWithTheSwitchOff()
    {
        when(consent.allows("diagnostics")).thenReturn(false);
        errors.sync(new ApiClient.Result(0, Json.obj("message", "Couldn't reach ironcladrs.com."), "", false));
        errors.tick(Instant.now().plusSeconds(600));
        assertEquals(0, errors.pending()); verify(api, never()).request(any(), any(), any(), any(), any(), any(), any());
    }
    @Test public void atMostOneSendEveryFiveMinutesAndBounded()
    {
        for (int i = 0; i < ErrorReports.MAX_ROWS + 5; i++) { errors.discarded("loot", "/loot", "reason " + i, 0, Instant.now(), 0); }
        assertEquals(ErrorReports.MAX_ROWS, errors.pending());
        Instant first = Instant.now().plusSeconds(ErrorReports.FIRST_DELAY_SEC + 1); errors.tick(first);
        errors.sync(new ApiClient.Result(500, new JsonObject(), "", true));
        errors.tick(first.plusSeconds(60)); errors.tick(first.plusSeconds(ErrorReports.EVERY_SEC - 1));
        verify(api, times(1)).request(any(), any(), any(), any(), any(), any(), any());
    }
    @Test public void failuresWhileTheSwitchIsOffAreNeverSentLater()
    {
        when(consent.allows("diagnostics")).thenReturn(false);
        errors.sync(new ApiClient.Result(500, new JsonObject(), "", true));
        when(consent.allows("diagnostics")).thenReturn(true);
        assertEquals(0, errors.pending());
        errors.tick(Instant.now().plusSeconds(600)); verify(api, never()).request(any(), any(), any(), any(), any(), any(), any());
    }
}
