package com.ironcladrs.events.ui;

import com.google.gson.*;
import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.api.dto.Json;
import com.ironcladrs.events.sync.SessionState;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;

/**
 * The live event's password and the time, on screen, so every screenshot carries proof of when it was
 * taken (user, 2026-11-30: like Wise Old Man's event codeword). The site sends the password only once
 * Discord has posted it. Display only: nothing is sent. The text is worked out once a second (refresh);
 * render only draws it.
 */
@Singleton
public class CodewordOverlay extends OverlayPanel
{
    static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private final IroncladEventsConfig config;
    private volatile String word, stamp = "";

    @Inject
    CodewordOverlay(IroncladEventsConfig config)
    {
        this.config = config;
        setPosition(OverlayPosition.BOTTOM_RIGHT);
    }

    /** The password of a live event first, else of a revealed upcoming one; null when there is none. */
    static String codeword(SessionState state)
    {
        String upcoming = null;
        for (JsonElement value : state.eventsView())
        {
            if (!value.isJsonObject()) { continue; }
            JsonObject event = value.getAsJsonObject();
            String text = Json.text(event, "codeword").replaceAll("<[^>]*>", "").replaceAll("[<>\\p{Cntrl}]", "").trim();
            if (text.isEmpty()) { continue; }
            if (text.length() > 64) { text = text.substring(0, 64); }
            if ("live".equals(Json.text(event, "state"))) { return text; }
            if (upcoming == null) { upcoming = text; }
        }
        return upcoming;
    }

    public void refresh(SessionState state, Instant now) { word = state.linked ? codeword(state) : null; stamp = STAMP.format(now); }
    public void clear() { word = null; }

    @Override
    public Dimension render(Graphics2D graphics)
    {
        String shown = word;
        if (shown == null || !config.showCodeword()) { return null; }
        String right = config.codewordTimestamp() ? stamp : "";
        FontMetrics metrics = graphics.getFontMetrics();
        panelComponent.setPreferredSize(new Dimension(Math.max(120, metrics.stringWidth(shown) + metrics.stringWidth(right) + 24), 0));
        panelComponent.getChildren().add(LineComponent.builder().left(shown).leftColor(config.codewordColor()).right(right).rightColor(config.codewordTimestampColor()).build());
        return super.render(graphics);
    }
}
