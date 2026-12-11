# Contributing to Ironclad Events (RuneLite plugin)

Thanks for helping. This plugin is published on the RuneLite Plugin Hub, so
every change has to pass RuneLite's rules as well as ours.

## How changes get in

1. Fork this repo and make a branch in your fork.
2. Open a pull request against `main`. `main` only accepts pull requests, and
   the owner reviews and merges.
3. Only the owner submits releases to the Plugin Hub and tests them in game.

## Setting up

You need Java 11 or newer.

```
./gradlew build
```

`build` runs `HubRulesTest`, which fails on anything the Plugin Hub would reject
(reflection, `Thread.sleep`, other HTTP clients, uploads that start switched on,
and more). A pull request must build cleanly.

`./gradlew run` starts a development RuneLite client with the plugin. To log in
with a Jagex account, follow
[RuneLite's guide](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

## Rules

Read `AGENTS.md` first: it lists RuneLite's development rules and every feature
the Hub forbids. The ones that matter most here:

- **Never automate the game.** No injected input, no scripts that play, no
  screen-control tools on RuneScape: it gets accounts banned.
- **Every upload is opt-in.** A new upload gets its own switch, off by default,
  with RuneLite's third-party warning, and the server can never turn it on.
- **Only talk to `https://ironcladrs.com`.**
- **Nothing heavy on the game thread**, and no blocking network or disk work on it.
- **Don't rename config keys** without a migration, and don't reformat code you didn't change.

What the server expects is in `docs/API_CONTRACT.md`. In-game checks before a
release are in `docs/MANUAL_TESTS.md`.

## Pull request checklist

- `./gradlew build` passes.
- One change per pull request, with tests where possible.
- Say what you changed and what should be checked in game.
