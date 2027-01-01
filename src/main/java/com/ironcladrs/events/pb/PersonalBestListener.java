package com.ironcladrs.events.pb;

import com.google.gson.*;
import com.ironcladrs.events.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.Screenshots;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.progress.KillCountCollector;
import com.ironcladrs.events.queue.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.regex.*;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

/**
 * Pair completion timing with the game's KC line; never infer a PB during combat.
 * The last time line before the KC is the one that counts, as in Dink: ToA posts
 * the last room's time ("Challenge complete: The Wardens") before the raid's, so
 * keeping the first sent a room PB as the raid's (user, 2026-12-05: a 7:04 solo
 * raid). ToB is the exception: its wave line carries the raid time first.
 * The Fractured Archive counts only its "Total completion time" line, which may come a few
 * ticks after the count; Ocellus's own line was being sent as the raid's, always as solo
 * (CJ, 2027-01-01: "everything classified as solo and times are just from ocellus").
 */
@Singleton
public class PersonalBestListener
{
    /** Ticks the Fractured Archive's total line may trail its count by. */
    private static final int ARCHIVE_WAIT = 5;
    private static final Pattern TIME = Pattern.compile("(?:Duration|time|Subdued in):? ([0-9:]+(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    @Inject private Client client;
    @Inject private IroncladEventsConfig config;
    @Inject private PlayerGuard guard;
    @Inject private Consent consent;
    @Inject private Outbox outbox;
    @Inject private KillCountCollector kc;
    @Inject private GearSnapshot gear;
    @Inject private Screenshots screenshots;
    @Inject private ChatNotices notices;
    private JsonObject pending;
    private Timing pendingTiming;
    private int pendingTick;
    private final Set<String> sent = new HashSet<>();
    @Subscribe public void onChatMessage(ChatMessage event)
    {
        if (!consent.allows("pbs")) { return; }
        if (event.getType() != ChatMessageType.GAMEMESSAGE && event.getType() != ChatMessageType.FRIENDSCHATNOTIFICATION) { return; }
        Timing timing = parseTiming(Text.removeTags(event.getMessage())); if (timing == null) { return; }
        int tick = client.getTickCount();
        Timing previous = pending != null && tick - pendingTick <= (pendingTiming.archive ? ARCHIVE_WAIT : 1) ? pendingTiming : null;
        if (latest(previous, timing) == previous) { return; }
        // Gear only matters if this line is the record; a later line may still replace it.
        pending = timing.newBest ? gear.capture() : new JsonObject(); pending.addProperty("timeMs", timing.ms); pending.addProperty("at", Instant.now().toString());
        pendingTiming = timing; pendingTick = tick;
    }
    @Subscribe public void onGameTick(GameTick event)
    {
        if (pending == null) { return; }
        int tick = client.getTickCount();
        boolean archive = pendingTiming.archive;
        if (!consent.allows("pbs") || tick - pendingTick > (archive ? ARCHIVE_WAIT : 1)) { pending = null; pendingTiming = null; return; }
        KillCountCollector.Count count = archive ? archiveCount(tick) : kc.latest(tick);
        if (count == null) { return; }
        // A room's time beside the raid's count (Ocellus's) is never the raid's time: the total line comes on its own.
        if (!fits(pendingTiming, count.name)) { pending = null; pendingTiming = null; return; }
        JsonObject payload = pending; boolean newBest = pendingTiming.newBest; pending = null; pendingTiming = null;
        if (!newBest) { return; }
        payload.addProperty("boss", count.name); payload.addProperty("killCount", count.count); payload.addProperty("teamSize", teamSize(count.name));
        String unique = count.name + ":" + count.count + ":" + Json.number(payload, "timeMs", 0);
        if (!sent.add(unique)) { return; }
        if (sent.size() > 100) { sent.clear(); sent.add(unique); }
        PlayerGuard.Identity who = guard.identity();
        Consumer<byte[]> send = image -> {
            { outbox.submit(who, "pbs", "/pb", payload, image, result -> { if (result.success() && result.status != 409 && !Json.flag(result.data, "duplicate")) { notices.pb(count.name, format(Json.number(payload, "timeMs", 0))); } }); }
        };
        if (config.pbScreenshots()) { screenshots.capture(send); } else { send.accept(null); }
    }
    /** A time line the game posted, and whether it says it is a new record. */
    public static final class Timing
    {
        public final long ms; public final boolean newBest, tob, archive;
        Timing(long ms, boolean newBest, boolean tob, boolean archive) { this.ms = ms; this.newBest = newBest; this.tob = tob; this.archive = archive; }
    }
    public static Timing parseTiming(String text)
    {
        if (text.startsWith("Preparation")) { return null; }
        // TOB's wave time can precede challenge time in the same message.
        int challenge = text.startsWith("Wave") ? text.indexOf("Theatre of Blood") : -1;
        String line = challenge < 0 ? text : text.substring(challenge);
        Long ms = parseTime(line); if (ms == null) { return null; }
        String lower = line.toLowerCase(Locale.ROOT);
        boolean archive = lower.contains("fractured archive") && lower.contains("total completion time");
        return new Timing(ms, lower.contains("(new personal best)"), challenge >= 0, archive);
    }
    /** Dink's rule: a later time line replaces an earlier one, except that ToB keeps its first and the Archive its total. */
    public static Timing latest(Timing previous, Timing next)
    {
        if (previous == null) { return next; }
        if (previous.tob || previous.archive && !next.archive) { return previous; }
        return next;
    }
    /** The Fractured Archive's count takes only its total line, and that line only the Archive's count. */
    public static boolean fits(Timing timing, String boss) { return timing.archive == isArchive(boss); }
    public static boolean isArchive(String boss) { return KillCountCollector.key(boss).replaceFirst("^the ", "").equals("fractured archive"); }
    private KillCountCollector.Count archiveCount(int tick)
    {
        KillCountCollector.Count count = kc.get("Fractured Archive");
        return count != null && Math.abs(tick - count.tick) <= ARCHIVE_WAIT ? count : null;
    }
    public static Long parseNewBest(String text)
    {
        // "Personal best: 1:23" alone reports an old PB; only the new-PB marker proves a new record.
        if (!text.toLowerCase(Locale.ROOT).contains("(new personal best)")) { return null; }
        return parseTime(text);
    }
    static Long parseTime(String text)
    {
        Matcher matcher = TIME.matcher(text); if (!matcher.find()) { return null; }
        try
        {
            String[] components = matcher.group(1).split(":"); if (components.length > 3) { return null; }
            BigDecimal seconds = BigDecimal.ZERO;
            for (String part : components) { seconds = seconds.multiply(BigDecimal.valueOf(60)).add(new BigDecimal(part)); }
            long ms = seconds.multiply(BigDecimal.valueOf(1000)).longValueExact(); return ms > 0 && ms < 86_400_000 ? ms : null;
        }
        catch (ArithmeticException | NumberFormatException ex) { return null; }
    }
    private int teamSize(String name)
    {
        if (isArchive(name)) { return archiveParty(); }
        if (name.startsWith("Chambers of Xeric")) { return Math.max(1, Math.min(100, client.getVarbitValue(VarbitID.RAIDS_CLIENT_PARTYSIZE))); }
        int[] members = name.startsWith("Tombs of Amascut")
            ? new int[]{VarbitID.TOA_CLIENT_P1, VarbitID.TOA_CLIENT_P2, VarbitID.TOA_CLIENT_P3, VarbitID.TOA_CLIENT_P4, VarbitID.TOA_CLIENT_P5, VarbitID.TOA_CLIENT_P6, VarbitID.TOA_CLIENT_P7}
            : name.startsWith("Theatre of Blood") ? new int[]{VarbitID.TOB_CLIENT_P1, VarbitID.TOB_CLIENT_P2, VarbitID.TOB_CLIENT_P3, VarbitID.TOB_CLIENT_P4} : new int[0];
        int size = 1; for (int varbit : members) { if (client.getVarbitValue(varbit) != 0) { size++; } } return size;
    }
    /** The Archive's party list holds a name for each member, the player included (Dink reads it the same way). */
    private int archiveParty()
    {
        int[] names = {VarClientID.TFA_CLIENT_NAME0, VarClientID.TFA_CLIENT_NAME1, VarClientID.TFA_CLIENT_NAME2, VarClientID.TFA_CLIENT_NAME3,
            VarClientID.TFA_CLIENT_NAME4, VarClientID.TFA_CLIENT_NAME5, VarClientID.TFA_CLIENT_NAME6, VarClientID.TFA_CLIENT_NAME7};
        int size = 0; for (int varc : names) { String name = client.getVarcStrValue(varc); if (name != null && !name.trim().isEmpty()) { size++; } }
        return Math.max(1, size);
    }
    public static String format(long ms) { return (ms / 60000) + ":" + String.format(Locale.ROOT, "%06.3f", (ms % 60000) / 1000.0); }
    public void reset() { pending = null; pendingTiming = null; sent.clear(); }
}
