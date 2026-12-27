package com.ironcladrs.events;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.ui.RanksCard;
import java.awt.Component;
import javax.swing.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RanksCardTest
{
    private static JsonObject summary(JsonObject... ranks)
    {
        JsonArray list = new JsonArray(); for (JsonObject rank : ranks) { list.add(rank); }
        JsonObject out = new JsonObject(); out.add("ranks", list); out.addProperty("link", "https://ironcladrs.com/my-status?show=ranks"); return out;
    }
    private static String texts(JPanel card)
    {
        StringBuilder out = new StringBuilder();
        for (Component c : card.getComponents()) { if (c instanceof JLabel) { out.append(((JLabel) c).getText()).append('\n'); } if (c instanceof JButton) { out.append("[").append(((JButton) c).getText()).append("]\n"); } }
        return out.toString();
    }
    @Test public void aReadyRankSaysSoAndTheButtonGetsTheRank() throws Exception
    {
        JsonObject s = summary(Json.obj("role", "Zuk Helper", "state", "ready", "pct", 100), Json.obj("role", "Maxed", "state", "working", "pct", 82));
        assertEquals(1, RanksCard.ready(s));
        SwingUtilities.invokeAndWait(() -> {
            String text = texts(new RanksCard(s));
            assertTrue(text, text.contains("Zuk Helper: ready to ask for")); assertTrue(text, text.contains("Maxed: 82% there"));
            assertTrue(text, text.contains("[Get my rank]"));
        });
    }
    @Test public void nothingReadyStillLinksToTheSite() throws Exception
    {
        JsonObject s = summary();
        assertEquals(0, RanksCard.ready(s));
        SwingUtilities.invokeAndWait(() -> {
            String text = texts(new RanksCard(s));
            assertTrue(text, text.contains("Nothing to ask for yet")); assertTrue(text, text.contains("[See my ranks]"));
        });
    }
}
