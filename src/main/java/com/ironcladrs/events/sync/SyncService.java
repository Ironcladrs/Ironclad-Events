package com.ironcladrs.events.sync;

import com.google.gson.*;
import com.ironcladrs.events.*;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.notice.ErrorReports;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;

/** Hello binds a session before any uploads. Stale callbacks cannot publish into a new account. */
@Singleton
public class SyncService
{
    @Inject private PlayerGuard guard;
    @Inject private IroncladEventsConfig config;
    @Inject private ApiClient api;
    @Inject private ChatNotices notices;
    @Inject private ErrorReports errors;
    @Inject private com.ironcladrs.events.filters.RarityTable rarity;
    private SessionState state = SessionState.empty("Connect in settings to get started.");
    private Consumer<SessionState> listener = ignored -> {};
    private boolean busy, blocked, switchesStale;
    private long generation = -1;
    private Instant next = Instant.EPOCH, lastManual = Instant.EPOCH, lastRead = Instant.EPOCH;
    private int failures;
    private String cursor = "", etag = "";

    public SessionState state() { return state; }
    public boolean current() { return state.linked && generation == guard.generation(); }
    public void listen(Consumer<SessionState> listener) { this.listener = listener; listener.accept(state); }
    public void reset()
    {
        generation = guard.generation(); busy = false; blocked = false; failures = 0;
        cursor = ""; etag = ""; next = Instant.EPOCH; lastRead = Instant.EPOCH; switchesStale = false;
        notices.reset();
        publish(SessionState.empty(!config.connect() ? "Connect in settings to get started."
            : guard.identity() == null ? "Log in on a standard world with a valid plugin key." : "Connecting…"));
    }
    public void tick(Instant now)
    {
        guard.refresh();
        if (generation != guard.generation()) { reset(); }
        if (guard.identity() == null || blocked || busy || now.isBefore(next)) { return; }
        if (!state.linked) { hello(now, false); } else if (switchesStale) { hello(now, true); } else { sync(now); }
    }
    /**
     * An upload switch changed: tell the site on the next pulse (it shows members which are on),
     * keeping the session and its events. Several switches changed together send one hello.
     */
    public void switchesChanged() { switchesStale = true; }
    /** Something the member sent changed what the site shows (a team plan answer): read it again on the next pulse. */
    public void soon() { next = Instant.EPOCH; }
    public void manual(Instant now)
    {
        if (now.isBefore(lastManual.plusSeconds(10)) || now.isBefore(lastRead.plusSeconds(20))) { return; }
        lastManual = now; next = now; tick(now);
    }
    private void hello(Instant now, boolean refresh)
    {
        switchesStale = false;
        JsonObject switches = Json.obj("connect", config.connect());
        for (String key : IroncladEventsConfig.UPLOAD_KEYS) { switches.addProperty(key, IroncladEventsConfig.upload(config, key)); }
        JsonObject payload = Json.obj("pluginVersion", ApiClient.VERSION, "switches", switches, "idempotencyKey", UUID.randomUUID());
        long expected = generation; busy = true;
        api.request(guard.identity(), "POST", "/hello", payload, null, null, result -> {
            if (expected != guard.generation()) { return; } busy = false;
            if (!result.success()) { failure(result, now); return; }
            if (compareVersions(ApiClient.VERSION, Json.text(result.data, "minVersion")) < 0)
            { blocked = true; publish(SessionState.empty("Update Ironclad Events to connect.")); return; }
            failures = 0; next = Instant.EPOCH;
            JsonObject hello = result.data.deepCopy(); rarity.update(Json.object(hello, "rarity")); hello.remove("rarity");
            if (refresh) { publish(new SessionState(true, state.message, state.syncedAt, hello, state.syncView())); return; }
            publish(new SessionState(true, "Connected", null, hello, new JsonObject()));
            tick(Instant.now());
        });
    }
    private void sync(Instant now)
    {
        long expected = generation; busy = true; lastRead = now;
        api.request(guard.identity(), "GET", "/sync", Json.obj("since", cursor), null, etag, result -> {
            if (expected != guard.generation()) { return; } busy = false;
            if (result.status == 304)
            {
                failures = 0; next = Instant.now().plusSeconds(spread(interval(Instant.now())));
                publish(new SessionState(true, "Connected", Instant.now(), state.helloView(), state.syncView())); return;
            }
            if (!result.success()) { failure(result, Instant.now()); return; }
            failures = 0;
            cursor = Json.text(result.data, "cursor"); etag = result.etag.isEmpty() ? Json.text(result.data, "etag") : result.etag;
            if (!etag.matches("[\\x20-\\x7E]{0,200}")) { etag = ""; }
            JsonObject hello = state.hello();
            if (result.data.has("features")) { hello.add("features", Json.object(result.data, "features")); }
            publish(new SessionState(true, "Connected", Instant.now(), hello, result.data));
            // Scheduled before the notices: a bad notice must not cause an immediate re-poll (audit BUG-6).
            next = Instant.now().plusSeconds(spread(interval(Instant.now())));
            notices.accept(Json.array(result.data, "notices"));
        });
    }
    private void failure(ApiClient.Result result, Instant now)
    {
        failures++; errors.sync(result);
        next = now.plusSeconds(spread(Math.max(result.status == 429 ? result.retryAfter() : 0, backoff(failures))));
        // Only a bad key, an unlinked account or an outdated plugin stops syncing until the member acts;
        // any other error (a passing 400 or 404 during a site deploy) backs off and tries again (audit BUG-4).
        if (blocks(result.status)) { blocked = true; }
        boolean linked = state.linked && !blocks(result.status);
        publish(new SessionState(linked, result.message(), state.syncedAt, state.helloView(), state.syncView()));
    }
    private int interval(Instant now)
    {
        boolean active = state.hasLiveEvent(now);
        for (JsonElement value : state.eventsView())
        {
            if (!value.isJsonObject()) { continue; }
            Instant start = Json.time(Json.text(value.getAsJsonObject(), "startsAt"));
            if (start != null && start.isAfter(now) && !start.isAfter(now.plusSeconds(3600))) { active = true; }
        }
        // Hunting a boss bounty: sync as often as in a live event, so its count shows within minutes, not ten.
        if (!com.ironcladrs.events.progress.ProgressBatcher.bountyMetrics(state.syncView()).isEmpty()) { active = true; }
        return Json.bounded(Json.object(state.helloView(), "poll"), active ? "liveSec" : "idleSec", active ? 60 : 600, 20, 3600);
    }
    public static boolean blocks(int status) { return status == 401 || status == 403 || status == 426; }
    /**
     * Up to a quarter more, at random: every plugin that failed during a site restart would
     * otherwise retry on the same second, and the same at each sync after (user, 2026-12-07).
     */
    public static long spread(long seconds) { return seconds + ThreadLocalRandom.current().nextLong(seconds / 4 + 1); }
    public static int backoff(int failures) { return Math.min(600, 20 * (1 << Math.min(5, Math.max(0, failures - 1)))); }
    public static int compareVersions(String left, String right)
    {
        if (!right.matches("[0-9]+(?:\\.[0-9]+){0,3}")) { return right.isEmpty() ? 0 : -1; }
        String[] a = left.split("\\."), b = right.split("\\.");
        try { for (int i = 0; i < Math.max(a.length, b.length); i++)
        { int cmp = Integer.compare(i < a.length ? Integer.parseInt(a[i]) : 0, i < b.length ? Integer.parseInt(b[i]) : 0); if (cmp != 0) { return cmp; } } }
        catch (NumberFormatException ex) { return -1; }
        return 0;
    }
    private void publish(SessionState nextState) { state = nextState; listener.accept(nextState); }
}
