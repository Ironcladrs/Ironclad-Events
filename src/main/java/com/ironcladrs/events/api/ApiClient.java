package com.ironcladrs.events.api;

import com.google.gson.*;
import com.ironcladrs.events.PlayerGuard;
import com.ironcladrs.events.api.dto.Json;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.callback.ClientThread;
import okhttp3.*;

/** All outbound traffic is fixed to this HTTPS origin. Redirects are never followed. */
@Singleton
public class ApiClient
{
    public static final String BASE_URL = "https://ironcladrs.com/ingest/plugin/v1";
    public static final String VERSION = "1.1.13";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    @Inject private OkHttpClient http;
    @Inject private Gson gson;
    @Inject private ClientThread clientThread;
    private final Set<Call> calls = ConcurrentHashMap.newKeySet();
    /** Uploads already captured: a session change (a logout) lets them finish; only cancelEverything stops them. */
    private final Set<Call> kept = ConcurrentHashMap.newKeySet();
    private OkHttpClient transport;

    /** Every endpoint the plugin may call; one missing here stalled the whole upload queue (2026-12-30, /outfit). */
    public static boolean allowed(String path)
    { return path.matches("/(hello|sync|loot|death|activity|precheck|precheck/attest|progress|account|pb|chat|diagnostics|outfit|session|recommendations/[0-9]+/response)"); }
    public void request(PlayerGuard.Identity identity, String method, String path, JsonObject payload,
                        byte[] image, String etag, Consumer<Result> callback)
    { request(identity, method, path, payload, image, etag, false, callback); }
    public void request(PlayerGuard.Identity identity, String method, String path, JsonObject payload,
                        byte[] image, String etag, boolean survivesSessionChange, Consumer<Result> callback)
    {
        if (identity == null) { callback.accept(new Result(0, Json.obj("message", "Log in and connect first."), "", false)); return; }
        if (!allowed(path))
        { throw new IllegalArgumentException("Unsupported plugin endpoint"); }
        // A drop with a screenshot can take the site more than RuneLite's default 10 seconds to file;
        // giving up early made a received upload look like an outage (user, 2026-11-30).
        if (transport == null) { transport = http.newBuilder().followRedirects(false).followSslRedirects(false)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build(); }
        HttpUrl.Builder url = HttpUrl.parse(BASE_URL + path).newBuilder();
        RequestBody body = null;
        JsonObject data = identity.payload();
        if (payload != null) { payload.entrySet().forEach(entry -> data.add(entry.getKey(), entry.getValue().deepCopy())); }
        if ("GET".equals(method))
        {
            url.addQueryParameter("rsn", identity.rsn).addQueryParameter("accountHash", Long.toString(identity.accountHash));
            url.addQueryParameter("worldTypes", data.get("worldTypes").toString());
            if (payload != null && payload.has("since")) { url.addQueryParameter("since", Json.text(payload, "since")); }
        }
        else if (!"DELETE".equals(method))
        {
            String json = gson.toJson(data);
            boolean multipart = path.equals("/loot") || path.equals("/death") || path.equals("/precheck") || path.equals("/pb");
            if (multipart)
            {
                MultipartBody.Builder parts = new MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("payload", json);
                if (image != null) { parts.addFormDataPart("screenshot", "capture.jpg", RequestBody.create(MediaType.parse("image/jpeg"), image)); }
                body = parts.build();
            }
            else { body = RequestBody.create(JSON, json); }
        }
        Request.Builder request = new Request.Builder().url(url.build()).method(method, body)
            .header("Authorization", "Bearer " + identity.key()).header("X-Ironclad-Plugin", VERSION)
            .header("X-Ironclad-Rsn", identity.rsn).header("X-Ironclad-Account-Hash", Long.toString(identity.accountHash))
            .header("X-Ironclad-World-Types", identity.payload().get("worldTypes").toString());
        if (etag != null && !etag.isEmpty()) { request.header("If-None-Match", etag); }
        Call call = transport.newCall(request.build()); calls.add(call); if (survivesSessionChange) { kept.add(call); }
        call.enqueue(new Callback()
        {
            @Override public void onFailure(Call failed, java.io.IOException ex)
            { complete(failed, new Result(0, Json.obj("message", "Couldn't reach ironcladrs.com."), "", false)); }
            @Override public void onResponse(Call finished, Response response)
            {
                try (Response closeable = response)
                {
                    JsonObject result = new JsonObject();
                    if (response.code() != 304 && response.body() != null)
                    {
                        okio.BufferedSource source = response.body().source(); source.request(MAX_RESPONSE_BYTES + 1L);
                        if (source.buffer().size() > MAX_RESPONSE_BYTES) { throw new java.io.IOException("Response too large"); }
                        String text = source.readUtf8();
                        if (!text.isEmpty()) { result = gson.fromJson(text, JsonObject.class); }
                    }
                    if (result == null) { result = new JsonObject(); }
                    String retry = response.header("Retry-After");
                    if (retry != null && retry.matches("[0-9]+")) { result.addProperty("retryAfterSec", retry); }
                    complete(finished, new Result(response.code(), result, response.header("ETag", ""), true));
                }
                catch (Exception ex) { complete(finished, new Result(0, Json.obj("message", "The site returned an unreadable response."), "", false)); }
            }
            private void complete(Call finished, Result result)
            {
                calls.remove(finished); kept.remove(finished);
                if (!finished.isCanceled()) { clientThread.invoke(() -> callback.accept(result)); }
            }
        });
    }
    /** A session change: cancels syncs and the rest, but not uploads already captured. */
    public void cancelAll() { for (Call call : calls) { if (!kept.contains(call)) { call.cancel(); calls.remove(call); } } }
    /** The plugin is turned off: everything stops. */
    public void cancelEverything() { calls.forEach(Call::cancel); calls.clear(); kept.clear(); }
    public static final class Result
    {
        public final int status;
        public final JsonObject data;
        public final String etag;
        public final boolean received;
        public Result(int status, JsonObject data, String etag, boolean received)
        { this.status = status; this.data = data; this.etag = etag; this.received = received; }
        public boolean success() { return status >= 200 && status < 300 || status == 409 && "duplicate".equals(Json.text(data, "error")); }
        public boolean retryable() { return status == 0 || status == 429 || status >= 500 && status <= 599; }
        public int retryAfter() { return Json.bounded(data, "retryAfterSec", 5, 1, 600); }
        /** The site already has this upload and is still filing it: not an outage. */
        public boolean inProgress() { return status == 503 && "in_progress".equals(Json.text(data, "error")); }
        public String message()
        {
            String text = Json.text(data, "message");
            return text.isEmpty() ? "The site could not accept this request (" + status + ")." : text.substring(0, Math.min(500, text.length()));
        }
    }
}
