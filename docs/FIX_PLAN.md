# Fix plan: plugin release after the 2026-11-28 audit

The Hub-approved plugin had an outside audit (Salt). This plan covers only the
findings that were checked against the code and RuneLite's Hub rules and kept:
one consent break, one disclosure mismatch, the client-thread load (PERF-1,
first priority) and four upload bugs. Everything else in the audit was
reviewed and left out on purpose (list at the end).

All of it ships as **one Hub update** (one `commit=` bump). The two website
changes go out first and fix the live consent problem for every member today,
with no plugin update needed.

## Order

| Step | What | Where | Ships |
|---|---|---|---|
| 0 | Stop the website sending PK loot as a clan filter | bot repo | website deploy, today |
| 1 | PERF-1: stop copying the event data on every tick and chat line | plugin | Hub update |
| 2 | The rest of the game-thread load (PERF-2, 3, 4, 5, 6) | plugin | Hub update |
| 3 | SEC-1 in the plugin, plus clan broadcasts | plugin, bot | Hub update |
| 4 | Upload bugs (BUG-1, 2, 3, 4, 6) and README fix (BUG-10) | plugin | Hub update |
| 5 | Build, in-game test by the owner, Hub PR | plugin-hub | Hub update |

Each step: write the failing test first, make the fix, run `./gradlew build`
on Java 11 and read the whole output.

---

## Step 0: website stops sending `sendPkLoot` as a filter (do today)

**Problem.** `claddyevents/services/pluginClanSettings.js:28` sends
`filters.sendPkLoot = true` by default. The plugin reads that value instead
of the member's own switch when "Use clan filters" is on, so any member with
that and "Wall of Fame drops" on uploads PK loot with "Send PK loot" off.

**Fix.**
- Remove the `plugin_clan_send_pk_loot` row from the filter fields. `sendPkLoot`
  stays in `SWITCHES` (the "Enable clan defaults" list, which asks the member
  first). Don't add it to `defaults`.
- The plugin already falls back to the member's own value when the key is
  missing (`Filters.flag(f, "sendPkLoot", config.sendPkLoot())`), so the
  version on the Hub today is fixed by this deploy alone.
- Leave the saved config row in the database; it's simply no longer read or sent.

**Test (bot `tests/`).** A new file: the clan preset's `filters` has no
`sendPkLoot` key, and `SWITCHES` still lists it.

---

## Step 1: PERF-1, the main load on the member's game

### What happens now

`SessionState.sync()`, `hello()` and `events()` each return a full
`deepCopy()`. The sync payload holds up to 30 events × 300 tasks. These calls
copy it:

- **Every game tick (0.6 s), at least twice:** `CollectionLogReader.onGameTick`
  → `permitted()` → `consent.accountPart` → `Consent.allows` → `new Filters`
  (copies `sync` and `hello`). `NewItemListener.onGameTick` does the same, and
  `PersonalBestListener` does too while a PB is pending.
- **Every chat message, several times:** six `onChatMessage` subscribers, most
  calling `Consent.allows`. `ClanChatRelay` also builds a second `Filters`.
  A busy clan chat or a raid's game messages means dozens of full copies a second.
- **Every drop:** `LootSubmitter` builds `LootPolicy` and `Filters` (four
  copies), then `events()` again in `LootMatcher`.
- **Every inventory or equipment change while a bank card exists:**
  `BankAttestor` copies `events()` and rebuilds every card.

`Consent.allows` builds a `Filters` only to call `accountAllowed`, which reads
the member's own `onlyAccounts` config. The copies are pure waste.

### Fix

1. **`SessionState` reads without copying.** Resolve once in the constructor,
   keeping the existing fields:
   - `clanPreset()`: the resolved preset (`sync.clanPreset`, else
     `hello.clanPreset`, only when `version == 1`), else an empty object.
     This also replaces the four hand-written lookups (REP-2).
   - `eventsView()`: the events array, as it is. `helloView()` / `syncView()`:
     the objects as they are.
   - Mark the view methods "do not modify", and keep `hello()`, `sync()` and
     `events()` (copying) only where data crosses to Swing or into a new
     `SessionState` (`SyncService.publish`, `IroncladPanel`).
   - A test calls every view method and checks the state is unchanged afterwards.

