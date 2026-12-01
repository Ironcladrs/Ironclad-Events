package com.ironcladrs.events.loot;

import static org.junit.Assert.assertEquals;

import com.ironcladrs.events.api.dto.Json;
import org.junit.Test;

public class LootSubmitterTest
{
    // 2026-12-01: a Giant Mole drop said "filed Big bones for Immaculate Mole Skin".
    @Test public void chatNamesTheItemTheSiteFiled()
    {
        assertEquals("Immaculate mole skin", LootSubmitter.filedItem(Json.obj("label", "Immaculate Mole Skin", "item", "Immaculate mole skin"), "Big bones"));
        assertEquals("an older site that doesn't say keeps the first item", "Big bones", LootSubmitter.filedItem(Json.obj("label", "Immaculate Mole Skin"), "Big bones"));
    }
}
