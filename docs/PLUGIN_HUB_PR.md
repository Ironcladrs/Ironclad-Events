# Plugin Hub submission

**Live on the Plugin Hub.** [runelite/plugin-hub#21480](https://github.com/runelite/plugin-hub/pull/21480) merged 2026-11-28 at commit `f25f39ab7c0787c677bceed94295b306d6f1abb2`.

## Releasing an update

The Hub builds the exact commit named in its entry file, so pushing here changes nothing for players until a new Hub PR lands.

1. Finish the change here, pass `./gradlew build` and the manual test guide, push, and note the full commit hash.
2. In `runelite/plugin-hub`, edit `plugins/ironclad-events` and change only `commit=` to that hash.
3. Keep `authors=cjlund9`. This repo belongs to a GitHub organization, so the Hub only lets the accounts named there update the plugin (reviewer, 2026-11-28). Open the PR from that account; one from anyone else gets the "non-author" label and waits for a reviewer.
4. Keep the `warning=` line, and reword it in the same PR if what the plugin sends changes.

The entry file as merged:

```
repository=https://github.com/Ironcladrs/Ironclad-Events.git
commit=f25f39ab7c0787c677bceed94295b306d6f1abb2
warning=This plugin submits your IP address, RSN, account id and the drops, prechecks, progress and other data you choose to turn on to ironcladrs.com, a 3rd-party server not controlled or verified by RuneLite developers.
authors=cjlund9
```

## 1.1.13 update PR

**Title:** `Update Ironclad Events to 1.1.13`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.13 (`docs/audits/2027-01-01.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or kinds of upload.
>
> - **Fractured Archive personal bests.** The PB upload now pairs the Archive's own total completion time with its
>   completion count, and counts the party from the Archive's party list (as Dink does), instead of taking the
>   last boss's time and always saying solo.
> - **Side panel fixes.** A team plan answer shows as soon as it is pressed; an ask about a task names that task;
>   a Domination territory lists what counts for it on its row, with the full list wrapped on hover.
> - **Less work on the game thread.** Drop matching normalises each event's item lists once per sync instead of on
>   every drop (about 50 ms per drop with two large events, now about 0.1 ms). Folded rows and long task lists are
>   built only when shown, and the panel waits to redraw while another sidebar panel is open.
>
> Tested in game by the owner. Covered by new unit tests, and the Hub rules test passes.
>
> Generated-by: Claude Code

## 1.1.12 update PR

**Title:** `Update Ironclad Events to 1.1.12`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.12 (`docs/audits/2026-12-31.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or kinds of upload.
>
> - **Finished tiles fold away.** In the plugin's own side panel, once the clan site says a task is finished for
>   good, done tasks start hidden behind "Show done (N)" and lose their "Counts" line, and Live progress rows that
>   only count for finished tasks fold behind "Show N finished". Display only: what is uploaded is unchanged.
> - **Bounty drops send themselves.** When a member who joined a clan bounty gets a drop of the item that bounty is
>   after, the plugin sends it as a drop (the existing loot upload, under the existing opt-in "Event tile drops"
>   switch, with a screenshot only when "Screenshots" is on), so the member needs no screenshot or password of their
>   own. The Bounties tab also shows the bounty's description and skips the start screenshot when the bounty needs
>   none.
>
> Tested in game by the owner. Covered by new unit tests, and the Hub rules test passes.
>
> Generated-by: Claude Code

## 1.1.11 update PR

**Title:** `Update Ironclad Events to 1.1.11`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: the warning already covers
"other data you choose to turn on", and the one new upload is sent only when the member presses its button, behind
Connect and its warning.

**Description:**

> Update to 1.1.11 (`docs/audits/2026-12-30.md`). No new dependencies, URLs, menu actions, client scripts or settings. Everything still goes only
> to `https://ironcladrs.com` through the injected OkHttp client.
>
> - **Rank alert in chat.** When the clan's site says a member looks ready for a clan rank, the plugin shows one fixed
>   line in the member's own chat ("you look ready for PvM Elite. Open a ticket in Discord to get the role."), and a
>   desktop notification if they turned those on. The notice comes in the sync answer the plugin already reads.
> - **My ranks in the side panel.** The My claims tab gets a folded "My ranks" box listing the ranks the site says
>   the member looks ready for, or how close the next ones are, read from the same sync answer. Its button opens
>   the member's own page on ironcladrs.com.
> - **Bounties tab.** A side panel tab, shown only while the clan's site has its bounty board on, lists the clan's
>   bounty posters from the sync answer and the member's own hunt. While the existing "Live event progress" switch
>   is on, the progress upload also carries the member's own kill count, with the times of the kill-count messages
>   seen this session, for the bosses of open kill-count bounties; the site counts it only toward a bounty the
>   member joined. The tab adds kills since the site's last reading at once (display only) and says when the
>   kills were last sent and what the site answered. The switch's description and the README say so.
> - **Kill counts read reliably.** Kill-count lines are also read when the game sends them as filtered (SPAM) game
>   messages, and non-breaking spaces are treated as spaces, as Dink does. Before this some bosses' counts were
>   never read.
> - **Finished events folded.** In My claims, claims from events that are over sit in one folded "Finished events"
>   box at the bottom of the panel.
> - **One failed upload no longer holds up the rest.** An upload that can't start is dropped with a note to its
>   owner instead of leaving the upload queue waiting.
> - **Send my look.** The My claims tab gets a "My look" box, shown only while the site has outfit uploads on. Its
>   button sends the local player's worn item ids, body kit and colours from the client's own `PlayerComposition`,
>   once per press, so the clan site can show the member's character on their event player cards. Nothing is read
>   or sent without the press, and never for another player.
>
> Tested in game by the owner. Covered by new unit tests, and the Hub rules test passes.
>
> Generated-by: Claude Code

## 1.1.10 update PR

**Title:** `Update Ironclad Events to 1.1.10`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.10 (`docs/audits/2026-12-23.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **Screenshots use less memory.** The plugin copied the whole frame a second time inside the DrawManager
>   listener. With the heap nearly full that threw an OutOfMemoryError into the GPU plugin's draw call, and
>   117 HD shut down. It now uses the frame DrawManager hands it and encodes it on its own worker thread, as
>   before; running out of memory there loses the picture, not the upload.
>
> Tested in game by the owner. Covered by new unit tests, and the Hub rules test passes.
>
> Generated-by: Claude Code

## 1.1.9 update PR

**Title:** `Update Ironclad Events to 1.1.9`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.9 (`docs/audits/2026-12-20.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **Task list: done tasks last, and a Hide done switch.** Inside the plugin's own side panel, done tasks
>   now sit after open ones under each heading, and a "Hide done" link takes them out of the list. It only
>   orders and hides rows in this plugin's panel; nothing in the client, menus or network changes.
>
> Not yet tested in game; the Hub build runs the tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.8 update PR

**Title:** `Update Ironclad Events to 1.1.8`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: no new upload.

**Description:**

> Update to 1.1.8 (`docs/audits/2026-12-10.md`). No new dependencies, URLs, menu actions, client scripts
> or uploads.
>
> - **Side panel redesign.** Game pictures through ItemManager, SpriteManager and SkillIconManager, an event
>   board grid with search, claims grouped by event, and tidier event, team and progress views.
> - **Include RuneLite window** (on by default, a personal setting). Screenshots the member already chose to
>   send now include RuneLite's window, using RuneLite's `ImageCapture.addClientFrame` as the Screenshot
>   plugin's Include client frame does. The setting says the title bar can show the display name and that
>   any open side panel is in the picture; members can turn it off.
>
> Tested in game by the owner.
>
> Generated-by: Claude Code

## 1.1.7 update PR

**Title:** `Update Ironclad Events to 1.1.7`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.7 (`docs/audits/2026-12-07b.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **A picture for every precheck.** A precheck the plugin can count from the bank now also offers the
>   existing Take screenshot button, so members can send a picture instead.
>
> Not yet tested in game; the Hub build runs the tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.6 update PR (draft)

**Title:** `Update Ironclad Events to 1.1.6`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.6, which includes 1.1.5 (`docs/audits/2026-12-05b.md`, `docs/audits/2026-12-07.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **Spread-out syncs.** The waits between syncs, and the retries after an error, now get up to a quarter
>   more at random, so many members' plugins don't all reach ironcladrs.com in the same second after a
>   site restart.
> - **ToA personal bests (1.1.5).** The game posts the last room's time before the raid's, and the plugin kept
>   the first, so a room's record could be sent as the raid's. It now keeps the last time line before the
>   kill count, as Dink does, and sends it only if the game calls it a new personal best.
> - **Disclosure (1.1.5).** The clan site now puts personal bests the plugin sends (time, gear, screenshot) on
>   its public PB ladder straight away instead of after a staff review; the settings and README say so.
>
> Not yet tested in game; the Hub build runs the tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.5 update PR (draft)

**Title:** `Update Ironclad Events to 1.1.5`

**Entry file change:** only `commit=`. `warning=` and `authors=cjlund9` are unchanged: nothing new is sent.

**Description:**

> Update to 1.1.5 (`docs/audits/2026-12-05b.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **ToA personal bests.** The game posts the last room's time before the raid's, and the plugin kept the
>   first, so a room's record could be sent as the raid's. It now keeps the last time line before the kill
>   count, as Dink does, and sends it only if the game calls it a new personal best.
> - **Disclosure.** The clan site now puts personal bests the plugin sends (time, gear, screenshot) on its
>   public PB ladder straight away instead of after a staff review; the settings and README say so.
>
> Not yet tested in game; the Hub build runs the tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.4 update PR (draft)

**Title:** `Update Ironclad Events to 1.1.4`

**Entry file change:** only `commit=`, to the commit that holds 1.1.4. `warning=` and `authors=cjlund9` are
unchanged: nothing new is sent.

**Description:**

> Update to 1.1.4 (`docs/audits/2026-12-05.md`). No new dependencies, URLs, menu actions, client scripts or
> uploads.
>
> - **Hide PMs in screenshots.** A new setting, on by default, hides the split private message box for the one
>   frame a screenshot uses and shows it again right after, as Dink's "Hide Split PMs" does. It only shows the
>   box again if it hid it, so nothing the game hid is revealed. The chat box stays in the picture.
>
> - **Fewer false "couldn't reach the site" lines.** Uploads wait up to 30 seconds for ironcladrs.com (it was
>   OkHttp's default 10, which a drop with a screenshot can exceed), and the site's "still filing this" answer
>   is no longer reported as an outage.
>
> Not yet tested in game; the Hub build runs the tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.3 update PR (draft)

**Title:** `Update Ironclad Events to 1.1.3`

**Entry file change:** only `commit=`, to the commit that holds 1.1.3. `warning=` and `authors=cjlund9` are
unchanged: nothing new is sent.

**Description:**

> Update to 1.1.3 (`docs/audits/2026-12-02.md`). No new dependencies, URLs, menu actions, client scripts,
> settings or uploads.
>
> - **My team tab.** The side panel gets a third tab listing the member's own team in a clan event, captains
>   first, with a search box and a section that folds shut (teams run to 50 and more). It is read from
>   ironcladrs.com with the existing sync and shows what the site's My Team page already shows; nothing is
>   sent for it and no other team is shown. The team's captain and co-captain also see each member's approved
>   claims in that event; the site sends those numbers only to them.
> - **Live progress moves as you play.** The panel's Live progress box showed only what the site last heard,
>   so it moved in steps every few minutes. It now counts the gain from the event's starting total (sent by
>   the site) using the client's own XP and kill-count messages. This is display only: uploads are unchanged
>   and still go only while the member's Live event progress switch is on.
> - **Wording.** The drop screenshot setting and README say that event drop pictures are seen by everyone in
>   the event. The README now also lists the event codeword overlay, which shipped in 1.1.1.
>
> `./gradlew build`: 138 tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.2 update PR (merged 2026-12-01, runelite/plugin-hub#21652)

**Title:** `Update Ironclad Events to 1.1.2`

**Entry file change:** only `commit=`, to the commit that holds 1.1.2. `warning=` and `authors=cjlund9` are
unchanged: nothing new is sent.

**Description:**

> Update to 1.1.2: two fixes (`docs/audits/2026-12-01.md`). No new dependencies, URLs, menu actions,
> client scripts, settings or uploads.
>
> - **A teleport, world hop or short disconnect no longer resets the plugin's session.** The game is
>   briefly in its loading state during a teleport, and the plugin read that as a logout: it cancelled
>   uploads in flight and emptied its upload queue, so a drop followed by a quick teleport could lose
>   its upload, and the side panel and event codeword blanked for a moment. Loading, hopping and a
>   lost connection now keep the session; logging out, or changing account, key or world type, still
>   resets it.
> - **A logout no longer loses an upload.** A logout still starts a new session, but uploads already
>   captured (a drop, PB or death and its screenshot) now finish, each sent as the account it was
>   captured on, instead of being cancelled or thrown away. After a logout an upload still needs
>   Connect, the same plugin key and the member's own switch for it; turning the plugin off still
>   stops everything.
>
> The teleport reset was found from the owner's screen recording; both fixes are covered by new unit tests.
> `./gradlew build`: 126 tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.1 update PR (merged 2026-12-01, runelite/plugin-hub#21636)

**Title:** `Update Ironclad Events to 1.1.1`

**Entry file change:** only `commit=`, to the commit that holds 1.1.1. `warning=` and `authors=cjlund9` are
unchanged: the warning already covers "other data you choose to turn on", and the one new upload has its
own switch that starts off with the same warning.

**Description:**

> Update to 1.1.1: fixes from member reports and our own audit (`docs/audits/2026-11-30.md`). No new
> dependencies, URLs, menu actions or client scripts. Everything still goes only to
> `https://ironcladrs.com` through the injected OkHttp client.
>
> - **Chat:** "couldn't reach the site" was posted on every world hop (the site rate-limited a progress
>   upload and the plugin read that as an outage). It now shows only for a real outage, once. The
>   plugin's own chat lines are capped at one a minute (the rest bundled into one line) and get a
>   colour setting.
> - **New opt-in switch, "Send error reports":** off by default, with the third-party warning. When an
>   upload is refused or the plugin hits an error, it sends what failed: route, HTTP status, error code,
>   counts, plugin and RuneLite versions, and for plugin errors the exception class and the plugin's own
>   stack frames. Never upload contents or exception messages. At most once every five minutes.
> - **Death, pet, combat task and diary announcements** (each behind its existing opt-in switch) now
>   carry what the clan's Dink cards show: gp lost, the NPC that killed you and whether another player
>   did (never that player's name), the pet's name from the game's next message, combat task points
>   from the player's own varbits, and the number of diaries finished.
> - **Event codeword:** while a member's event is on, an overlay shows its password and the time (UTC),
>   like Wise Old Man's event codeword, so screenshots prove when they were taken. Display only; the
>   password comes from the site once the clan has posted it.
> - **Clan filters shown in the settings tab:** "Use clan filters" already applied the clan's filter
>   values live but left the member's own showing in the settings tab. Turning it on now saves the
>   member's own filter values and copies the clan's into those settings; turning it off puts the
>   member's back. This is one new settings write, made only when the member turns clan filters on or
>   presses Update in the side panel, and only to filter settings, never an upload switch or Connect
>   (`filters/ClanCopy.java`; `HubRulesTest` checks it).
> - **Fixes:** the bank precheck card now shows with nothing worn or carried, and says when the
>   member's own Bank prechecks switch is off; a started Karamja diary is no longer counted as done.
>
> Tested in game by the owner. `./gradlew build`: 124 tests, including the Hub rules test.
>
> Generated-by: Claude Code

## 1.1.0 update PR (merged 2026-11-30, runelite/plugin-hub#21576)

**Title:** `Update Ironclad Events to 1.1.0`

**Entry file change:** only `commit=`, to the commit that adds this draft. Its code is the same as
`2c0e471`; this commit only adds documents. `warning=` and `authors=cjlund9` are
unchanged: nothing new is sent, and clan broadcasts now send less.

**Description:**

> Update to 1.1.0. Fixes from an outside audit, plus clan filter options. No new dependencies, URLs,
> menu actions, client scripts or config writes; every upload still starts off behind the same warning.
>
> - **Consent:** the clan's website preset can no longer switch on "Send PK loot"; only the member's own
>   switch counts. "Include clan broadcasts" in the clan chat relay now starts off.
> - **Client thread:** the rules for what may be sent are built once per sync or settings change
>   instead of copying the sync payload on every tick and chat line (about 1.5 ms per check before,
>   0.02 ms after, on the largest payload). Bank precheck cards rebuild at most once per tick, quests
>   are read only after login or a quest, and queued screenshots are capped at 8 MB.
> - **Uploads:** a discarded upload always reports back, failed account uploads are resent, changing
>   a filter no longer clears the queue, and only 401, 403 and 426 stop syncing.
> - **New settings (no new data sent):** "Every level from" and "Minimum value lost" for death
>   announcements, and a "UIM clan filters" switch for the clan's Ultimate Ironman death rules. The
>   death minimum reads the player's own carried and worn items, skull and Protect Item on their own
>   death, the way Dink's `deathMinValue` does, only to decide whether to post. Nothing about the
>   items is sent, and nothing is shown in game.
> - **Linking:** while waiting for approval, the link check retries through a dropped connection or
>   a site restart until the code expires, using the same injected OkHttp client and
>   `https://ironcladrs.com` only.
>
> `HubRulesTest` in the repo checks the Hub rules (forbidden APIs, warning and defaults, single host)
> on every build.
>
> Generated-by: Claude Code

Open it from the `cjlund9` account (the fork `cjlund9/plugin-hub`), so it isn't labelled non-author.

## Review notes sent with the first submission

Ironclad Events is a side panel for Ironclad clan events on ironcladrs.com: team, revealed tasks, standings, priorities, prechecks and claim status. Every upload starts off with the exact third-party-server warning and goes only to https://ironcladrs.com. No event requires the plugin.

Optional local-player uploads: qualifying event/Wall of Fame drops and optional screenshots; counts for a small staff-named precheck item list, shown before sending; event-tracked XP/KC and logged-in event activity; collection log, combat achievements, levels, account type, quests and diaries; newly announced PBs with worn gear and optional proof. PBs require staff review; progress never scores until WOM confirms it. Additional independent opt-ins send own death/time (no position, killer names or loss values; an optional minimum, like Dink's deathMinValue, reads the player's own carried and worn items on their death to decide whether to post, and sends nothing about them), optional publicly announced death screenshots, own pet notifications, level milestones and clue tier/count. All default false. Connect is the single gate for every request and carries the exact third-party warning; nothing is sent while it is off. Upload switches below it default off. An optional panel button, Enable clan defaults, turns on the clan's recommended uploads only after a confirmation that repeats the same warning and names each switch. A separately isolated opt-in package relays only typed messages from the named clan channel, like Clan Chat Webhooks.

No port, file access, runtime loading, input injection, outgoing-chat modification, overlays, infoboxes or added game menu entries. HTTP code is in `api/ApiClient.java`, using the injected OkHttpClient/Gson asynchronously and refusing redirects. Uploads/retries/captures stay in memory. Account/world/consent changes cancel pending work.

Sensitive APIs: `CollectionLogReader` has the single documented allowed `menuAction(-1, InterfaceID.Collection.SEARCH_TOGGLE, MenuAction.CC_OP, 1, -1, "Search", null)` and the collection-log init `runScript`. Quest reads use RuneLite `Quest.getState(client)`, which invokes the quest-status script. Other players’ POH logs are excluded. Cache/CA script constants with no gameval equivalent are named and documented.

Readers/sanitization attribution and full BSD notices are included in NOTICE and adapted files. Public repository: https://github.com/Ironcladrs/Ironclad-Events; author Minusmoney; Java 11; build=standard; no main third-party dependencies.

Generated-by: Claude Code

## Submission gate

Re-read the current plugin-hub README, Plugin-Hub-Review, Rejected-or-Rolled-Back-Features and example-plugin AGENTS.md. Run the forbidden-API scan and Java 11 build. Verify all upload defaults/warnings and optimized PNGs. Record the owner’s manual acceptance results. Select the exact tested commit for one submission. Server switches may stay dark; unfinished client code must not be submitted.
