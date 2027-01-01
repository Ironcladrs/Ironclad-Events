package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.sync.AccountLinker;
import com.ironcladrs.events.sync.SessionState;
import java.awt.*;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.*;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.ImageUtil;

/** The EDT renders only immutable snapshots; actions return through the client-thread dispatcher. */
public final class IroncladPanel extends PluginPanel
{
    public interface Actions
    {
        void sync(); void bank(long event, long precheck, boolean automatic); void dismissBank(long event, long precheck);
        void capture(Consumer<byte[]> preview); void picture(long event, long precheck, String value, String note, byte[] bytes);
        void respond(long id, String response);
        default void clanSettings(boolean enabled) {}
        /** Switch on these upload keys plus the clan's loot filters; the plugin re-checks every key. */
        default void clanDefaults(java.util.List<String> keys) {}
        /** Copy the clan's current filters into the settings tab again (filters/ClanCopy). */
        default void clanCopy() {}
        default void link() {}
        default void cancelLink() {}
        /** Read the member's own outfit and send it; {@code done} gets the words to show. */
        default void sendLook(java.util.function.Consumer<String> done) {}
    }
    private final IroncladEventsConfig config;
    private final ItemManager items;
    private Actions actions;
    private final JPanel content = Ui.column();
    private final javax.swing.Timer timer;
    private StatusFooter footer;
    private long selected = -1;
    private SessionState state = SessionState.empty("Connect in settings to get started.");
    private Map<String, JsonObject> bank = Collections.emptyMap();
    private int unsent;
    private String status = "";
    /** What happened to the last Send my look, kept across redraws. */
    private String lookStatus = "";
    private boolean showSetup;
    private final JPanel bankContent = Ui.column();
    private final JLabel statusLabel = Ui.text("");
    private final Map<Long, PrecheckList> precheckViews = new HashMap<>();
    private final Map<Long, JsonArray> precheckSchemas = new HashMap<>();
    /** The My team list per event, kept while the roster is unchanged so the search box keeps its text and focus. */
    private final Map<Long, TeamList> teamViews = new HashMap<>();
    /** The event card on screen and the latest XP/kill counts, so live progress updates without a redraw. */
    private EventCard shownCard;
    private Map<String, Long> live = Collections.emptyMap();
    private final Map<Long, JsonObject> teamSchemas = new HashMap<>();
    /** Sections the member folded shut; kept across syncs so a re-render never reopens them. */
    private final Set<String> closed = new HashSet<>();
    private final Icon logo = loadLogo();
    private AccountLinker.State link = AccountLinker.State.IDLE_STATE;
    /** What the member picked inside a view (board, tile, Board or List), kept across syncs and redraws. */
    private final Map<String, String> memory = new HashMap<>();
    /** Which tab is open: the event, the member's team, or their own claims. */
    private String tab = "event";
    /**
     * A sync that changed something while the sidebar shows another panel waits here, and draws once
     * when this panel opens (CJ, 2027-01-01: "its also just slowing my computer down"): a Domination
     * map is hundreds of rows, rebuilt every minute in a live event for nobody to see.
     */
    private boolean open, stale = true;
    @Override public void onActivate() { open = true; if (stale) { stale = false; render(); } }
    @Override public void onDeactivate() { open = false; }
    public IroncladPanel(IroncladEventsConfig config, ItemManager items, Actions actions)
    {
        super(true); this.config = config; this.items = items; this.actions = actions;
        setLayout(new BorderLayout()); setBackground(net.runelite.client.ui.ColorScheme.DARK_GRAY_COLOR);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8)); add(content, BorderLayout.NORTH);
        getScrollPane().getVerticalScrollBar().setUnitIncrement(16);
        timer = new javax.swing.Timer(1000, event -> { if (footer != null) { footer.update(); } }); timer.start();
    }
    public void stop() { timer.stop(); closed.clear(); memory.clear(); bank = Collections.emptyMap(); precheckViews.clear(); precheckSchemas.clear(); teamViews.clear(); teamSchemas.clear(); shownCard = null; live = Collections.emptyMap(); bankContent.removeAll(); content.removeAll(); }
    public void update(SessionState state, int unsent, Actions actions)
    {
        if (this.state.feature("prechecks") != state.feature("prechecks") || this.state.feature("bankPrechecks") != state.feature("bankPrechecks"))
        { precheckViews.clear(); precheckSchemas.clear(); }
        boolean changed = this.state.linked != state.linked || !this.state.message.equals(state.message)
            // Compared in place: copying both payloads on the Swing thread for every poll was wasted work.
            || !this.state.syncView().equals(state.syncView()) || !this.state.helloView().equals(state.helloView());
        this.state = state; this.unsent = unsent; this.actions = actions;
        if (changed && open) { render(); } else if (changed) { stale = true; } else if (footer != null) { footer.state(state); footer.unsent(unsent); }
    }
    /** Linking progress comes from the linker; a change redraws the setup view. */
    public void link(AccountLinker.State state)
    {
        if (state == null || state == link) { return; }
        boolean fresh = state.phase == AccountLinker.State.Phase.WAITING && !(link.phase == AccountLinker.State.Phase.WAITING && link.code.equals(state.code));
        link = state; render();
        // Open the approve page once per new code, and only ever on the clan site.
        if (fresh && Ui.allowedLink(state.url)) { net.runelite.client.util.LinkBrowser.browse(state.url); }
    }
    /** Bank counts waiting to be sent: they go into their own precheck's row, so the event tab redraws. */
    public void bank(Map<String, JsonObject> cards) { bank = cards; if (tab.equals("event") && state.linked) { render(); } else { renderBank(); } }
    public void unsent(int count) { unsent = count; if (footer != null) { footer.unsent(count); } }
    public void status(String text, int unsent)
    { status = text; statusLabel.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + Ui.html(text) + "</body></html>"); unsent(unsent); }
    private void renderBank()
    {
        // Counts for the event on screen sit in its Prechecks box; for another event, one line that switches to it (Proposal note 4).
        bankContent.removeAll();
        if (state.linked)
        {
            Map<Long, String> others = new LinkedHashMap<>();
            for (JsonObject card : bank.values())
            {
                long event = Json.number(card, "eventId", -1);
                if (event == selected && precheckViews.containsKey(event)) { continue; }
                String name = "another event";
                for (JsonElement e : state.events()) { if (e.isJsonObject() && Json.number(e.getAsJsonObject(), "id", -1) == event) { name = Json.text(e.getAsJsonObject(), "name"); } }
                others.put(event, name);
            }
            for (Map.Entry<Long, String> other : others.entrySet())
            {
                JPanel note = new JPanel(new BorderLayout(6, 0)); note.setOpaque(true); note.setBackground(Ui.BOX_HEAD); note.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
                note.add(Ui.text("Bank counts ready for " + other.getValue() + ".", 120), BorderLayout.CENTER);
                note.add(Ui.button("Show", () -> { selected = other.getKey(); tab = "event"; render(); }), BorderLayout.EAST);
                Ui.gap(bankContent, 6); bankContent.add(Ui.fit(note));
            }
            precheckViews.forEach((event, view) -> view.bank(bank));
        }
        bankContent.revalidate(); bankContent.repaint();
    }
    private static Icon loadLogo()
    {
        try { return new ImageIcon(ImageUtil.loadImageResource(IroncladPanel.class, "/com/ironcladrs/events/logo.png")); }
        catch (RuntimeException ex) { return null; }
    }
    private JPanel header()
    {
        JPanel header = new JPanel(new BorderLayout(8, 0)); header.setOpaque(false);
        if (logo != null) { header.add(new JLabel(logo), BorderLayout.WEST); }
        JPanel words = Ui.column(); words.setOpaque(false);
        JLabel title = new JLabel("Ironclad Events"); title.setFont(FontManager.getRunescapeBoldFont()); title.setForeground(Color.WHITE);
        words.add(Box.createVerticalGlue()); words.add(title);
        // One tag for the connection (Proposal note 1): Connected, or what's wrong in red.
        boolean failing = state.linked && !state.message.isEmpty() && !state.message.equals("Synced") && state.syncedAt == null;
        words.add(Box.createVerticalStrut(4));
        words.add(Ui.line(!state.linked ? Ui.pill("Not connected", Ui.MUTED) : failing ? Ui.pill("Can't reach the site", Ui.RED_TEXT) : Ui.pill("Connected", Ui.DONE)));
        words.add(Box.createVerticalGlue());
        header.add(words, BorderLayout.CENTER);
        // Sync now and the clan site, stacked as two small icon buttons beside the logo.
        JPanel right = new JPanel(); right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS)); right.setOpaque(false);
        right.add(Box.createVerticalGlue());
        right.add(Ui.icon(new Ui.Glyph(Ui.Glyph.Kind.SYNC), 22, "Sync now", () -> this.actions.sync()));
        right.add(Box.createVerticalStrut(4));
        right.add(Ui.icon(new Ui.Glyph(Ui.Glyph.Kind.OPEN), 22, "Open ironcladrs.com", () -> net.runelite.client.util.LinkBrowser.browse("https://ironcladrs.com")));
        right.add(Box.createVerticalGlue());
        header.add(right, BorderLayout.EAST);
        return Ui.fit(header);
    }
    /** The site sends a bounty list only while the bounty board is on; the tab shows only then. */
    private boolean bountiesOn() { return state.linked && state.syncView().has("bounties") && state.syncView().get("bounties").isJsonArray(); }
    /** Event | My team | My claims (| Bounties), as one strip of buttons; the open tab is lighter and says so to screen readers. */
    private JPanel tabs()
    {
        String[][] all = bountiesOn() ? new String[][]{{"event", "Event"}, {"team", "My team"}, {"me", "My claims"}, {"bounties", "Bounties"}}
            : new String[][]{{"event", "Event"}, {"team", "My team"}, {"me", "My claims"}};
        // Game pictures above the names, as on the design canvas: a clue scroll, crossed swords, the collection log.

        JPanel strip = new JPanel(new GridLayout(1, all.length, 0, 0)); strip.setOpaque(false);
        strip.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.FILL));
        for (int i = 0; i < all.length; i++)
        {
            String[] t = all[i];
            boolean open = t[0].equals(tab);
            // A 20 px icon above each name (Proposal note 2): full colour when open, dimmed otherwise.
            JButton button = new JButton(t[1], tabIcon(i).dim(open ? 1f : 0.6f)); button.setFocusPainted(false);
            button.setVerticalTextPosition(SwingConstants.BOTTOM); button.setHorizontalTextPosition(SwingConstants.CENTER); button.setIconTextGap(4); button.setContentAreaFilled(false); button.setOpaque(true);
            button.setFont(open ? FontManager.getRunescapeBoldFont() : FontManager.getRunescapeSmallFont());
            // Open tab: white bold name over a 2 px gold underline (Proposal note 2); the rest grey.
            button.setOpaque(false); button.setForeground(open ? Color.WHITE : Ui.MUTED);
            button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, open ? Ui.GOLD : ColorScheme.DARK_GRAY_COLOR), BorderFactory.createEmptyBorder(6, 2, 5, 2)));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); button.getAccessibleContext().setAccessibleName(t[1] + (open ? ", open" : ""));
            button.addActionListener(e -> { tab = t[0]; render(); getScrollPane().getVerticalScrollBar().setValue(0); });
            strip.add(button);
        }
        return Ui.fit(strip);
    }
    private static Pics.Pic tabIcon(int i)
    {
        return i == 0 ? Pics.item(net.runelite.api.gameval.ItemID.TRAIL_CLUE_BEGINNER, 20)
            : i == 1 ? Pics.sprite(net.runelite.api.gameval.SpriteID.ICON_SWORDS, 20)
            : i == 2 ? Pics.item(net.runelite.api.gameval.ItemID.COLLECTION_LOG, 20)
            // A pile of coins: every bounty is gold held in the clan bank.
            : Pics.item(net.runelite.api.gameval.ItemID.COINS_10000, 20);
    }
    /** For the development preview only: open a folded row (a Domination kingdom) before drawing. */
    public void showOpen(String key) { closed.add("open:" + key); render(); }
    /** For the development preview only: open a tab before drawing. */
    public void showTab(String name) { tab = name; render(); }
    /** Current XP and kill counts by metric (from the client thread, once a second when they change). */
    public void live(Map<String, Long> totals)
    {
        Map<String, Long> before = live; live = totals; if (shownCard != null) { shownCard.live(totals); }
        // The Bounties tab redraws only when a hunted boss's kill count moves, not on every XP drop.
        if (tab.equals("bounties") && bountiesOn())
        {
            for (com.google.gson.JsonElement value : Json.array(state.syncView(), "bounties"))
            {
                String metric = value.isJsonObject() ? Json.text(value.getAsJsonObject(), "metric") : "";
                if (!metric.isEmpty() && !java.util.Objects.equals(before.get(metric), totals.get(metric))) { render(); return; }
            }
        }
    }
    public void render()
    {
        shownCard = null; content.removeAll(); content.add(header()); Ui.gap(content, 8);
        // Clan defaults one press away at the top while they aren't fully on (user, 2026-11-27: "a more prominent button").
        if (state.linked && ClanSettingsCard.offered(config, state))
        {
            JPanel offer = Ui.card(); content.add(offer);
            JLabel why = Ui.text("Use the clan's recommended uploads and loot filters. You confirm once.", Ui.CARD_WIDTH); offer.add(why);
            Ui.gap(offer, 4);
            offer.add(Ui.fit(Ui.primary("Use clan defaults", () -> ClanSettingsCard.enable(this, config, ClanSettingsCard.preset(state), actions))));
            Ui.gap(content, 8);
        }
        // The bounty board was switched off while its tab was open: back to the event.
        if (tab.equals("bounties") && !bountiesOn()) { tab = "event"; }
        content.add(tabs()); Ui.gap(content, Ui.SIDE);
        if (!state.linked) { precheckViews.clear(); precheckSchemas.clear(); content.add(new SetupCard(config, state, link, actions)); }
        else if (tab.equals("me")) { renderMine(); }
        else if (tab.equals("bounties")) { renderBounties(); }
        else if (tab.equals("team")) { renderTeam(); }
        else { renderEvent(); }
        statusLabel.setText("<html><body style='width:" + Ui.css(Ui.WIDTH) + "px'>" + Ui.html(status) + "</body></html>"); content.add(statusLabel);
        footer = new StatusFooter(state, unsent, actions::sync); content.add(footer); content.revalidate(); content.repaint(); revalidate(); repaint();
    }
    private void renderMine()
    {
        if (!state.message.isEmpty() && !state.message.equals("Synced")) { content.add(Ui.muted(state.message, Ui.WIDTH)); }
        // My ranks first, open while a rank is ready to ask for (user, 2026-12-27).
        JsonObject ranks = Json.object(state.sync(), "ranks");
        if (ranks.has("ranks"))
        {
            int ready = RanksCard.ready(ranks);
            if (closed.add("seen:claims:ranks") && ready == 0) { closed.add("claims:ranks"); }
            Ui.section(content, "claims:ranks", "My ranks", ready > 0 ? ready + " ready" : null, ready > 0 ? Ui.DONE : Ui.MUTED, closed).add(new RanksCard(ranks));
        }
        // My look, folded until opened, while the site takes outfits (user, 2026-12-30).
        if (state.feature("outfit"))
        {
            if (closed.add("seen:claims:look")) { closed.add("claims:look"); }
            Ui.section(content, "claims:look", "My look", closed).add(new LookCard(lookStatus, this::sendLook));
        }
        content.add(new ClaimsList(Json.array(state.sync(), "claims"), state.events(), -1, 25, closed));
        // Clan defaults at the bottom, folded until opened (Proposal note 11).
        if (closed.add("seen:claims:defaults")) { closed.add("claims:defaults"); }
        boolean on = ClanSettingsCard.fullyOn(config, state);
        Ui.section(content, "claims:defaults", "Clan defaults", on ? "On" : "Off", on ? Ui.DONE : Ui.MUTED, closed).add(new ClanSettingsCard(config, state, actions));
    }
    private void sendLook()
    {
        lookStatus = "Sending your look…"; render();
        actions.sendLook(words -> SwingUtilities.invokeLater(() -> { lookStatus = words; render(); }));
    }
    private void renderBounties()
    {
        if (!state.message.isEmpty() && !state.message.equals("Synced")) { content.add(Ui.muted(state.message, Ui.WIDTH)); }
        // The two switches a bounty count needs; either off and the plugin sends nothing.
        String blocked = !config.liveProgress() ? "The plugin isn't sending your kills: turn on Live event progress in its settings (section 4)."
            : !state.feature("progress") ? "The plugin isn't sending your kills: the site has plugin progress switched off. Wise Old Man still counts." : "";
        String sent = com.ironcladrs.events.progress.ProgressBatcher.bountyStatus();
        if (blocked.isEmpty() && !sent.isEmpty()) { content.add(Ui.muted(sent, Ui.WIDTH)); Ui.gap(content, 4); }
        // Also at the top, where it is seen first (CJ, 2026-12-30: turning the switch off showed only the clan defaults offer).
        if (!blocked.isEmpty()) { JLabel why = Ui.text(blocked, Ui.WIDTH); why.setForeground(Ui.WAITING); content.add(why); Ui.gap(content, 4); }
        content.add(new BountyList(Json.array(state.syncView(), "bounties"), java.time.Instant.now(), blocked, live));
    }
    /** The event picker (when there is more than one) and the chosen event; shared by the Event and My team tabs. */
    private JsonObject chooseEvent(JsonArray events)
    {
        java.util.List<JsonObject> choices = new ArrayList<>();
        for (JsonElement value : events) { if (value.isJsonObject() && choices.size() < 30) { choices.add(value.getAsJsonObject()); } }
        JsonObject chosen = choices.stream().filter(event -> Json.number(event, "id", -1) == selected).findFirst().orElse(choices.isEmpty() ? new JsonObject() : choices.get(0));
        selected = Json.number(chosen, "id", -1);
        if (choices.size() > 1)
        {
            JComboBox<String> select = new JComboBox<>(choices.stream().map(event -> Ui.plain(Json.text(event, "name"))).toArray(String[]::new));
            select.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28)); select.setAlignmentX(Component.LEFT_ALIGNMENT); select.setSelectedIndex(choices.indexOf(chosen));
            select.setToolTipText("Your events (" + choices.size() + ")"); select.getAccessibleContext().setAccessibleName("Choose an event");
            select.addActionListener(event -> { selected = Json.number(choices.get(select.getSelectedIndex()), "id", -1); render(); }); content.add(select); Ui.gap(content, 6);
        }
        return chosen;
    }
    private void renderTeam()
    {
        if (!state.message.isEmpty() && !state.message.equals("Synced")) { content.add(Ui.muted(state.message, Ui.WIDTH)); }
        JsonArray events = state.events();
        if (events.size() == 0)
        {
            JPanel empty = Ui.card(); content.add(empty);
            empty.add(Ui.bold("No events right now", Ui.CARD_WIDTH));
            empty.add(Ui.muted("Your team shows here once you're on the roster of a live or upcoming event.", Ui.CARD_WIDTH));
            return;
        }
        JsonObject chosen = chooseEvent(events);
        // Rebuilt only when the team or its links change; what was typed in the search box carries over.
        JsonObject schema = new JsonObject(); schema.add("team", Json.object(chosen, "team")); schema.add("links", Json.array(chosen, "links"));
        TeamList view = teamViews.get(selected);
        if (view == null || !schema.equals(teamSchemas.get(selected)))
        {
            view = new TeamList(chosen, view == null ? "" : view.query(), closed);
            teamViews.put(selected, view); teamSchemas.put(selected, schema);
        }
        content.add(view);
    }
    private void renderEvent()
    {
        if (!state.message.isEmpty() && !state.message.equals("Synced")) { content.add(Ui.muted(state.message, Ui.WIDTH)); }
        // A bank answer waiting to be sent goes first (user, 2026-11-27: it "showed at the bottom, not near the top").
        content.add(bankContent);
        JsonArray events = state.events();
        if (events.size() == 0)
        {
            JPanel empty = Ui.card(); content.add(empty);
            empty.add(Ui.bold("No events right now", Ui.CARD_WIDTH));
            empty.add(Ui.muted("You are not on the roster of a live or upcoming event. Sign up on the site, then sync.", Ui.CARD_WIDTH));
            Ui.gap(empty, 4); Ui.link(empty, "Clan events", "https://ironcladrs.com/events");
        }
        else
        {
            JsonObject chosen = chooseEvent(events);
            JsonArray owed = Json.array(chosen, "prechecksOwed");
            PrecheckList.Bank bank = !state.feature("bankPrechecks") ? PrecheckList.Bank.OFF_ON_SITE : config.bankPrechecks() ? PrecheckList.Bank.READY : PrecheckList.Bank.SWITCH_OFF;
            // The view is rebuilt when the owed list or the bank switch changes.
            JsonArray schema = owed.deepCopy(); schema.add(bank.name());
            if (!schema.equals(precheckSchemas.get(selected)))
            { precheckSchemas.put(selected, schema); precheckViews.put(selected, new PrecheckList(selected, owed, actions, state.feature("prechecks"), bank, items)); }
            precheckViews.get(selected).bank(this.bank);
            shownCard = new EventCard(chosen, Json.array(state.sync(), "claims"), items, actions, precheckViews.get(selected), state.feature("captain"), closed, memory);
            shownCard.live(live); content.add(shownCard);
        }
        renderBank();
    }
}
