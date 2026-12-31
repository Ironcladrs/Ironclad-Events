package com.ironcladrs.events;

import com.ironcladrs.events.api.ApiClient;
import org.junit.Test;
import static org.junit.Assert.*;

/** CJ, 2026-12-30: Send my look stuck on "Sending your look…" with "6 waiting to send" behind it. */
public class EndpointListTest
{
    @Test public void everyUploadThePluginQueuesIsAnAllowedEndpoint()
    {
        for (String path : new String[]{"/loot", "/death", "/precheck", "/precheck/attest", "/progress", "/account", "/pb", "/chat", "/diagnostics", "/outfit", "/recommendations/12/response"})
        { assertTrue(path, ApiClient.allowed(path)); }
        assertFalse(ApiClient.allowed("/anything"));
    }
}
