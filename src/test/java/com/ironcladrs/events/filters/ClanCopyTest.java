package com.ironcladrs.events.filters;

import com.google.gson.*;
import com.ironcladrs.events.*;
import java.util.*;
import net.runelite.client.config.ConfigManager;
import org.junit.*;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The settings tab shows the clan's filters while they're on, and the member's own come back after. */
public class ClanCopyTest
{
    private final Map<String, String> stored = new HashMap<>();
    private ConfigManager configs;

    @Before public void setup()
    {
        configs = mock(ConfigManager.class);
        when(configs.getConfiguration(eq(IroncladEventsConfig.GROUP), anyString())).thenAnswer(a -> stored.get(a.getArgument(1, String.class)));
        doAnswer(a -> { Object v = a.getArgument(2); stored.put(a.getArgument(1), v instanceof Set ? ((Set<?>) v).stream().map(e -> ((Enum<?>) e).name()).sorted().collect(java.util.stream.Collectors.joining(",")) : String.valueOf(v instanceof Enum ? ((Enum<?>) v).name() : v)); return null; })
            .when(configs).setConfiguration(eq(IroncladEventsConfig.GROUP), anyString(), any(Object.class));
        doAnswer(a -> { stored.put(a.getArgument(1), a.getArgument(2)); return null; }).when(configs).setConfiguration(eq(IroncladEventsConfig.GROUP), anyString(), anyString());
        doAnswer(a -> { stored.remove(a.getArgument(1, String.class)); return null; }).when(configs).unsetConfiguration(eq(IroncladEventsConfig.GROUP), anyString());
    }
    private static JsonObject preset(String filters, String uim)
    {
        JsonObject preset = new JsonObject(); preset.addProperty("version", 1); preset.addProperty("revision", "r7");
        preset.add("filters", new JsonParser().parse(filters)); preset.add("uim", new JsonParser().parse(uim)); return preset;
    }

    @Test public void theClansValuesAreCopiedAndTheMembersOwnComeBack()
    {
        stored.put("deathMinValue", "250000"); stored.put("alwaysSendItems", "Twisted bow");
        JsonObject clan = preset("{\"deathMinValue\":50000,\"alwaysSendItems\":\"Pet snakeling\",\"levelEveryFrom\":95,\"clueMinTier\":\"hard\",\"caMinTier\":\"elite\",\"safeDeathExceptions\":\"inferno,gauntlet\",\"screenshotScale\":5}",
            "{\"ignoredDeathRegions\":\"12342\"}");
        ClanCopy.apply(configs, clan, false);
        assertEquals("50000", stored.get("deathMinValue")); assertEquals("Pet snakeling", stored.get("alwaysSendItems")); assertEquals("95", stored.get("levelEveryFrom"));
        assertEquals("HARD", stored.get("clueMinTier")); assertEquals("ELITE", stored.get("combatTaskMinTier"));
        assertTrue(stored.get("safeDeathExceptions"), stored.get("safeDeathExceptions").contains("INFERNO") && stored.get("safeDeathExceptions").contains("GAUNTLET"));
        assertEquals("the same bounds the filters apply", "25", stored.get("screenshotScale"));
        assertNull("UIM rules only with that switch", stored.get("ignoredDeathRegions"));
        assertEquals("r7", stored.get(ClanCopy.REVISION_KEY));
        ClanCopy.apply(configs, clan, true);   // the UIM switch: copied again, own values still saved
        assertEquals("12342", stored.get("ignoredDeathRegions")); assertEquals("r7:uim", stored.get(ClanCopy.REVISION_KEY));
        ClanCopy.restore(configs);
        assertEquals("250000", stored.get("deathMinValue")); assertEquals("Twisted bow", stored.get("alwaysSendItems"));
        assertNull("a setting the member never changed is unset again", stored.get("levelEveryFrom"));
        assertNull(stored.get("ignoredDeathRegions")); assertNull(stored.get(ClanCopy.BACKUP_KEY)); assertNull(stored.get(ClanCopy.REVISION_KEY));
    }
    @Test public void aRuleTheClanLeavesOutKeepsTheMembersOwn()
    {
        stored.put("levelMinimum", "80");
        ClanCopy.apply(configs, preset("{\"deathMinValue\":50000}", "{}"), false);
        assertEquals("80", stored.get("levelMinimum"));
    }
    @Test public void itNeverWritesAnUploadSwitchOrAnythingWithTheWarning()
    {
        JsonObject clan = preset("{\"autoDrops\":true,\"connect\":true,\"sendPkLoot\":true,\"relayClanChat\":true,\"deathMinValue\":1}", "{\"autoDeaths\":true}");
        ClanCopy.apply(configs, clan, true);
        for (String key : IroncladEventsConfig.UPLOAD_KEYS) { assertFalse(key, stored.containsKey(key)); }
        assertFalse(stored.containsKey("connect"));
    }
    @Test public void updateIsOfferedOnlyWhenTheClanChangedOrNothingWasCopied()
    {
        JsonObject clan = preset("{\"deathMinValue\":50000}", "{}");
        IroncladEventsConfig on = new IroncladEventsConfig() { @Override public boolean useClanSettings() { return true; } @Override public String clanFiltersCopied() { return stored.getOrDefault(ClanCopy.REVISION_KEY, ""); } };
        assertTrue("1.1.0 never copied", ClanCopy.stale(on, clan));
        ClanCopy.apply(configs, clan, false); assertFalse(ClanCopy.stale(on, clan));
        clan.addProperty("revision", "r8"); assertTrue("staff changed a value", ClanCopy.stale(on, clan));
        assertFalse("clan filters off: nothing to update", ClanCopy.stale(new IroncladEventsConfig() {}, clan));
    }
}
