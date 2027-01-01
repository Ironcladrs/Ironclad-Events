package com.ironcladrs.events;

import com.google.inject.Provides;
import com.ironcladrs.events.account.AccountSnapshot;
import com.ironcladrs.events.activity.ActivityCollector;
import com.ironcladrs.events.death.DeathListener;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.capture.*;
import com.ironcladrs.events.chat.ClanChatRelay;
import com.ironcladrs.events.clog.*;
import com.ironcladrs.events.loot.LootCollector;
import com.ironcladrs.events.notice.ChatNotices;
import com.ironcladrs.events.notice.ErrorReports;
import com.ironcladrs.events.pb.PersonalBestListener;
import com.ironcladrs.events.precheck.*;
import com.ironcladrs.events.progress.*;
import com.ironcladrs.events.queue.*;
import com.ironcladrs.events.sync.*;
import com.ironcladrs.events.ui.IroncladPanel;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.*;
import net.runelite.client.events.ConfigChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.game.ItemManager;
import com.ironcladrs.events.ui.SidebarIcon;
import java.awt.image.BufferedImage;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.plugins.*;
import net.runelite.client.ui.*;
import net.runelite.client.util.ImageUtil;

/** Lifecycle owns feature subscriptions and the single worker. Game reads stay on ClientThread. */
@Slf4j
@PluginDescriptor(name = "Ironclad Events", description = "Ironclad clan events on ironcladrs.com", tags = {"clan", "events", "ironclad"})
public class IroncladEventsPlugin extends Plugin
{
    @Inject private IroncladEventsConfig config;
    @Inject private ConfigManager configManager;
    @Inject private ClientToolbar toolbar;
    @Inject private ClientThread clientThread;
    @Inject private EventBus eventBus;
    @Inject private ItemManager items;
    @Inject private net.runelite.client.game.SpriteManager sprites;
    @Inject private net.runelite.client.game.SkillIconManager skillIcons;
    @Inject private PlayerGuard guard;
    @Inject private ApiClient api;
    @Inject private SyncService sync;
    @Inject private Outbox outbox;
    @Inject private com.ironcladrs.events.account.OutfitSnapshot outfit;
    @Inject private ErrorReports errors;
    @Inject private ChatNotices notices;
    @Inject private net.runelite.client.ui.overlay.OverlayManager overlayManager;
    @Inject private com.ironcladrs.events.ui.CodewordOverlay codeword;
    @Inject private WorkExecutor work;
    @Inject private Screenshots screenshots;
    @Inject private LootCollector loot;
    @Inject private BankAttestor bank;
    @Inject private PrecheckCapture pictures;
    @Inject private XpCollector xp;
    @Inject private KillCountCollector kc;
    @Inject private ProgressBatcher progress;
    @Inject private LiveTotals liveTotals;
    /** The totals last handed to the panel; only a change is sent to the Swing thread. */
    private Map<String, Long> shownLive = Collections.emptyMap();
    @Inject private CollectionLogReader collection;
    @Inject private NewItemListener newItems;
    @Inject private AccountSnapshot account;
    @Inject private PersonalBestListener pbs;
    @Inject private ClanChatRelay chat;
    @Inject private DeathListener deaths;
    @Inject private ActivityCollector activity;
    @Inject private AccountLinker linker;
    private final List<Object> subscriptions = new ArrayList<>();
    private ScheduledFuture<?> ticker;
    private volatile boolean running;
    private IroncladPanel panel;
    private NavigationButton navigation;
    private boolean navigationVisible;
    private int shownOutbox = -1;
    private long activeGeneration = -1;

