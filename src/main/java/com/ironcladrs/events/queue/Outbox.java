package com.ironcladrs.events.queue;

import com.google.gson.*;
import com.ironcladrs.events.*;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.notice.ErrorReports;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Memory-only queue, confined to the client thread. Each entry is sent with the account it was captured on,
 * so a logout or a new session never empties it or sends an upload as another account (2026-12-01).
 */
@Singleton
public class Outbox
{
    public static final int CAPACITY = 30;
    /** Screenshots held while the site is unreachable; past this, drops, deaths and PBs queue without one. */
    public static final int IMAGE_BUDGET = 8_000_000;
    @Inject private ApiClient api;
    @Inject private PlayerGuard guard;
    @Inject private Consent consent;
    @Inject private IroncladEventsConfig config;
    @Inject private ChatNotices notices;
    @Inject private ErrorReports errors;
    @Inject private com.ironcladrs.events.sync.SyncService sync;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private Instant nextAttempt = Instant.EPOCH;
    private boolean busy, outage;
    private Consumer<String> status = ignored -> {};

    public void listen(Consumer<String> listener) { status = listener; }
    public int size() { return entries.size(); }
    /** Only when the plugin is turned off: everything in flight is cancelled too. */
    public void clear() { entries.clear(); busy = false; outage = false; nextAttempt = Instant.EPOCH; }
    public boolean submit(String feature, String path, JsonObject data, byte[] screenshot, Consumer<ApiClient.Result> callback)
    { return submit(guard.identity(), feature, path, data, screenshot, callback); }
    /** For an upload captured on {@code who}, which may have logged out since (a drop, then a logout). */
    public boolean submit(PlayerGuard.Identity who, String feature, String path, JsonObject data, byte[] screenshot, Consumer<ApiClient.Result> callback)
    {
        if (!consent.allowsFor(feature, who)) { status.accept("Enable this upload in settings first, and check the connection."); return false; }
        if (entries.size() >= CAPACITY) { status.accept("Upload queue full. Please use the site for this submission."); return false; }
        // Precheck pictures are the proof itself, so they are always kept.
        if (screenshot != null && !"prechecks".equals(feature) && heldImageBytes() + screenshot.length > IMAGE_BUDGET) { screenshot = null; }
        JsonObject payload = data.deepCopy();
        if (!payload.has("idempotencyKey")) { payload.addProperty("idempotencyKey", UUID.randomUUID().toString()); }
        entries.add(new Entry(who, feature, path, payload, screenshot, Instant.now(), callback));
        pump(Instant.now()); return true;
    }
    public void pump(Instant now)
    {
        if (busy || entries.isEmpty() || now.isBefore(nextAttempt)) { return; }
        Entry entry = entries.peek();
        if (!consent.allowsFor(entry.feature, entry.who) || now.isAfter(entry.created.plusSeconds(900)))
        { discard(entry, "An unsent upload was discarded after consent changed or it expired."); return; }
        if (now.isBefore(entry.due)) { return; }
        if (entry.attempts >= 3 && (sync.state().syncedAt == null || sync.state().syncedAt.isBefore(entry.due))) { return; }
        busy = true;
        // Each feature has its own screenshot switch, re-read at send time; precheck pictures are always asked for.
        boolean pictures = "deaths".equals(entry.feature) ? config.deathScreenshots() : "pbs".equals(entry.feature) ? config.pbScreenshots()
            : "loot".equals(entry.feature) || "pkLoot".equals(entry.feature) ? config.screenshots() : "prechecks".equals(entry.feature);
        byte[] image = pictures ? entry.image : null;
        if ("/precheck".equals(entry.path) && image == null) { busy = false; discard(entry, "A precheck without its picture was not sent."); return; }
        // Kept through a session change (ApiClient.cancelAll leaves uploads alone), so its answer always arrives.
        // A request that can't even start must not leave the queue busy forever: Send my look's path was missing from
        // the client's list, the throw kept busy set, and every upload behind it waited (CJ, 2026-12-30: "6 waiting to send").
        try { send(entry, image); }
        catch (RuntimeException ex) { busy = false; discard(entry, "This upload could not be sent."); errors.exception("outbox", ex); }
    }
    private void send(Entry entry, byte[] image)
    {
        api.request(entry.who, "POST", entry.path, entry.payload, image, null, true, result -> {
            if (!entries.contains(entry)) { return; } busy = false;
            if (result.success())
            {
                entries.remove(entry); entry.callback.accept(result);
                if (entries.isEmpty()) { outage = false; }
                status.accept(result.status == 409 ? "Already received by the site." : "Received by the site.");
            }
            else if (result.inProgress() && !snapshot(entry.feature))
            {
                // The site has this upload and is still filing it (a screenshot drop can take a while): not an
                // outage, so no chat line and no error report; ask again when the site says (user, 2026-11-30).
                entry.attempts++; entry.due = Instant.now().plusSeconds(result.retryAfter()); nextAttempt = entry.due;
                status.accept("The site is still filing this; checking again shortly.");
            }
            else if (result.retryable() && !snapshot(entry.feature))
            {
                entry.attempts++; entry.due = Instant.now().plusSeconds(Math.max(delay(entry.attempts), result.status == 429 ? result.retryAfter() : 0));
                nextAttempt = entry.due;
                errors.upload("upload_retrying", entry.feature, entry.path, result, entry.attempts, entry.created, entries.size());
                // Only a site that can't be reached is an outage, told once until the queue empties. A "slow down"
                // is not one: it put "couldn't reach the site" in chat over and over (2026-11-30).
                boolean down = result.status == 0 || result.status >= 500;
                if (down && !outage) { outage = true; notices.queued(entries.size()); }
                status.accept(down ? "Couldn't reach the site; " + entries.size() + " upload(s) queued." : "The site asked to slow down; " + entries.size() + " upload(s) waiting.");
            }
            else
            {
                entries.remove(entry); entry.callback.accept(result);
                errors.upload("upload_failed", entry.feature, entry.path, result, entry.attempts + 1, entry.created, entries.size());
                if (entries.isEmpty()) { outage = false; }
                status.accept(result.message());
            }
        });
    }
    /**
     * Every entry that leaves without being sent tells its owner, so it can be collected again or its
     * card shown again (audit BUG-2). clear() doesn't: it only runs when the identity changed, and
     * every owner is reset then too.
     */
    private void discard(Entry entry, String reason)
    {
        entries.remove(entry); entry.callback.accept(new ApiClient.Result(0, Json.obj("message", reason), "", false));
        errors.discarded(entry.feature, entry.path, reason, entry.attempts, entry.created, entries.size());
        if (entries.isEmpty()) { outage = false; }
        status.accept(reason);
    }
    /** Progress is a snapshot of current totals; the next one replaces it, so a refused one is dropped, not retried. */
    static boolean snapshot(String feature) { return "progress".equals(feature); }
    private int heldImageBytes() { int total = 0; for (Entry entry : entries) { if (entry.image != null) { total += entry.image.length; } } return total; }
    public static int delay(int attempt) { return attempt <= 1 ? 5 : attempt == 2 ? 15 : 60; }
    private static final class Entry
    {
        final PlayerGuard.Identity who; final String feature, path; final JsonObject payload; final byte[] image;
        final Instant created; final Consumer<ApiClient.Result> callback;
        Instant due = Instant.EPOCH; int attempts;
        Entry(PlayerGuard.Identity who, String feature, String path, JsonObject payload, byte[] image, Instant created, Consumer<ApiClient.Result> callback)
        { this.who = who; this.feature = feature; this.path = path; this.payload = payload; this.image = image; this.created = created; this.callback = callback; }
    }
}
