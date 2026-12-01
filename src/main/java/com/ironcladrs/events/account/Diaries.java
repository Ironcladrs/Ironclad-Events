package com.ironcladrs.events.account;

import com.google.gson.*;
import java.util.*;
import net.runelite.api.Client;
import net.runelite.api.gameval.VarbitID;

/** Every achievement diary tier's completion flag, read the way Dink reads them. Client thread only. */
public final class Diaries
{
    static final String[] AREAS = {"Ardougne", "Falador", "Fremennik", "Kandarin", "Desert", "Lumbridge", "Morytania", "Varrock", "Wilderness", "Western Provinces", "Kourend", "Karamja"};
    @SuppressWarnings("deprecation")
    static final int[][] VARBITS = {
        {VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE, VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE},
        {VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE, VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE},
        {VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE, VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE},
        {VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE, VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE},
        {VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE, VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE},
        {VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE, VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE},
        {VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE, VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE},
        {VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE, VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE},
        {VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE, VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE},
        {VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE, VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE},
        {VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE, VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE},
        {net.runelite.api.Varbits.DIARY_KARAMJA_EASY, net.runelite.api.Varbits.DIARY_KARAMJA_MEDIUM, net.runelite.api.Varbits.DIARY_KARAMJA_HARD, VarbitID.KARAMJA_DIARY_ELITE_COMPLETE},
    };
    /** Karamja's easy, medium and hard flags count 0 not started, 1 started, 2 done (Dink's isComplete). */
    @SuppressWarnings("deprecation")
    private static final Set<Integer> STAGED = new HashSet<>(Arrays.asList(net.runelite.api.Varbits.DIARY_KARAMJA_EASY, net.runelite.api.Varbits.DIARY_KARAMJA_MEDIUM, net.runelite.api.Varbits.DIARY_KARAMJA_HARD));

    private Diaries() {}
    public static boolean complete(int varbit, int value) { return STAGED.contains(varbit) ? value > 1 : value > 0; }
    /** Area name to [easy, medium, hard, elite] done, as the account sync sends it. */
    public static JsonObject tiers(Client client)
    {
        JsonObject result = new JsonObject();
        for (int i = 0; i < AREAS.length; i++)
        {
            JsonArray tiers = new JsonArray();
            for (int varbit : VARBITS[i]) { tiers.add(complete(varbit, client.getVarbitValue(varbit))); }
            result.add(AREAS[i], tiers);
        }
        return result;
    }
    /** How many diary tiers are done in all, for Dink's "for a total of N diaries completed". */
    public static int completed(Client client)
    {
        int count = 0;
        for (int[] area : VARBITS) { for (int varbit : area) { if (complete(varbit, client.getVarbitValue(varbit))) { count++; } } }
        return count;
    }
}