2. **One `Filters` per state change, not per call.** A new `FilterCache`
   (`@Singleton`):
   - holds the last `SessionState` instance, a config change counter, the
     `Filters` and the `LootPolicy`;
   - `filters()` and `lootPolicy()` rebuild only when `sync.state()` is a
     different instance or the counter moved;
   - the plugin's `onConfigChanged` bumps the counter for this group;
   - `Filters` and `LootPolicy` take `state.clanPreset()` instead of copying.

   Replace all seven `new Filters(...)` / `new LootPolicy(...)` sites
   (`Consent`, `ClanChatRelay`, `Screenshots`, `DeathListener`,
   `ActivityCollector`, and two in `LootSubmitter`) with `filterCache`.
   Merging the two classes into one (REP-3) can come later.

3. **`Consent.allows` does no work beyond reading.** Check `onlyAccounts`
   from the cached `Filters` and drop the `guard.refresh()` call (PERF-2,
   below).

4. **Event lists read the view.** `LootSubmitter` (`LootMatcher.matches`),
   `BankAttestor`, `ProgressBatcher` (two loops) and `SyncService.interval`
   switch to `eventsView()`. None of them change the array; check each, and
   copy the single event object where one does.

### Proof

- **TEST-5 (new `FilterCacheTest`):** one state with 30 events × 300 tasks.
  Fire 100 chat messages and 100 game ticks through the real subscribers:
  `Filters` is built exactly once. Change one config key: built once more.
- **Timing test (`PerfBudgetTest`):** 10,000 `Consent.allows` calls on that
  state. Record the before and after times in the commit message; before is
  expected to take seconds, after milliseconds. Only assert a generous ceiling
  (for example < 200 ms), so slow CI stays green.
- `grep -rn "new .*Filters(\|new LootPolicy(" src/main` shows only `FilterCache`.
- `grep -rn "state()\.\(sync\|hello\|events\)()" src/main` shows nothing
  outside `SyncService`/`ui`.

---

## Step 2: the rest of the game-thread load

| ID | Fix | Test |
|---|---|---|
| PERF-2 | Remove `guard.refresh()` from `Consent.allows`. Call it in `pulse()` (already there), on `GameStateChanged` (login, logout, hopping) and in `onConfigChanged`. Identity can't change between those: the name and profile type only change through a login or a hop. `Outbox` and every send callback already compare generations. | `ConsentTest`: `allows` never calls `refresh`; a hop to a non-standard world turns `identity()` null on the `GameStateChanged`. |
| PERF-3 | `BankAttestor`: a container change only sets `dirty`; the next `GameTick` rebuilds once. Inventory and equipment changes outside the bank are ignored unless the bank interface is open. | `BankAttestorTest`: 20 inventory changes in one tick → one rebuild. |
| PERF-4 | `AccountSnapshot`: mark dirty only on the exact diary-completion line (reuse `ActivityCollector`'s `DIARY` pattern), not on any message containing "diary". Read all quests (`Quest.getState` runs a client script per quest, ~200 of them) only once after login and after "Quest complete"; other collects reuse the last quest result. | `AccountSnapshotTest`: a chat line "diary" doesn't mark dirty; a level-up collect doesn't call `getState`. |
| PERF-5 | `Outbox`: cap queued screenshot bytes at 8 MB. Past the cap, the entry is queued without its image (loot, deaths and PBs already send without one). Precheck pictures are never dropped; past the cap that entry waits. | `OutboxTest`: 10 × 1.5 MB loot entries → total bytes held ≤ 8 MB, all 10 queued. |
| PERF-6 | `IroncladPanel.update` compares `SessionState` instances (plus `syncedAt`/message) instead of deep-copying and comparing both payloads on the Swing thread. A new instance means new data, since `SyncService` only publishes on change or a 304. | `PanelScrollTest`/`EventPanelsTest`: the same state twice → no rebuild. |

---

## Step 3: consent and disclosure

**SEC-1 in the plugin** (with step 0, belt and braces):
- `LootSubmitter`: `if (pk && !config.sendPkLoot()) return;`
- Delete `sendPkLoot` from `Filters` and from `ClanSettingsCard.FILTER_LABELS`.
- Add a `pkLoot` check alongside `loot` in `Consent`, so a PK drop already
  queued is dropped if the switch goes off.
- Test: replace the `sendPkLoot` assertion in `BetterThanDinkTest` with one
  where the preset says `true`, the local switch is `false`, a PK drop arrives,
  and `outbox.submit` is never called.

**Clan broadcasts.** The Hub description says chat relay sends "only typed
messages", but "Include clan broadcasts" defaults to on (`IroncladEventsConfig.java:216`,
and the clan default at `pluginClanSettings.js:19`).
**DECIDE (owner):**
- **(a), recommended:** default both to off. Members who want broadcasts
  turn them on. Note: RuneLite doesn't save untouched defaults, so everyone
  who never changed it stops sending broadcasts after the update.
