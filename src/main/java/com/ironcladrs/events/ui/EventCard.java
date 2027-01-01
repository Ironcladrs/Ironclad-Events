package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.sync.EventView;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.awt.*;
import java.util.Set;
import javax.swing.*;
import net.runelite.client.ui.FontManager;
import net.runelite.client.game.ItemManager;

/**
 * Every event type is rendered from the member's revealed server view, with no local rule engine.
 * The event and the team are the two boxes (with their countdown and score bars); everything else is a
 * foldable section that only appears when the server sent something for it, so a quiet event stays short.
 * Redesigned 2026-11-27 (user: "the data presented in the plugin should be presented better").
 */
public final class EventCard extends JPanel
{
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm").withZone(ZoneId.systemDefault());
    private static final Color[] MEDALS = {Ui.GOLD, Ui.SILVER, Ui.BRONZE};

    private LiveProgress liveProgress;
    /** Current XP and kill counts by metric; updates the Live progress numbers in place. */
    public void live(java.util.Map<String, Long> totals) { if (liveProgress != null) { liveProgress.live(totals); } }

    public EventCard(JsonObject event, JsonArray claims, ItemManager items, IroncladPanel.Actions actions, PrecheckList prechecks, boolean captainAvailable, Set<String> closed)
    { this(event, claims, items, actions, prechecks, captainAvailable, closed, new java.util.HashMap<>()); }

    /** `memory` is the panel's own map of what the member picked (board, tile, Board or List), kept across syncs. */
    public EventCard(JsonObject event, JsonArray claims, ItemManager items, IroncladPanel.Actions actions, PrecheckList prechecks, boolean captainAvailable, Set<String> closed, java.util.Map<String, String> memory)
    {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); setAlignmentX(LEFT_ALIGNMENT);
        long id = Json.number(event, "id", -1); String key = "e" + id + ":";

