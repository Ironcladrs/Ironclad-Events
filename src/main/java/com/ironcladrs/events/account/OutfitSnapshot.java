package com.ironcladrs.events.account;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;

/**
 * The member's own look for the site's Fashionscape and player cards (user, 2026-12-30: "ironclad
 * fashionscape with their actual in game items"), read only when they press Send my look: the item
 * drawn in each slot, the body part kits showing where nothing is worn, body type and the five
 * colours. Only the local player; nothing about anyone else. Call on the client thread.
 */
@Singleton
public class OutfitSnapshot
{
    private static final KitType[] SLOTS = {
        KitType.HEAD, KitType.CAPE, KitType.AMULET, KitType.WEAPON, KitType.TORSO, KitType.SHIELD,
        KitType.ARMS, KitType.LEGS, KitType.HAIR, KitType.HANDS, KitType.BOOTS, KitType.JAW };
    private static final String[] COLOURS = {"hair", "torso", "legs", "feet", "skin"};

    @Inject private Client client;

    /** Null when there is no character to read (logged out, loading). */
    public JsonObject capture()
    {
        Player me = client.getLocalPlayer();
        PlayerComposition look = me == null ? null : me.getPlayerComposition();
        return look == null ? null : of(look);
    }

    static JsonObject of(PlayerComposition look)
    {
        JsonArray items = new JsonArray(), kits = new JsonArray();
        for (KitType slot : SLOTS)
        {
            int item = look.getEquipmentId(slot);
            if (item > 0) { items.add(item); continue; }
            int kit = look.getKitId(slot);
            if (kit >= 0) { kits.add(kit); }
        }
        JsonObject colours = new JsonObject();
        int[] raw = look.getColors();
        for (int i = 0; i < COLOURS.length; i++) { colours.addProperty(COLOURS[i], raw != null && i < raw.length ? Math.max(0, raw[i]) : 0); }
        return Json.obj("bodyType", look.getGender() == 1 ? 1 : 0, "items", items, "kits", kits, "colours", colours);
    }
}
