package com.ironcladrs.events.notice;

import com.google.gson.*;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import java.time.Instant;
import java.util.*;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.client.Notifier;

/**
 * Only fixed templates go into RuneLite chat; remote values cannot inject formatting. At most one line a
 * minute: lines in between are held and posted as one summary, so a busy event can't flood the chat.
 */
@Singleton
public class ChatNotices
{
    @Inject private Client client;
    @Inject private Notifier notifier;
    @Inject private IroncladEventsConfig config;
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private boolean initialized;
    private final LinkedHashSet<String> recordedClaims = new LinkedHashSet<>();
    static final int GAP_SEC = 60, SHOWN = 2, MAX_HELD = 50;
    private final List<String> held = new ArrayList<>();
    private Instant quietUntil = Instant.EPOCH;
    public void reset() { seen.clear(); recordedClaims.clear(); initialized = false; held.clear(); quietUntil = Instant.EPOCH; }
    public void line(String text) { line(text, Instant.now()); }
    void line(String text, Instant now)
    {
        if (!config.chatNotices()) { return; }
        if (now.isBefore(quietUntil)) { if (held.size() < MAX_HELD) { held.add(text); } return; }
        post(text); quietUntil = now.plusSeconds(GAP_SEC);
    }
    /** Called each pulse: once the minute is up, everything held goes out as one line. */
    public void tick(Instant now)
    {
        if (held.isEmpty() || now.isBefore(quietUntil)) { return; }
        if (config.chatNotices()) { post(summary(held)); quietUntil = now.plusSeconds(GAP_SEC); }
        held.clear();
    }
    static String summary(List<String> lines)
    {
        if (lines.size() == 1) { return lines.get(0); }
        List<String> shown = new ArrayList<>();
        for (String line : lines.subList(0, Math.min(SHOWN, lines.size()))) { String trimmed = line.trim(); shown.add(trimmed.endsWith(".") ? trimmed.substring(0, trimmed.length() - 1) : trimmed); }
        int more = lines.size() - shown.size();
        return lines.size() + " updates: " + String.join("; ", shown) + (more > 0 ? "; and " + more + " more in the side panel." : ".");
    }
    /** In the member's chosen colour (#3dffbb by default). Remote values have no tags (Json.safe), so the colour can't be broken out of. */
    private void post(String text)
    { client.addChatMessage(ChatMessageType.CONSOLE, "", net.runelite.client.util.ColorUtil.wrapWithColorTag("Ironclad: " + text, config.chatNoticeColor()), null); }
    public void queued(int count) { line("couldn't reach the site; " + count + " item(s) queued."); }
    public void filed(String item, String label) { line("filed " + Json.safe(item) + " for " + Json.safe(label) + ". Waiting for staff."); }
    public void filed(String item, String label, String claimKey)
    {
        if (!recordedClaims.add(claimKey)) { return; }
        while (recordedClaims.size() > 500) { recordedClaims.remove(recordedClaims.iterator().next()); }
        filed(item,label);
    }
    public void pb(String boss, String time) { line("new personal best at " + Json.safe(boss) + ", " + Json.safe(time) + ", sent for approval."); }
    public void accept(JsonArray notices)
    {
        int n = 0;
        for (JsonElement value : notices)
        {
            if (++n > 50 || !value.isJsonObject()) { break; }
            JsonObject notice = value.getAsJsonObject(); String id = Json.text(notice, "id");
            if (id.isEmpty() || !seen.add(id) || !initialized) { continue; }
            String kind = Json.text(notice, "kind"), item = Json.safe(Json.text(notice, "item")), label = Json.safe(Json.text(notice, "label"));
            String reason = Json.safe(Json.text(notice, "reason"));
            switch (kind)
            {
                case "claim_recorded": filed(item, label, Json.text(notice, "claimKind") + ":" + Json.text(notice, "claimId")); break;
                case "claim_approved":
                    JsonArray lines = Json.array(notice, "lines");
                    line(item + " approved for " + label + ". " + (lines.size() > 0 && lines.get(0).isJsonPrimitive() ? Json.safe(lines.get(0).getAsString()) : "")); break;
                case "claim_denied": line(item + " for " + label + " was denied: " + reason); break;
                case "precheck_passed": line("precheck \"" + label + "\" passed."); break;
                case "precheck_needs_review": line("precheck \"" + label + "\" needs a staff look."); break;
                case "rank_ready": line("you look ready for " + label + ". Open a ticket in Discord to get the role."); break;
                case "progress_mismatch": line("WOM hasn't caught up; log out to the lobby to update the hiscores."); break;
                default: break;
            }
            if (config.desktopNotices() && Arrays.asList("event_starting", "event_started", "door_open", "priority_changed", "claim_approved", "claim_denied", "pb_approved", "pb_denied", "rank_ready").contains(kind))
            { notifier.notify("Ironclad: " + kind.replace('_', ' ') + (label.isEmpty() ? "" : " · " + label)); }
        }
        initialized = true;
        while (seen.size() > 500) { seen.remove(seen.iterator().next()); }
    }
}
