package com.ironcladrs.events.sync;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.WorkExecutor;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import okhttp3.*;

/**
 * Links this plugin to a member's account without copying a key. Only runs while Connect is on, so the
 * third-party warning has been accepted first. The site hands the key to whoever holds the private poll
 * secret, which never leaves this object; the key goes straight into the Plugin key setting.
 */
@Slf4j
@Singleton
public class AccountLinker
{
    public static final String BASE_URL = "https://ironcladrs.com/api/plugin-link";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int MAX_RESPONSE_BYTES = 10_000;

    /** What the panel shows. Immutable so the Swing thread can read it safely. */
    public static final class State
    {
        public enum Phase { IDLE, STARTING, WAITING, LINKED, FAILED }
        public final Phase phase; public final String code, url, message;
        public State(Phase phase, String code, String url, String message) { this.phase = phase; this.code = code; this.url = url; this.message = message; }
        public static final State IDLE_STATE = new State(Phase.IDLE, "", "", "");
    }

    @Inject private OkHttpClient http;
    @Inject private Gson gson;
    @Inject private ClientThread clientThread;
    @Inject private ConfigManager configManager;
    @Inject private IroncladEventsConfig config;
    @Inject private WorkExecutor work;
    private final Set<Call> calls = ConcurrentHashMap.newKeySet();
    private volatile Consumer<State> listener = state -> {};
    private volatile State state = State.IDLE_STATE;
    private volatile ScheduledFuture<?> next;
    private volatile String secret = "";
    private volatile long attempt;
    /** When the site said the code expires; poll retries stop there. */
    private volatile long deadline;
    private volatile int pollEvery = 3;

    public void listen(Consumer<State> listener) { this.listener = listener; listener.accept(state); }
    public State state() { return state; }

    // ── Start, poll, finish ──────────────────────────────────────────────────
    public void start()
    {
        if (!config.connect()) { publish(new State(State.Phase.FAILED, "", "", "Turn on Connect to ironcladrs.com in the plugin's settings first.")); return; }
        cancel(); long mine = ++attempt;
        publish(new State(State.Phase.STARTING, "", "", "Asking ironcladrs.com for a link code..."));
        post("/start", new JsonObject(), mine, null, result -> {
            String code = Json.text(result, "code"), url = Json.text(result, "url");
            secret = Json.text(result, "secret");
            if (code.isEmpty() || secret.isEmpty() || !url.startsWith("https://ironcladrs.com/"))
            { fail(mine, Json.text(result, "message").isEmpty() ? "Couldn't start linking. Try again in a minute." : Json.text(result, "message")); return; }
            // Says what the site really shows (user, 2026-11-29: members said it didn't go the way the plugin said).
            publish(new State(State.Phase.WAITING, code, url, "Your browser should open ironcladrs.com/plugin. Log in with Discord if it asks, check the code matches, then press Link my account there."));
            deadline = System.currentTimeMillis() + 1000L * Json.bounded(result, "expiresIn", 600, 60, 900);
            pollEvery = Json.bounded(result, "pollEvery", 3, 2, 30);
            schedulePoll(mine, pollEvery);
        });
    }
    private void schedulePoll(long mine, int seconds)
    {
        if (mine != attempt) { return; }
        next = work.schedule(() -> poll(mine, seconds), seconds);
    }
    private void poll(long mine, int seconds)
    {
        State now = state; if (mine != attempt || now.phase != State.Phase.WAITING) { return; }
        // A dropped connection, a restart or a busy site while waiting is not the end of the link:
        // check again, more slowly, until the code expires (user, 2026-11-29: "couldn't reach the site").
        Runnable retry = () -> {
            if (System.currentTimeMillis() >= deadline) { fail(mine, "Couldn't reach ironcladrs.com before the code expired. Press Link my account to try again."); return; }
            schedulePoll(mine, Math.min(30, seconds * 2));
        };
        post("/poll", Json.obj("code", now.code, "secret", secret), mine, retry, result -> {
            String status = Json.text(result, "status"), key = Json.text(result, "key");
            if ("approved".equals(status) && key.matches("ice_[A-Za-z0-9_-]{43}"))
            {
                secret = "";
                // Saving the key fires ConfigChanged, which reconnects with it.
                clientThread.invoke(() -> configManager.setConfiguration(IroncladEventsConfig.GROUP, "apiKey", key));
                publish(new State(State.Phase.LINKED, now.code, "", "Linked. Connecting to your account..."));
            }
            else if ("pending".equals(status)) { schedulePoll(mine, pollEvery); }
            // Only the site saying so ends the link; an empty or odd answer (a restart, a redirect) is retried.
            else if ("expired".equals(status)) { fail(mine, "That code expired. Press Link my account to get a new one."); }
            else { retry.run(); }
        });
    }
    public void cancel()
    {
        attempt++; secret = "";
        ScheduledFuture<?> pending = next; if (pending != null) { pending.cancel(false); next = null; }
        calls.forEach(Call::cancel); calls.clear();
        if (state.phase != State.Phase.IDLE) { publish(State.IDLE_STATE); }
    }

    // ── Plumbing ─────────────────────────────────────────────────────────────
    private void fail(long mine, String message)
    { if (mine == attempt) { secret = ""; publish(new State(State.Phase.FAILED, "", "", message)); } }
    private void publish(State next) { state = next; listener.accept(next); }
    /** {@code retry}, when given, handles a failure that may pass (no connection, 429, 5xx) instead of failing. */
    private void post(String path, JsonObject body, long mine, Runnable retry, Consumer<JsonObject> success)
    {
        OkHttpClient transport = http.newBuilder().followRedirects(false).followSslRedirects(false).build();
        Request request = new Request.Builder().url(BASE_URL + path).post(RequestBody.create(JSON, gson.toJson(body))).build();
        Call call = transport.newCall(request); calls.add(call);
        call.enqueue(new Callback()
        {
            @Override public void onFailure(Call failed, IOException ex)
            {
                calls.remove(failed); if (failed.isCanceled() || mine != attempt) { return; }
                if (retry != null) { retry.run(); } else { fail(mine, "Couldn't reach ironcladrs.com. Check your connection and try again."); }
            }
            @Override public void onResponse(Call finished, Response response)
            {
                calls.remove(finished);
                try (Response closeable = response)
                {
                    if (finished.isCanceled() || mine != attempt) { return; }
                    // Before reading the body: a proxy's error page during a restart isn't JSON.
                    if (retry != null && (response.code() == 429 || response.code() >= 500)) { retry.run(); return; }
                    JsonObject result = new JsonObject();
                    if (response.body() != null)
                    {
                        okio.BufferedSource source = response.body().source(); source.request(MAX_RESPONSE_BYTES + 1L);
                        if (source.buffer().size() > MAX_RESPONSE_BYTES) { throw new IOException("Response too large"); }
                        String text = source.readUtf8(); if (!text.isEmpty()) { JsonObject parsed = gson.fromJson(text, JsonObject.class); if (parsed != null) { result = parsed; } }
                    }
                    if (response.code() == 429) { fail(mine, "Too many link attempts. Wait a few minutes, then try again."); return; }
                    if (response.code() >= 400) { fail(mine, Json.text(result, "message").isEmpty() ? "Linking failed (" + response.code() + "). Try again." : Json.text(result, "message")); return; }
                    success.accept(result);
                }
                catch (Exception ex) { log.debug("Link response unreadable", ex); fail(mine, "The site returned an unreadable answer. Try again."); }
            }
        });
    }
}