    @Override protected void startUp()
    {
        running = true; guard.activate(); work.start(); overlayManager.add(codeword);
        // Item, sprite and skill pictures for the panel; all three load without blocking the Swing thread.
        com.ironcladrs.events.ui.Pics.use(new com.ironcladrs.events.ui.Pics.Source()
        {
            @Override public void item(int id, java.util.function.Consumer<BufferedImage> got)
            { AsyncBufferedImage image = items.getImage(id); got.accept(image); image.onLoaded(() -> got.accept(image)); }
            @Override public void sprite(int id, java.util.function.Consumer<BufferedImage> got) { sprites.getSpriteAsync(id, 0, got); }
            @Override public BufferedImage skill(net.runelite.api.Skill skill) { return skillIcons.getSkillImage(skill, true); }
        });
        register(loot);
        register(bank);
        register(xp);
        register(progress);
        register(collection);
        register(newItems);
        register(account);
        register(pbs);
        register(chat);
        register(deaths);
        register(activity);
        sync.listen(state -> publish(state));
        outbox.listen(message -> {
            int count = outbox.size();
            SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.status(message, count); } });
        });
        bank.listen(cards -> SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.bank(cards); } }));
        linker.listen(link -> SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.link(link); } }));
        SwingUtilities.invokeLater(() -> {
            if (!running) { return; }
            panel = new IroncladPanel(config, items, actions(guard.generation())); panel.link(linker.state());
            navigation = button(ImageUtil.loadImageResource(getClass(), "panel_icon.png"));
            visibility();
            // Obor's club as the sidebar icon (user, 2026-11-27: "i would prefer obors club"), drawn by
            // RuneLite from the game's own item picture; the helm shows until it has loaded.
            AsyncBufferedImage club = items.getImage(ItemID.HILLGIANT_BOSS_CLUB);
            club.onLoaded(() -> SwingUtilities.invokeLater(() -> useIcon(SidebarIcon.fit(club, 16))));
        });
        ticker = work.repeat(() -> clientThread.invoke(() -> { if (running) { pulse(); } }));
        log.info("Ironclad Events started");
    }
    private void register(Object feature) { eventBus.register(feature); subscriptions.add(feature); }
    private void pulse()
    {
        guard.refresh();
        if (activeGeneration != guard.generation()) { resetSession(); }
        Instant now = Instant.now();
        try { sync.tick(now); outbox.pump(now); progress.tick(now); account.tick(now); chat.tick(now); activity.tick(now); notices.tick(now); codeword.refresh(sync.state(), now); showLive(); }
        catch (RuntimeException ex) { log.debug("Ironclad Events pulse failed", ex); errors.exception("pulse", ex); }
        errors.tick(now);
        if (shownOutbox != outbox.size())
        { shownOutbox = outbox.size(); int count = shownOutbox; SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.unsent(count); } }); }
    }
    /** The panel's Live progress counts from these; reading them is cheap, and only a change crosses threads. */
    private void showLive()
    {
        Map<String, Long> totals = liveTotals.snapshot();
        if (totals == null || totals.equals(shownLive)) { return; }
        shownLive = totals; Map<String, Long> copy = Collections.unmodifiableMap(new HashMap<>(totals));
        SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.live(copy); } });
    }
    private void resetSession()
    {
        // Another account's totals must not show against this one's starting points.
        shownLive = Collections.emptyMap();
        SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.live(Collections.emptyMap()); } });
        activeGeneration = guard.generation();
        // Uploads already captured finish under their own account (2026-12-01); everything else starts over.
        api.cancelAll(); bank.reset(); xp.reset(); kc.reset(); progress.reset(); errors.reset();
        collection.reset(); newItems.reset(); account.reset(); pbs.reset(); chat.reset(); deaths.reset(); activity.reset(); screenshots.reset(); sync.reset();
    }
    private void publish(SessionState state)
    {
        int count = outbox.size(); long generation = guard.generation();
        SwingUtilities.invokeLater(() -> { if (running && panel != null) { panel.update(state, count, actions(generation)); } });
    }
    @Override protected void shutDown()
    {
        running = false; overlayManager.remove(codeword); codeword.clear(); com.ironcladrs.events.ui.Pics.use(null);
        PlayerGuard.Identity old = guard.identity(); guard.deactivate();
        if (ticker != null) { ticker.cancel(false); ticker = null; }
        linker.cancel(); linker.listen(ignored -> {});
        subscriptions.forEach(eventBus::unregister); subscriptions.clear(); work.stop(); com.ironcladrs.events.filters.Rules.clear(); com.ironcladrs.events.loot.LootMatcher.clear();
        clientThread.invoke(() -> {
            api.cancelEverything(); outbox.clear(); screenshots.shutdown(); resetSession();
            if (old != null) { api.request(old, "DELETE", "/session", null, null, null, ignored -> {}); }
        });
        SwingUtilities.invokeLater(() -> {
            if (panel != null) { panel.stop(); }
            if (navigation != null) { toolbar.removeNavigation(navigation); }
            navigationVisible = false; navigation = null; panel = null;
        });
    }
    /** Login, logout and world hops change who is playing; Consent itself never refreshes. */
    @Subscribe public void onGameStateChanged(GameStateChanged event) { if (running) { guard.refresh(); } }
    /**
     * Only a change to who is connecting resets the session. Upload switches, filters and notices take
     * effect at once without one: consent is rechecked when each upload is sent, so queued drops and
     * their screenshots survive a settings edit (audit BUG-3).
     */
    static final Set<String> IDENTITY_KEYS = new HashSet<>(Arrays.asList("apiKey", "connect", "onlyAccounts"));
    private final java.util.concurrent.atomic.AtomicBoolean resetQueued = new java.util.concurrent.atomic.AtomicBoolean();
    @Subscribe public void onConfigChanged(ConfigChanged event)
    {
        if (!IroncladEventsConfig.GROUP.equals(event.getGroup()) || !running) { return; }
        com.ironcladrs.events.filters.Rules.configChanged();
        SwingUtilities.invokeLater(() -> { if (running) { visibility(); if (panel != null) { panel.render(); } } });
        // Clan filters on: show the clan's values in the settings tab (own ones saved); off: put the member's back.
        if ("useClanSettings".equals(event.getKey()) || "uimClanSettings".equals(event.getKey()) && config.useClanSettings())
        {
            clientThread.invoke(() -> {
                if (!running) { return; }
                if (config.useClanSettings()) { com.ironcladrs.events.filters.ClanCopy.apply(configManager, sync.state().clanPreset(), config.uimClanSettings()); }
                else { com.ironcladrs.events.filters.ClanCopy.restore(configManager); }
            });
        }
        if (!IDENTITY_KEYS.contains(event.getKey()))
        {
            if (Arrays.asList(IroncladEventsConfig.UPLOAD_KEYS).contains(event.getKey()))
            { clientThread.invoke(() -> { if (running) { sync.switchesChanged(); account.settingsChanged(); } }); }
            return;
        }
        // Linking only runs while Connect is on; switching it off stops a link in progress.
        if ("connect".equals(event.getKey()) && !config.connect()) { linker.cancel(); }
        // Several identity keys written together reset once.
        if (!resetQueued.compareAndSet(false, true)) { return; }
        clientThread.invoke(() -> {
            resetQueued.set(false);
            if (!running) { return; }
            PlayerGuard.Identity old = guard.identity(); api.cancelAll(); guard.clear(); guard.refresh(); resetSession();
            if (old != null && !config.connect()) { api.request(old, "DELETE", "/session", null, null, null, ignored -> {}); }
            pulse();
        });
    }
    private NavigationButton button(BufferedImage icon)
    { return NavigationButton.builder().tooltip("Ironclad Events").priority(5).icon(icon).panel(panel).build(); }
    private void useIcon(BufferedImage icon)
    {
        if (!running || navigation == null || icon == null) { return; }
        boolean shown = navigationVisible;
        if (shown) { toolbar.removeNavigation(navigation); navigationVisible = false; }
        navigation = button(icon);
        visibility();
    }
    private void visibility()
    {
        if (navigation == null) { return; }
        if (config.showPanel() && !navigationVisible) { toolbar.addNavigation(navigation); navigationVisible = true; }
        else if (!config.showPanel() && navigationVisible) { toolbar.removeNavigation(navigation); navigationVisible = false; }
    }
    private void dispatch(long generation, Runnable task)
    { clientThread.invoke(() -> { if (running && generation == guard.generation()) { task.run(); } }); }
    private IroncladPanel.Actions actions(long generation)
    {
        return new IroncladPanel.Actions()
        {
            @Override public void clanSettings(boolean enabled)
            { dispatch(generation, () -> configManager.setConfiguration(IroncladEventsConfig.GROUP, "useClanSettings", enabled)); }
            @Override public void clanDefaults(List<String> keys)
            {
                // Only our own upload keys, only ever switched on; the member confirmed this exact list in the panel.
                List<String> allowed = new ArrayList<>(keys); allowed.retainAll(Arrays.asList(IroncladEventsConfig.UPLOAD_KEYS));
                dispatch(generation, () -> {
                    for (String key : allowed) { configManager.setConfiguration(IroncladEventsConfig.GROUP, key, true); }
                    configManager.setConfiguration(IroncladEventsConfig.GROUP, "useClanSettings", true);
                });
            }
            @Override public void clanCopy()
            { dispatch(generation, () -> com.ironcladrs.events.filters.ClanCopy.apply(configManager, sync.state().clanPreset(), config.uimClanSettings())); }
            @Override public void sync() { dispatch(generation, () -> sync.manual(Instant.now())); }
            @Override public void link() { if (running) { linker.start(); } }
            @Override public void cancelLink() { linker.cancel(); }
            @Override public void bank(long event, long precheck, boolean automatic) { dispatch(generation, () -> bank.send(event, precheck, automatic)); }
            @Override public void dismissBank(long event, long precheck) { dispatch(generation, () -> bank.dismiss(event, precheck)); }
            @Override public void capture(Consumer<byte[]> preview)
            { dispatch(generation, () -> pictures.capture(bytes -> SwingUtilities.invokeLater(() -> { if (running && generation == guard.generation()) { preview.accept(bytes); } }))); }
            @Override public void picture(long event, long precheck, String value, String note, byte[] bytes)
            { dispatch(generation, () -> pictures.send(event, precheck, value, note, bytes)); }
            @Override public void sendLook(Consumer<String> done)
            {
                dispatch(generation, () -> {
                    com.google.gson.JsonObject look = outfit.capture();
                    if (look == null) { done.accept("Log in to send your look."); return; }
                    boolean queued = outbox.submit("outfit", "/outfit", look, null, result -> done.accept(result.success()
                        ? "Sent. Open Fashionscape on the site to see it."
                        : "Not sent: " + result.message()));
                    if (!queued) { done.accept("Not sent. Check that Connect is on in settings."); }
                });
            }
            @Override public void respond(long id, String response)
            { if (id >= 0 && Arrays.asList("on_it", "done", "cant").contains(response))
              { dispatch(generation, () -> outbox.submit("captain", "/recommendations/" + id + "/response", Json.obj("response", response), null, result -> { if (result.success()) { sync.soon(); } })); } }
        };
    }
    @Provides IroncladEventsConfig provideConfig(ConfigManager manager) { return manager.getConfig(IroncladEventsConfig.class); }
}
