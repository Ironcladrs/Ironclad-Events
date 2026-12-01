package com.ironcladrs.events;

import com.ironcladrs.events.account.AccountSnapshot;
import com.ironcladrs.events.api.ApiClient;
import com.ironcladrs.events.capture.Screenshots;
import com.ironcladrs.events.chat.ClanChatRelay;
import com.ironcladrs.events.clog.*;
import com.ironcladrs.events.pb.PersonalBestListener;
import com.ironcladrs.events.precheck.BankAttestor;
import com.ironcladrs.events.progress.*;
import com.ironcladrs.events.queue.Outbox;
import com.ironcladrs.events.sync.*;
import net.runelite.client.events.ConfigChanged;
import org.junit.*;
import static org.mockito.Mockito.*;

/** Audit BUG-3: only a change to who is connecting resets the session and its queue. */
public class ConfigChangeTest
{
    private IroncladEventsPlugin plugin;
    private Outbox outbox;
    private SyncService sync;
    private AccountSnapshot account;
    private ApiClient api;
    @Before public void setup() throws Exception
    {
        plugin = new IroncladEventsPlugin(); outbox = mock(Outbox.class); sync = mock(SyncService.class); account = mock(AccountSnapshot.class); api = mock(ApiClient.class);
        PlayerGuard guard = mock(PlayerGuard.class); when(guard.generation()).thenReturn(1L);
        TestSupport.inject(plugin, "running", true); TestSupport.inject(plugin, "guard", guard); TestSupport.inject(plugin, "clientThread", TestSupport.immediateThread());
        TestSupport.inject(plugin, "config", new IroncladEventsConfig() { @Override public boolean connect() { return true; } });
        TestSupport.inject(plugin, "api", api); TestSupport.inject(plugin, "sync", sync); TestSupport.inject(plugin, "configManager", mock(net.runelite.client.config.ConfigManager.class)); TestSupport.inject(plugin, "outbox", outbox); TestSupport.inject(plugin, "account", account);
        TestSupport.inject(plugin, "linker", mock(AccountLinker.class)); TestSupport.inject(plugin, "screenshots", mock(Screenshots.class));
        TestSupport.inject(plugin, "bank", mock(BankAttestor.class)); TestSupport.inject(plugin, "xp", mock(XpCollector.class));
        TestSupport.inject(plugin, "kc", mock(KillCountCollector.class)); TestSupport.inject(plugin, "progress", mock(ProgressBatcher.class)); TestSupport.inject(plugin, "errors", mock(com.ironcladrs.events.notice.ErrorReports.class));
        TestSupport.inject(plugin, "collection", mock(CollectionLogReader.class)); TestSupport.inject(plugin, "newItems", mock(NewItemListener.class));
        TestSupport.inject(plugin, "deaths", mock(com.ironcladrs.events.death.DeathListener.class)); TestSupport.inject(plugin, "activity", mock(com.ironcladrs.events.activity.ActivityCollector.class));
        TestSupport.inject(plugin, "pbs", mock(PersonalBestListener.class)); TestSupport.inject(plugin, "chat", mock(ClanChatRelay.class));
    }
    private void change(String key)
    { ConfigChanged event = new ConfigChanged(); event.setGroup(IroncladEventsConfig.GROUP); event.setKey(key); plugin.onConfigChanged(event); }

    @Test public void aFilterChangeKeepsTheQueue()
    {
        change("levelMinimum"); change("useClanSettings"); change("screenshotMinValue");
        verify(outbox, never()).clear(); verify(api, never()).cancelAll(); verify(sync, never()).reset(); verify(sync, never()).switchesChanged();
    }
    @Test public void clanDefaultsTurnOnSwitchesWithoutAReconnect()
    {
        for (String key : new String[]{"autoDrops", "wallOfFameDrops", "syncCollectionLog", "autoPbs", "shareClues"}) { change(key); }
        verify(outbox, never()).clear(); verify(sync, never()).reset();
        verify(sync, times(5)).switchesChanged(); verify(account, times(5)).settingsChanged();
    }
    @Test public void aNewKeyResetsOnce()
    {
        change("apiKey");
        // A new key starts a new session; queued uploads stay (the old key's are withdrawn at send time by Consent).
        verify(outbox, never()).clear(); verify(api, atLeastOnce()).cancelAll(); verify(sync, times(1)).reset();
    }
}
