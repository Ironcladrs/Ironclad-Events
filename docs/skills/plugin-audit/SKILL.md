---
name: plugin-audit
description: Audit the Ironclad Events RuneLite plugin before a Plugin Hub release, or when someone sends an outside audit to check. Runs the automatic Hub rules test, then reviews consent, the game thread, lost uploads and disclosure against RuneLite's real rules and the decisions already made. Every finding is verified against the code before it is reported. Use when asked to "audit the plugin", "review the plugin for the Hub", or "check this audit".
---

# Plugin audit

The plugin runs inside members' game clients, sends their data to ironcladrs.com,
and is reviewed by RuneLite staff before every update. An audit answers three
questions for each finding: **would the Hub reject it, does it hurt a member, or
is it only tidiness?** Report the first two. Note the third in one line, or drop it.

Outside audits tend to get the code right and the rules wrong: without
RuneLite's rules, many of their findings are things the Hub already accepts.
So every finding is checked against the rules below and the code before it is
written down.

## 1. Run the automatic half first

```
./gradlew build
```

`src/test/java/com/ironcladrs/events/HubRulesTest.java` enforces the rules that
can be checked mechanically. A failure is a finding with its evidence already
attached; copy its message. It covers:

| Check | Rule |
|---|---|
| `noForbiddenLanguageFeatures` | Hub: no reflection, JNI/JNA, Unsafe, processes, class loading, code generation, Java serialization |
| `runeLiteApiRules` | AGENTS.md: no `Thread.sleep`, `Desktop`, other HTTP clients, new Gson/OkHttpClient, raw file I/O (`java.io.File`, `java.nio.file`), blocking `execute()`, or executors outside `WorkExecutor`; `log.info` only for start and stop in `IroncladEventsPlugin`; exactly one `menuAction` (the collection log toggle); no input injection; nothing left from the template |
| `onlyEverTalksToIroncladrs` | every URL is `https://ironcladrs.com` |
| `everyUploadSwitchStartsOffWithTheWarning` | exactly Connect and the `UPLOAD_KEYS` carry RuneLite's warning, all start off, every key is wired |
| `theServerNeverTurnsOnAnUpload` | the clan preset never reads or writes an upload switch (the PK loot bug, SEC-1) |
| `handlersNeverCopyThePayload` | no copying `state().sync()/hello()/events()` in game-event code, rules only from the `Rules` cache, `Consent` only reads, no full quest read in a handler (PERF-1, 2, 4) |
| `everyOutboxRemovalTellsItsOwner` | every discarded upload calls its callback (BUG-2) |
| `docsMatchTheSwitches` | README has a row per upload switch; the Hub PR text matches the defaults; `authors=cjlund9` and the version agree |

When a review finds a new mechanical rule, add it to `HubRulesTest` in the same
change, and prove it fails by putting the bug back once.

## 2. Read the rules (don't review from memory)

- `AGENTS.md`: RuneLite's agent guidelines and the full forbidden-feature list
  (language, boss, PvP, menu, interface, input, data and privacy, content).
- The live rules, fetched once per audit, because they change:
  - https://github.com/runelite/plugin-hub/blob/master/README.md
  - https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features
  - https://secure.runescape.com/m=news/third-party-client-guidelines?oldschool=1
- `docs/PLUGIN_HUB_PR.md`: what the reviewers were told and approved,
  including the `warning=` line. A change in what is sent needs that text
  updated in the same Hub PR.
- `docs/API_CONTRACT.md`: what the server expects; the server side lives in
  `claddyevents/services/plugin*.js`.

## 3. Review these areas, in this order

1. **Consent.** Each upload goes only while its own switch is on, rechecked at
   send time (`queue/Consent.java`, `Outbox.pump`). No server value (`clanPreset`,
   `features`, `limits`) turns an upload on. "Use clan filters" may change *how
   much* an upload the member turned on sends; that is disclosed in its setting.
   Making clan filters stricter-only is a clan policy choice, not a bug.
2. **The game thread.** Anything in an `@Subscribe` handler or the 1 s pulse runs
   on the client thread. Look for copies of the sync payload, per-call rebuilds,
   regex compiles, client scripts and work over every item, quest or skill.
   Measure before calling it slow: write a timing test against a full-size state
   (30 events × 300 tasks, as `AuditFixesTest.bigState` builds).
3. **Lost or doubled uploads.** Follow each upload from its collector through
   `Outbox` to the callback. A value marked as sent before the site accepts it,
   a discard without a callback, or a settings change that clears the queue is a
   bug.
4. **Disclosure.** README, the config descriptions, the Hub description and
   `warning=` line, and the site's privacy page say what the code sends.
5. **Robustness.** Server JSON read with a throwing getter, a failure that stops
   syncing for good, an executor or listener that outlives `shutDown`.

## 4. Already decided: don't report these again

Each was checked against the rules and accepted by the Hub reviewers, or is
clan policy. Report one only if the code or the rules have changed since.

| Topic | Decision |
|---|---|
| Clan chat relay sends other members' names and messages | Allowed: Clan Chat Webhooks does the same on the Hub. "No crowdsourcing other players" is about players around you, not your own clan channel. It is opt-in and limited to the named clan channel. |
| Screenshots include the chatbox | Allowed, as in Dink and RuneLite's screenshot plugin. Hiding chat would be a feature, not a fix. |
| "Enable clan defaults" writes switches through `setConfiguration` | Accepted by the reviewers: it confirms first, repeats the warning, names each switch and only ever turns switches on. |
| The warning text is longer than RuneLite's sentence | Accepted: it contains RuneLite's clause and says what is sent. |
| `rsn` and `accountHash` in the `/sync` query string | Our own HTTPS origin; only our server logs see it. |
| The collection log search toggle (`menuAction` + `runScript`) | How the other collection log sync plugins read the log; accepted by the reviewers. Reading it once per session would make the data stale. |
| A whole-plugin reformat or a pinned RuneLite version | Don't: a reformat makes the next Hub diff unreadable, and the Hub builds against the latest RuneLite anyway. |
| Dates and quoted requests in comments | House style on purpose. |
| Overflow in a drop's value total | Long arithmetic; a single stack can't overflow it, and pushing the total past its limit would take far more gold than exists. |

## 5. Verify every finding before it goes in the report

For each candidate:
1. Open the lines it cites and confirm the code does what the finding says.
2. Name the rule it breaks (a quoted line from AGENTS.md or a Hub page) or the
   member it hurts (what they lose or see). Neither: it's tidiness.
3. Describe a concrete case: which settings, which event, what happens.
4. Where the server is involved, check `claddyevents/services/plugin*.js` for
   what it actually sends (the PK loot bug was live because the site defaulted
   that filter to on).

Drop anything you can't verify, and say that you dropped it.

## 6. Report

Write `docs/audits/YYYY-MM-DD.md`, and give the user the short version in plain
language:

| Verdict | Meaning |
|---|---|
| **Hub risk** | breaks a written Hub rule; fix before the next release |
| **Member bug** | a member loses data, sends more than they chose, or the game slows |
| **Tidy** | code quality only; one line, no fix plan needed |
| **Not a problem** | checked and fine, with the reason (for an outside audit's rows) |

Each row gives the evidence (`file:line`), the concrete case, the fix, and the
test that will prove it. When checking someone else's audit, give every one of
their rows a verdict, so nothing is left unanswered. Then offer to write the
fix plan (`docs/FIX_PLAN.md` is the model).

Agents never play the game. Finish with what the owner must test in game
(`docs/MANUAL_TESTS.md` plus the checks for this release).
