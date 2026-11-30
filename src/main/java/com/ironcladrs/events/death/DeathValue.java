package com.ironcladrs.events.death;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntToLongFunction;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Prayer;
import net.runelite.api.SkullIcon;
import net.runelite.api.gameval.InventoryID;

/**
 * An estimate of what a death lost, for the clan's "only deaths that lose at least X" rule (Dink's
 * deathMinValue, user 2026-11-29). Everything carried and worn, at Grand Exchange prices, less the
 * items kept: the 3 most valuable, 4 with Protect Item, none when skulled. Read on the death tick and
 * used only to decide; the value and the items are never sent.
 */
public final class DeathValue
{
    private DeathValue() {}

    public static long lost(Client client, IntToLongFunction price)
    {
        Player me = client.getLocalPlayer();
        boolean skulled = me != null && me.getSkullIcon() != SkullIcon.NONE;
        int kept = skulled ? 0 : client.isPrayerActive(Prayer.PROTECT_ITEM) ? 4 : 3;
        List<Long> units = new ArrayList<>();
        long rest = add(units, client.getItemContainer(InventoryID.INV), price) + add(units, client.getItemContainer(InventoryID.WORN), price);
        return rest + lost(units, kept);
    }

    /** The total of every unit but the {@code kept} most valuable ones. */
    static long lost(List<Long> unitValues, int kept)
    {
        List<Long> sorted = new ArrayList<>(unitValues); sorted.sort(Collections.reverseOrder());
        long total = 0;
        for (int i = kept; i < sorted.size(); i++) { total += sorted.get(i); }
        return total;
    }

    // Each item of a stack can be one of the kept ones, so up to 4 of a stack go in as units;
    // the rest of the stack can never be kept and is returned as lost.
    private static long add(List<Long> units, ItemContainer container, IntToLongFunction price)
    {
        long rest = 0;
        if (container == null) { return 0; }
        for (Item item : container.getItems())
        {
            if (item == null || item.getId() <= 0 || item.getQuantity() <= 0) { continue; }
            long each = Math.max(0, price.applyAsLong(item.getId()));
            int whole = Math.min(item.getQuantity(), 4);
            for (int i = 0; i < whole; i++) { units.add(each); }
            rest += each * (item.getQuantity() - whole);
        }
        return rest;
    }
}