- **(b):** keep them on and reword the next Hub PR's description and
  `warning=` line to say clan broadcasts are relayed.

---

## Step 4: upload bugs

| ID | Fix | Test |
|---|---|---|
| BUG-2 | Every path in `Outbox` that removes an entry (consent changed, older than 900 s, precheck without an image, and `clear()` on a generation change) calls `entry.callback` once with a failed `Result(0, {message: reason})`. `BankAttestor`'s callback already removes the key from `submitted` on failure, so the card can come back. | `OutboxTest`: each path calls the callback exactly once with `success() == false`. |
| BUG-1 | `AccountSnapshot.tick`: keep the submitted parts in a local and copy them into `last` only inside the success callback. On failure, merge them back into `pending` (newer pending values win) and set `dirty`. Depends on BUG-2, so a discarded upload also comes back. | `AccountSnapshotTest`: first `/account` answers 400 → next tick resends the same parts; expiry → resent. |
| BUG-3 | `onConfigChanged` splits keys. **Identity** (`apiKey`, `connect`, `onlyAccounts`): full reset as today. **Everything else**: bump the `FilterCache` counter and re-render the panel, no reset; consent is already rechecked at send time, and `AccountSnapshot.tick` already drops parts whose switch went off. Identity changes in one burst are coalesced: set `resetPending`, and run one reset on the next client-thread turn. "Enable clan defaults" writes only non-identity keys, so it causes no reset at all. | `LifecycleTest`: changing `levelMinimum` keeps `outbox.size()`; "Enable clan defaults" with 5 keys → zero `/hello`; changing `apiKey` → exactly one. |
| BUG-4 | `SyncService.failure`: set `blocked` only on 401, 403 and 426 (bad key, unlinked, outdated plugin). Every other error backs off as a retry does. | `SyncServiceTest`: a 404 then a 200 → syncing resumes; a 401 → blocked. |
| BUG-6 | `ChatNotices`: read `lines[0]` only when it is a JSON primitive. `BankAttestor.count`: skip non-numeric ids. `SyncService`: set `next` before `notices.accept`, so a bad notice can't cause an immediate re-poll. | `ChatNoticesTest`: a notice whose `lines` holds an object prints no line and throws nothing. |
| BUG-10 | README line 24: bank prechecks are sent when you press Send, or, after you choose "Send automatically" for an event, on each bank change for that event. | none (doc) |

---

## Step 5: release

1. Bump `VERSION` in `ApiClient`. `./gradlew build` on Java 11, all tests green.
2. Update README, `docs/API_CONTRACT.md` and `docs/VALIDATION.md` for what
   changed. Delete the hand-written counts and the local paths in
   `VALIDATION.md` (BP-9).
3. **Owner** runs `docs/MANUAL_TESTS.md` in game; agents don't play. Extra
   checks for this release:
   - a busy clan chat and a raid: no stutter;
   - change "Minimum level" with a drop queued: the drop still arrives;
   - "Enable clan defaults": no reconnect message;
   - a PK with "Send PK loot" off: nothing is sent.
4. Plugin-hub PR: bump `commit=` only, and keep `authors=cjlund9`. Reword
   `warning=` only if the broadcasts decision is (b).

## Reviewed and left out

These were checked against the code and RuneLite's rules and need no change:

- SEC-2 to SEC-7 (accepted by the Hub reviewers, or not a rule);
- BUG-5, 7, 8, 9 and 11 (can't happen, harmless, or how other Hub plugins
  already do it);
- PERF-1's broader "immutable model" rewrite (the cache gets the same win
  with a smaller Hub diff);
- REP-1, REP-4 to REP-10;
- BP-1 to BP-8 and BP-10. In particular: no whole-plugin reformat (it would
  make every future Hub review diff unreadable), and no pinned RuneLite
  version (the Hub builds against the latest).
