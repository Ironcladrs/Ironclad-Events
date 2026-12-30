package com.ironcladrs.events.account;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import net.runelite.api.PlayerComposition;
import net.runelite.api.kit.KitType;
import org.junit.Test;

public class OutfitSnapshotTest
{
    @Test
    public void wornItemsWinOverKitsAndColoursAreKept()
    {
        PlayerComposition look = mock(PlayerComposition.class);
        when(look.getEquipmentId(any())).thenReturn(-1);
        when(look.getKitId(any())).thenReturn(-1);
        when(look.getEquipmentId(KitType.HEAD)).thenReturn(1050);
        when(look.getEquipmentId(KitType.WEAPON)).thenReturn(4151);
        when(look.getKitId(KitType.HEAD)).thenReturn(-1);
        when(look.getKitId(KitType.HAIR)).thenReturn(9);
        when(look.getKitId(KitType.JAW)).thenReturn(14);
        when(look.getColors()).thenReturn(new int[]{3, 0, 1, 2, 4});
        when(look.getGender()).thenReturn(1);
        JsonObject out = OutfitSnapshot.of(look);
        assertEquals("{\"bodyType\":1,\"items\":[1050,4151],\"kits\":[9,14],\"colours\":{\"hair\":3,\"torso\":0,\"legs\":1,\"feet\":2,\"skin\":4}}", out.toString());
    }
}
