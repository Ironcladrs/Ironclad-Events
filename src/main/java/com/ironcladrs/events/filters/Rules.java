package com.ironcladrs.events.filters;

import com.ironcladrs.events.IroncladEventsConfig;
import com.ironcladrs.events.loot.LootPolicy;
import com.ironcladrs.events.sync.SessionState;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The member's rules (Filters and LootPolicy), built once per session state and config change and
 * shared by every handler. They used to be rebuilt, copying the whole sync payload, on every game
 * tick and chat line (audit PERF-1). One live state exists at a time, so one cached entry is enough.
 */
public final class Rules
{
    private static final AtomicLong CONFIG_VERSION = new AtomicLong();
    private static final AtomicLong BUILDS = new AtomicLong();
    private static volatile Rules last;
    private final IroncladEventsConfig config;
    private final SessionState state;
    private final long version;
    public final Filters filters;
    public final LootPolicy loot;
    private Rules(IroncladEventsConfig config, SessionState state, long version)
    {
        this.config = config; this.state = state; this.version = version;
        filters = new Filters(config, state); loot = new LootPolicy(config, state);
    }
    public static Rules of(IroncladEventsConfig config, SessionState state)
    {
        Rules current = last; long version = CONFIG_VERSION.get();
        if (current != null && current.config == config && current.state == state && current.version == version) { return current; }
        BUILDS.incrementAndGet();
        Rules built = new Rules(config, state, version); last = built; return built;
    }
    /** Called for every change in the plugin's config group, so the next read sees the new values. */
    public static void configChanged() { CONFIG_VERSION.incrementAndGet(); }
    /** Drops the cached state on shutdown. */
    public static void clear() { last = null; CONFIG_VERSION.incrementAndGet(); }
    /** How many times the rules were built; for tests. */
    public static long builds() { return BUILDS.get(); }
}