        // ── The event card (Proposal note 3): name, Live tag and type; time left with a grey bar;
        //    your team's rank and score with a green bar; the end date and a Rules button ──
        JPanel top = new JPanel(new BorderLayout(8, 0)); top.setOpaque(true); top.setBackground(Ui.BOX_HEAD);
        top.add(Pics.label(Pics.item(net.runelite.api.gameval.ItemID.TRAIL_CLUE_BEGINNER, 30), 32, 30), BorderLayout.WEST);
        top.setBorder(BorderFactory.createEmptyBorder(8, Ui.BOX_PAD_H, 8, Ui.BOX_PAD_H)); top.setAlignmentX(LEFT_ALIGNMENT);
        JPanel words = Ui.column(); words.setOpaque(false); top.add(words, BorderLayout.CENTER);
        words.add(Ui.bold(Json.text(event, "name"), Ui.CARD_WIDTH - 40)); Ui.gap(words, 5);
        Instant now = Instant.now(), start = Json.time(Json.text(event, "startsAt")), end = Json.time(Json.text(event, "endsAt"));
        boolean live = "live".equals(Json.text(event, "state")) && (start == null || !start.isAfter(now)) && (end == null || end.isAfter(now));
        boolean ended = end != null && !end.isAfter(now);
        String type = Json.text(event, "typeLabel");
        JLabel typeLabel = new JLabel(Ui.plain(type)); typeLabel.setForeground(Ui.MUTED); typeLabel.setFont(FontManager.getRunescapeSmallFont());
        words.add(Ui.line(live ? Ui.pill("Live", Ui.DONE) : ended ? Ui.pill("Ended", Ui.RED_TEXT) : Ui.pill("Upcoming", Ui.MUTED), type.isEmpty() ? null : typeLabel));
        add(Ui.fit(top));
        JPanel card = Ui.column(); card.setOpaque(true); card.setBackground(Ui.BOX_BODY);
        card.setBorder(BorderFactory.createEmptyBorder(6, Ui.BOX_PAD_H, Ui.BOX_PAD_V, Ui.BOX_PAD_H)); add(card);
        if (start != null && start.isAfter(now)) { card.add(Ui.row("Time", "Starts in " + Ui.span(Duration.between(now, start).toMinutes()), false)); }
        else if (end != null)
        {
            card.add(Ui.row("Time", end.isAfter(now) ? Ui.span(Duration.between(now, end).toMinutes()) + " left" : "Finished", false));
            if (start != null && end.isAfter(start))
            { Ui.gap(card, 3); card.add(Ui.track((double) Duration.between(start, now).toMinutes() / Duration.between(start, end).toMinutes(), Ui.MUTED)); }
        }
        JsonObject team = Json.object(event, "team");
        if (team.size() > 0)
        {
            long rank = Json.number(team, "rank", 0), of = Json.number(team, "of", 0); String score = Json.text(team, "scoreText");
            Ui.gap(card, 8);
            // "Team Anvil #2 of 6" on the left, the score on the right, a green bar under (design canvas).
            card.add(standingLine(Json.text(team, "name"), rank > 0 ? "#" + rank + " of " + of : "", score));
            double f = Ui.fraction(score); if (!Double.isNaN(f)) { Ui.gap(card, 4); card.add(Ui.track(f, Ui.DONE)); }
        }
        else
        {
            int place = 0; JsonArray all = Json.array(event, "standings");
            for (JsonElement value : all)
            {
                place++;
                if (!value.isJsonObject() || !Json.flag(value.getAsJsonObject(), "mine")) { continue; }
                long rank = Json.number(value.getAsJsonObject(), "rank", place);
                Ui.gap(card, 8); card.add(standingLine("You", "#" + rank + " of " + Json.number(event, "playerCount", all.size()), Json.text(value.getAsJsonObject(), "scoreText")));
            }
        }
        JPanel foot = new JPanel(new BorderLayout(6, 0)); foot.setOpaque(false);
        JLabel when = new JLabel(end == null ? "" : (ended ? "Ended " : "Ends ") + WHEN.format(end)); when.setForeground(Ui.MUTED); when.setFont(FontManager.getRunescapeSmallFont());
        foot.add(when, BorderLayout.CENTER);
        String rules = Json.text(event, "rulesUrl");
        if (Ui.allowedLink(rules))
        {
            JButton r = Ui.button("Rules", () -> net.runelite.client.util.LinkBrowser.browse(rules)); r.setToolTipText("Open the event rules on ironcladrs.com");
            r.setIcon(Pics.sprite(net.runelite.api.gameval.SpriteID.ICON_COMPASS, 16)); r.setIconTextGap(5); r.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Ui.EDGE), BorderFactory.createEmptyBorder(3, 6, 3, 6)));
            foot.add(r, BorderLayout.EAST);
        }
        Ui.gap(card, 6); card.add(Ui.fit(foot));
        if (!EventView.supported(event)) { Ui.gap(card, 4); card.add(Ui.text(EventView.message(event), Ui.CARD_WIDTH)); Ui.gap(card, 6); Ui.link(card, "Open event on site", Json.text(event, "url")); return; }

        // ── Prechecks: something to do now, so straight under the event ──
        int owed = Json.array(event, "prechecksOwed").size();
        if (owed > 0 && prechecks != null)
        { Ui.section(this, key + "prechecks", "Prechecks", owed + " owed" + (prechecks.countsReady() ? " \u00b7 counts ready" : ""), Ui.GOLD, closed).add(prechecks); }

        // ── The board's place (Proposal note 6): Domination's close calls and kingdoms, Battleship's
        //    fleet, otherwise the task list. Same place in the order for every event type. ──
        JsonArray closeCalls = Json.array(event, "closeCalls"), areas = Json.array(event, "areas");
        JsonObject fleet = Json.object(event, "fleet");
        if (closeCalls.size() > 0)
        {
            JPanel body = Ui.section(this, key + "close", "Close calls", Integer.toString(closeCalls.size()), closed);
            int n = 0;
            for (JsonElement value : closeCalls)
            {
                if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject(); boolean risk = "risk".equals(Json.text(row, "kind"));
                if (n++ > 0) { Ui.gap(body, 6); }
                JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
                JLabel name = Ui.name(Json.text(row, "name")); name.setForeground(Color.WHITE); line.add(name, BorderLayout.CENTER);
                line.add(Ui.pill(risk ? "At risk" : "In reach", risk ? Ui.RED_TEXT : Ui.GOLD), BorderLayout.EAST);
                body.add(Ui.fit(line)); body.add(Ui.muted(Json.text(row, "text"), Ui.WIDTH));
                String accepts = Json.text(row, "accepts");
                if (!accepts.isEmpty()) { body.add(Ui.muted("Counts: " + accepts, Ui.WIDTH)); }
            }
        }
        if (areas.size() > 0) { kingdoms(areas, key, closed); }
        if (fleet.size() > 0) { fleet(fleet, key, closed); }
        JsonArray tasks = Json.array(event, "tasks"), boards = Json.array(event, "boards");
        if (tasks.size() > 0)
        {
            int done = 0; for (JsonElement task : tasks) { if (task.isJsonObject() && Json.flag(task.getAsJsonObject(), "done")) { done++; } }
            if (BoardView.drawable(boards, tasks))
            {
                // A bingo board the site sends the shape of (Proposal notes 5 and 6): drawn at its size.
                JPanel body = Ui.section(this, key + "tasks", boards.size() > 1 ? "Boards" : "Board", done + " of " + tasks.size() + " done", closed);
                body.add(new BoardView(event, boards, tasks, items, memory, key));
            }
            else
            {
                // Domination's territories are its tasks: under the kingdoms they're the full searchable list.
                JPanel body = Ui.section(this, key + "tasks", areas.size() > 0 ? "All territories" : "Tasks", done + " of " + tasks.size() + " done", closed);
                body.add(new TaskList(tasks, items, memory, key));
                Ui.gap(body, 6); Ui.textLink(body, "Open board on site", Json.text(event, "url"));
            }
        }

        // ── Team plan (Proposal note 7): the captain's message, steps, and asks ──
        JsonObject priority = Json.object(event, "priority"); JsonArray steps = Json.array(event, "nextSteps"), recommendations = Json.array(event, "recommendations");
        boolean planned = !Json.text(priority, "text").isEmpty() || steps.size() > 0 || recommendations.size() > 0;
        if (planned || team.size() > 0)
        {
            int unanswered = 0;
            for (JsonElement value : recommendations) { if (value.isJsonObject() && Json.text(value.getAsJsonObject(), "response").isEmpty()) { unanswered++; } }
            String count = unanswered > 0 ? unanswered + " ask" + (unanswered == 1 ? "" : "s") : recommendations.size() > 0 ? "Answered" : !planned ? "No plan yet" : null;
            JPanel body = Ui.section(this, key + "now", "Team plan", count, unanswered > 0 ? Ui.GOLD : Ui.MUTED, closed);
            if (!planned)
            {
                body.add(Ui.muted("Your captain hasn't set a plan yet. It shows here as soon as they save one on the team page.", Ui.WIDTH));
                for (JsonElement value : Json.array(event, "links"))
                { if (value.isJsonObject() && "My team".equals(Json.text(value.getAsJsonObject(), "label"))) { Ui.gap(body, 4); Ui.link(body, "Open team page", Json.text(value.getAsJsonObject(), "url")); } }
            }
            String message = Json.text(priority, "text");
            if (!message.isEmpty())
            {
                JPanel quote = Ui.column(); quote.setBackground(Ui.BOX_HEAD); quote.setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 6));
                quote.add(Ui.text(message, Ui.CARD_WIDTH)); Ui.gap(quote, 5); quote.add(Ui.muted("From your captain", Ui.CARD_WIDTH));
                body.add(Ui.fit(quote)); Ui.gap(body, 6);
            }
            int count2 = 0;
            for (JsonElement value : steps)
            {
                if (++count2 > 3) { break; } if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject();
                boolean done = Json.flag(row, "done"); String text = Json.text(row, "text");
                // A step is "Zulrah uniques: 1/3": its task's picture, the name, a tick when done or the count, and a bar for counts (design canvas).
                int split = text.lastIndexOf(": "); String name = split > 0 ? text.substring(0, split) : text, progress = split > 0 ? text.substring(split + 2) : "";
                double part = done ? Double.NaN : Ui.fraction(progress.isEmpty() ? text : progress);
                JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
                int item = Pics.itemFor(tasks, name);
                line.add(Pics.label(item > 0 ? Pics.item(item, 20) : null, 20, 20), BorderLayout.WEST);
                line.add(Ui.text(name, Ui.WIDTH - 60), BorderLayout.CENTER);
                if (done) { JLabel tick = new JLabel(new Ui.Mark(Ui.Mark.Kind.DONE)); tick.getAccessibleContext().setAccessibleName("Done"); line.add(tick, BorderLayout.EAST); }
                else if (!progress.isEmpty()) { JLabel c = new JLabel(Ui.plain(progress)); c.setFont(FontManager.getRunescapeSmallFont()); c.setForeground(Ui.MUTED); line.add(c, BorderLayout.EAST); }
                line.getAccessibleContext().setAccessibleName((done ? "Done: " : "") + text);
                if (count2 > 1) { Ui.gap(body, 6); }
                body.add(Ui.fit(line));
                if (!Double.isNaN(part)) { Ui.gap(body, 5); body.add(Ui.track(part, Ui.DONE)); }
            }
            int shown = 0;
            for (JsonElement value : recommendations)
            {
                if (++shown > 50) { break; } if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject(); long recommendation = Json.number(row, "id", -1);
                JPanel ask = Ui.column(); ask.setBackground(Ui.BOX_HEAD); ask.setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 6)); Ui.gap(body, 6); body.add(ask);
                // The tile the captain means, above their note (CJ, 2027-01-01: "It also does not attach tile its referencing?").
                String asked = Json.text(row, "text"), target = Json.text(row, "target"); int askItem = Pics.itemFor(tasks, target.isEmpty() ? asked : target);
                JPanel question = new JPanel(new BorderLayout(6, 0)); question.setOpaque(false);
                if (askItem > 0) { question.add(Pics.label(Pics.item(askItem, 20), 20, 20), BorderLayout.WEST); }
                int askWidth = Ui.CARD_WIDTH - (askItem > 0 ? 26 : 0);
                if (target.isEmpty()) { question.add(Ui.text(asked, askWidth), BorderLayout.CENTER); }
                else { JPanel lines = Ui.column(); lines.setOpaque(false); lines.add(Ui.bold(target, askWidth)); if (!asked.isEmpty() && !asked.equals(target)) { Ui.gap(lines, 3); lines.add(Ui.text(asked, askWidth)); } question.add(lines, BorderLayout.CENTER); }
                ask.add(Ui.fit(question));
                String response = Json.text(row, "response");
                Ui.gap(ask, 6);
                JLabel said = Ui.muted(response.isEmpty() ? "Your captain is waiting for your answer." : "You said: " + spoken(response), Ui.CARD_WIDTH);
                if (response.isEmpty()) { said.setForeground(Ui.GOLD); }
                if (captainAvailable)
                {
                    String[][] options = {{"on_it", "On it"}, {"done", "Done"}, {"cant", "Can't"}};
                    JButton[] buttons = new JButton[options.length];
                    for (int i = 0; i < options.length; i++)
                    {
                        String[] o = options[i]; boolean picked = o[0].equals(response);
                        // The answer shows at once (CJ, 2027-01-01: "clicking another button does noting until plugin syncs again").
                        buttons[i] = Ui.seg(o[1], picked, () ->
                        {
                            for (int j = 0; j < buttons.length; j++) { Ui.segOn(buttons[j], buttons[j].getText().equals(o[1])); }
                            Ui.retext(said, "You said: " + spoken(o[0]), Ui.CARD_WIDTH); said.setForeground(Ui.MUTED);
                            actions.respond(recommendation, o[0]);
                        });
                    }
                    ask.add(Ui.segs(buttons));
                }
                else { ask.add(Ui.muted("Answer this on the site for now.", Ui.CARD_WIDTH)); }
                // Unanswered asks wait in gold; an answer is repeated back, muted (design canvas).
                if (captainAvailable || !response.isEmpty()) { Ui.gap(ask, 6); ask.add(said); }
            }
        }

        // ── Standings (Proposal note 8): the top 5 with a bar each; your row filled; medal ranks ──
        JsonArray standings = Json.array(event, "standings");
        if (standings.size() > 0)
        {
            String mineRank = team.size() > 0 && Json.number(team, "rank", 0) > 0 ? "#" + Json.number(team, "rank", 0) + " of " + Json.number(team, "of", 0) : null;
            JPanel body = Ui.section(this, key + "standings", "Standings", mineRank, closed); int rank = 0; double top1 = Double.NaN;
            for (JsonElement value : standings) { if (value.isJsonObject()) { top1 = Ui.leading(Json.text(value.getAsJsonObject(), "scoreText")); break; } }
            for (JsonElement value : standings)
            {
                if (++rank > 5) { break; } if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject();
                double v = Ui.leading(Json.text(row, "scoreText"));
                if (rank > 1) { Ui.gap(body, 2); }
                body.add(standing(rank, Json.text(row, "name"), Json.text(row, "scoreText"), Json.flag(row, "mine"), top1 > 0 && !Double.isNaN(v) ? v / top1 : Double.NaN));
            }
            // Below 5th: a gap row, then your own row (Proposal note 8).
            long myRank = Json.number(team, "rank", 0);
            if (team.size() > 0 && myRank > 5)
            {
                JLabel dots = Ui.muted("...", Ui.WIDTH); dots.setHorizontalAlignment(SwingConstants.CENTER); body.add(dots);
                double v = Ui.leading(Json.text(team, "scoreText"));
                body.add(standing((int) myRank, Json.text(team, "name"), Json.text(team, "scoreText"), true, top1 > 0 && !Double.isNaN(v) ? v / top1 : Double.NaN));
            }
            String behind = behind(standings);
            if (!behind.isEmpty()) { Ui.gap(body, 4); body.add(Ui.muted(behind, Ui.WIDTH)); }
            String board = Json.text(event, "url");
            for (JsonElement value : Json.array(event, "links"))
            { if (value.isJsonObject() && "Standings".equals(Json.text(value.getAsJsonObject(), "label"))) { board = Json.text(value.getAsJsonObject(), "url"); } }
            Ui.gap(body, 6); Ui.textLink(body, "Full standings on site", board);
        }

        // ── Live progress (only when there is some); counts live from the site's start (LiveProgress) ──
        JsonArray progressRows = Json.array(event, "progress");
        if (progressRows.size() > 0)
        {
            int openRows = LiveProgress.open(progressRows);
            JPanel progress = Ui.section(this, key + "progress", "Live progress", openRows == progressRows.size() ? Integer.toString(openRows) : openRows + " open", closed);
            liveProgress = new LiveProgress(progress, progressRows);
        }
    }

    /**
     * Domination's kingdoms (user, 2026-12-09: "small drop down menus for territories"): each kingdom is
     * a row with who holds it, folded shut; opening it lists its territories with your team's count
     * against the count to beat. Older bots send no territories, and the row simply doesn't open.
     */
    private void kingdoms(JsonArray areas, String key, Set<String> closed)
    {
        int ours = 0; for (JsonElement value : areas) { if (value.isJsonObject() && "yours".equals(Json.text(value.getAsJsonObject(), "status"))) { ours++; } }
        JPanel body = Ui.section(this, key + "areas", "Kingdoms", ours + " of " + areas.size() + " held", closed);
        int n = 0;
        for (JsonElement value : areas)
        {
            if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject(); String status = Json.text(row, "status");
            if (n++ > 0) { Ui.gap(body, 4); }
            JLabel tag = Ui.pill("yours".equals(status) ? "Yours" : "theirs".equals(status) ? "Theirs" : "Open", "yours".equals(status) ? Ui.DONE : "theirs".equals(status) ? Ui.RED_TEXT : Ui.MUTED);
            JsonArray territories = Json.array(row, "territories");
            if (territories.size() == 0) { body.add(Ui.line(tag, Ui.bold(Json.text(row, "name"), Ui.CARD_WIDTH - 60))); body.add(Ui.muted(Json.text(row, "text"), Ui.WIDTH)); continue; }
            Ui.fold(body, key + "kingdom:" + Json.text(row, "name"), Json.text(row, "name"), tag, Json.text(row, "text"), closed, list -> {
                int m = 0;
                for (JsonElement t : territories)
                {
                    if (!t.isJsonObject()) { continue; } JsonObject territory = t.getAsJsonObject();
                    if (m++ > 0) { Ui.gap(list, 4); }
                    list.add(territory(territory));
                }
            });
        }
    }

    /** "on_it" → "On it": an answer as the member reads it back. */
    static String spoken(String response)
    { String words = response.replace('_', ' '); return words.isEmpty() ? "" : Character.toUpperCase(words.charAt(0)) + words.substring(1); }

    /** One territory: name and your count against the count to beat, coloured by who holds it, and a line saying so. */
    static JPanel territory(JsonObject t)
    {
        String status = Json.text(t, "status"), holder = Json.text(t, "holder");
        long mine = Json.number(t, "mine", 0), best = Json.number(t, "best", 0);
        JPanel box = Ui.column(); box.setOpaque(false);
        JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
        JLabel name = Ui.name(Json.text(t, "name")); name.setForeground(Ui.TEXT); line.add(name, BorderLayout.CENTER);
        JLabel score = new JLabel(String.format("%,d / %,d", mine, best)); score.setFont(FontManager.getRunescapeSmallFont());
        score.setForeground("yours".equals(status) ? Ui.DONE : "theirs".equals(status) ? Ui.RED_TEXT : Ui.MUTED);
        score.setToolTipText("Your team " + mine + ", " + ("yours".equals(status) ? "next best " : "to beat ") + best);
        line.add(score, BorderLayout.EAST); box.add(Ui.fit(line));
        String says = "yours".equals(status) ? (mine - best > 0 ? "Yours by " + (mine - best) : "Yours")
            : "theirs".equals(status) ? holder + " leads by " + (best - mine)
            : "contested".equals(status) ? "Tied, so nobody holds it" : "Nobody has scored yet";
        box.add(Ui.muted(says, Ui.WIDTH - 20));
        String accepts = Json.text(t, "accepts");
        // What counts shows on the row, the full list wrapped on hover (CJ, 2027-01-01: "it doesnt show what drops
        // are avail until you hover over", and the hover ran off the screen as one line).
        if (!accepts.isEmpty())
        {
            box.add(Ui.muted("Counts: " + TaskList.shortCounts(accepts), Ui.WIDTH - 20));
            box.setToolTipText("<html><body style='width:220px'>Counts: " + Ui.html(Ui.plain(accepts)) + "</body></html>");
        }
        return box;
    }

    /** "2 tiles behind Team Forge": how far your row is behind the place above it, when both scores are numbers. */
    static String behind(JsonArray standings)
    {
        JsonObject above = null;
        for (JsonElement value : standings)
        {
            if (!value.isJsonObject()) { continue; } JsonObject row = value.getAsJsonObject();
            if (Json.flag(row, "mine"))
            {
                if (above == null) { return ""; }
                String a = Json.text(above, "scoreText"), m = Json.text(row, "scoreText");
                double gap = Ui.leading(a) - Ui.leading(m);
                if (Double.isNaN(gap) || gap <= 0) { return ""; }
                String unit = a.replaceFirst("^\\s*-?\\d[\\d,]*(?:\\.\\d+)?\\s*", "").trim();
                String amount = gap == Math.rint(gap) ? String.format("%,d", (long) gap) : String.format("%,.1f", gap);
                return amount + (unit.isEmpty() || unit.contains("/") ? "" : " " + unit) + " behind " + Ui.plain(Json.text(above, "name"));
            }
            above = row;
        }
        return "";
    }

    /** "Team Anvil #2 of 6" (rank in silver) on the left and the score, muted, on the right. */
    private static JPanel standingLine(String who, String rank, String score)
    {
        JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
        JLabel left = new JLabel("<html>" + Ui.html(who) + (rank.isEmpty() ? "" : " <font color='#BEC4CC'>" + Ui.html(rank) + "</font>") + "</html>");
        left.setFont(FontManager.getRunescapeSmallFont()); left.setForeground(Ui.TEXT); line.add(left, BorderLayout.CENTER);
        JLabel right = new JLabel(Ui.plain(score)); right.setFont(FontManager.getRunescapeSmallFont()); right.setForeground(Ui.MUTED); line.add(right, BorderLayout.EAST);
        return Ui.fit(line);
    }

    private static JLabel big(String text)
    { JLabel label = new JLabel(Ui.plain(text)); label.setFont(FontManager.getRunescapeBoldFont().deriveFont(18f)); label.setForeground(Color.WHITE); label.setAlignmentX(LEFT_ALIGNMENT); return label; }

    /** One standings line: a medal-coloured rank, the team, its score and a bar; your team on a filled row. */
    private static JPanel standing(int rank, String name, String score, boolean mine, double fraction)
    {
        JPanel box = Ui.column(); box.setOpaque(mine); box.setBackground(Ui.FILL); box.setBorder(BorderFactory.createEmptyBorder(4, 4, 5, 4));
        JPanel row = new JPanel(new BorderLayout(6, 0)); row.setOpaque(false);
        JLabel place = new JLabel(Integer.toString(rank)); place.setFont(FontManager.getRunescapeBoldFont()); place.setPreferredSize(new Dimension(14, 14));
        place.setForeground(rank <= 3 ? MEDALS[rank - 1] : Ui.MUTED);
        JLabel team = Ui.name(name + (mine ? " (you)" : "")); team.setForeground(mine ? Color.WHITE : Ui.TEXT); if (mine) { team.setFont(FontManager.getRunescapeBoldFont()); }
        JLabel value = new JLabel(Ui.plain(score)); value.setForeground(mine ? Color.WHITE : Ui.MUTED); value.setFont(FontManager.getRunescapeSmallFont());
        row.add(place, BorderLayout.WEST); row.add(team, BorderLayout.CENTER); row.add(value, BorderLayout.EAST); box.add(Ui.fit(row));
        if (!Double.isNaN(fraction)) { Ui.gap(box, 4); box.add(Ui.track(fraction, mine ? Color.WHITE : Ui.MUTED)); }
        return Ui.fit(box);
    }

    /** Enemy ship types (sunk or afloat), buoys found of each type, your shots and your own fleet. */
    private void fleet(JsonObject fleet, String key, Set<String> closed)
    {
        JsonArray ships = Json.array(fleet, "ships"); int sunk = 0;
        for (JsonElement value : ships) { if (value.isJsonObject() && Json.flag(value.getAsJsonObject(), "sunk")) { sunk++; } }
        String enemy = Json.text(fleet, "enemyName");
        // The enemy's name goes inside the box: in the header it cut off at sidebar width.
        JPanel body = Ui.section(this, key + "fleet", "Enemy fleet", sunk + " of " + ships.size() + " sunk", closed);
        if (!enemy.isEmpty()) { body.add(Ui.bold(enemy, Ui.WIDTH)); Ui.gap(body, 4); }
        for (JsonElement value : ships)
        {
            if (!value.isJsonObject()) { continue; } JsonObject ship = value.getAsJsonObject(); boolean down = Json.flag(ship, "sunk");
            body.add(Ui.line(Ui.pill(down ? "Sunk" : "Afloat", down ? Ui.GOOD : Ui.MUTED), Ui.text(Json.text(ship, "label") + " (" + Json.number(ship, "length", 0) + ")", Ui.CARD_WIDTH - 60)));
        }
        JsonArray buoys = Json.array(fleet, "buoys");
        if (buoys.size() > 0)
        {
            Ui.gap(body, 4); JLabel title = Ui.muted("Buoys found", Ui.WIDTH); title.setForeground(Ui.GOLD); body.add(title);
            for (JsonElement value : buoys)
            {
                if (!value.isJsonObject()) { continue; } JsonObject buoy = value.getAsJsonObject();
                body.add(Ui.row(Json.text(buoy, "label"), Json.number(buoy, "found", 0) + " of " + Json.number(buoy, "total", 0), false));
            }
        }
        JsonObject shots = Json.object(fleet, "shots"), mine = Json.object(fleet, "yourFleet");
        Ui.gap(body, 4);
        body.add(Ui.row("Your shots", Json.number(shots, "hits", 0) + " hit, " + Json.number(shots, "misses", 0) + " miss", false));
        if (Json.number(mine, "total", 0) > 0) { body.add(Ui.row("Your fleet", Json.number(mine, "afloat", 0) + " of " + Json.number(mine, "total", 0) + " afloat", false)); }
    }
}
