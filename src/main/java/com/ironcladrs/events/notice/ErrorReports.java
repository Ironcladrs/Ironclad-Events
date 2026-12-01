package com.ironcladrs.events.notice;

import com.google.gson.*;
import com.ironcladrs.events.PlayerGuard;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.queue.Consent;
import java.time.Instant;
import java.util.*;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.client.RuneLiteProperties;

/**
 * Error reports for staff triage, only with the member's "Error reports" switch on. A report says what
 * failed and how often: the route, the HTTP status and the site's error code, timings, and versions.
 * It never carries what was being uploaded (chat text, other players, screenshots), an exception's
 * message (it can hold game text), or the plugin key. Repeats are counted on one row, held in memory,
 * and sent at most once every five minutes. Confined to the client thread.
 */
@Singleton
public class ErrorReports
{
    public static final int MAX_ROWS = 20;
    static final int FIRST_DELAY_SEC = 30, EVERY_SEC = 300, STACK_LINES = 8;
    @Inject private ApiClient api;
    @Inject private PlayerGuard guard;
    @Inject private Consent consent;
    @Inject private Client client;
    private final Map<String, JsonObject> pending = new LinkedHashMap<>();
    private Instant next = Instant.EPOCH;
    private boolean sending;

    /** An upload the site refused. {@code kind} is upload_retrying or upload_failed. */
    public void upload(String kind, String feature, String route, ApiClient.Result result, int attempts, Instant queuedAt, int queueSize)
    {
        JsonObject row = row(kind, route, result.status, Json.text(result.data, "error"), "");
        row.addProperty("feature", feature);
        row.addProperty("message", Json.text(result.data, "message"));
        row.addProperty("attempts", attempts);
        row.addProperty("queuedSec", Math.max(0, java.time.Duration.between(queuedAt, Instant.now()).getSeconds()));
        row.addProperty("queueSize", queueSize);
        if (result.status == 429) { row.addProperty("retryAfterSec", result.retryAfter()); }
        site(row, result);
    }
    /** An upload thrown away before it was sent: consent changed, it expired, or it lost its picture. */
    public void discarded(String feature, String route, String reason, int attempts, Instant queuedAt, int queueSize)
    {
        JsonObject row = row("upload_discarded", route, 0, "", reason); row.addProperty("feature", feature); row.addProperty("message", reason);
        row.addProperty("attempts", attempts); row.addProperty("queueSize", queueSize);
        row.addProperty("queuedSec", Math.max(0, java.time.Duration.between(queuedAt, Instant.now()).getSeconds()));
    }
    public void sync(ApiClient.Result result)
    { JsonObject row = row("sync_failed", "/sync", result.status, Json.text(result.data, "error"), ""); row.addProperty("message", Json.text(result.data, "message")); site(row, result); }
    /** A bug in the plugin: the exception's type and the plugin's own stack lines, never its message. */
    public void exception(String where, Throwable error)
    {
        JsonObject row = row("plugin_error", "", 0, "", error.getClass().getName() + "@" + where);
        row.addProperty("exception", error.getClass().getName()); row.addProperty("where", where);
        JsonArray stack = new JsonArray();
        for (StackTraceElement frame : error.getStackTrace())
        { if (frame.getClassName().startsWith("com.ironcladrs.") && stack.size() < STACK_LINES) { stack.add(frame.toString()); } }
        row.add("stack", stack);
    }
    /** Called each pulse. Nothing is held while the switch is off. */
    public void tick(Instant now)
    {
        if (!consent.allows("diagnostics")) { pending.clear(); return; }
        if (sending || pending.isEmpty() || now.isBefore(next)) { return; }
        JsonArray reports = new JsonArray(); pending.values().forEach(reports::add); pending.clear();
        JsonObject payload = Json.obj("reports", reports, "runeliteVersion", runeLiteVersion(), "gameState", client.getGameState().name(),
            "idempotencyKey", UUID.randomUUID().toString());
        sending = true; next = now.plusSeconds(EVERY_SEC);
        // Sent once and never queued or reported again, so a failing report can't make more reports.
        api.request(guard.identity(), "POST", "/diagnostics", payload, null, null, result -> sending = false);
    }
    public void reset() { pending.clear(); sending = false; }
    public int pending() { return pending.size(); }

    /** {@code detail} only tells rows apart (a discard's reason, an exception's place); it is not sent. */
    private JsonObject row(String kind, String route, int status, String code, String detail)
    {
        // Nothing is kept while the switch is off, so a report never covers time before it was on (audit 2026-11-30).
        if (!consent.allows("diagnostics")) { return new JsonObject(); }
        String key = kind + "|" + route + "|" + status + "|" + code + "|" + detail; String now = Instant.now().toString();
        JsonObject row = pending.get(key);
        if (row != null) { row.addProperty("count", Json.number(row, "count", 1) + 1); row.addProperty("lastAt", now); return row; }
        row = Json.obj("kind", kind, "route", route, "status", status, "errorCode", code, "count", 1, "firstAt", now, "lastAt", now);
        if (pending.size() < MAX_ROWS) { pending.put(key, row); }
        if (next.isBefore(Instant.now())) { next = Instant.now().plusSeconds(FIRST_DELAY_SEC); }
        return row;
    }
    private static void site(JsonObject row, ApiClient.Result result)
    { String incident = Json.text(result.data, "incidentId"); if (!incident.isEmpty()) { row.addProperty("siteIncident", incident); } }
    private static String runeLiteVersion() { try { return RuneLiteProperties.getVersion(); } catch (RuntimeException ex) { return ""; } }
}
