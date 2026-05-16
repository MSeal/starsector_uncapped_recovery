# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project goal

`starsector_uncapped_recovery` is a mod for **Starsector** (by Fractal Softworks)
that lifts the default cap on how many ships the player can recover after a
combat engagement. The intent is to make fleets built from many smaller hulls
more viable, since the vanilla recovery limit disproportionately penalizes them.

This is a game mod, not a standalone application. It is loaded by the Starsector
launcher at runtime; there is no `main()` we control.

## Status

Early scaffolding. The repo currently contains only `README.md`, `LICENSE`, and
`.gitignore`. The mod itself (`mod_info.json`, `data/`, optional Java sources)
has not been created yet.

## Background: how Starsector mods work

A mod is a folder dropped into `<Starsector install>/mods/`. Minimum structure:

```
mods/uncapped_recovery/
  mod_info.json          # required manifest
  data/                  # data overrides (JSON/CSV) merged over the base game
  jars/                  # optional compiled Java, if a script plugin is needed
```

- **`mod_info.json`** — manifest declaring `id`, `name`, `author`, `version`,
  `gameVersion`, `description`, `dependencies`, `jars`, and `modPlugin` (the
  fully-qualified class name of a `BaseModPlugin` subclass that serves as the
  code entry point).
- **Data overrides** — files under `data/` are *merged* over the base game's
  equivalents. The big one is `data/config/settings.json`: you only include the
  keys you want to change; the game layers your file on top of its defaults.
  Starsector parses JSON leniently (comments and trailing commas allowed).
- **Script plugins** — for behavior that data overrides can't express, compile
  Java against the game's `starfarer.api.jar`, package it as a `.jar`, list it
  in `jars`, and hook lifecycle events (`onApplicationLoad`, `onGameLoad`, …) or
  register `EveryFrameScript` / campaign listeners from a `BaseModPlugin`.

This install's bundled JRE is **Java 17** (Azul Zulu 17.0.10) — confirmed via
`Starsector\jre\bin\java.exe -version`. Mod code runs on that runtime, so build
the mod's Java with **JDK 17** and target Java 17 bytecode (`--release 17`).
Older Starsector releases shipped Java 7; do not assume a version — check the
bundled JRE of whatever install is being targeted.

## Implementation approach — where the cap actually lives

**The cap is in the recovery dialog UI, not in `settings.json`.** This was
clarified by the project owner and supersedes any "data-only" reading:

- The `settings.json` recovery keys (`baseShipRecoveryChance`,
  `probNonOwnNonRecoverablePerAlreadyRecoverable`, etc., around lines 680–690)
  only decide *which* ships become flagged recoverable. They do **not** impose
  the limit this mod targets — internally, any number of ships can be assigned
  to recovery.
- The real limit is in the **post-combat recovery dialog**: its UI only lets the
  player *select* a bounded number of ships (≈20–30) from the priority-ordered
  **non–story-point** section. Story-point recovery is a separate section and
  not the target here.

Consequence: **a data-only `settings.json` override will not lift this cap.**
The mod must reach the dialog's selection limit in code.

### What this means for implementation

1. **Locate the limit.** The recovery dialog UI is part of Starsector's
   compiled game code and is likely **obfuscated** (it is not in the readable
   `com/fs/starfarer/api/impl/...` packages). Decompiling is required to find
   the constant / method enforcing the ≈20–30 selectable-ship limit. Useful
   readable starting points in `starfarer.api.jar`:
   - `com/fs/starfarer/api/impl/campaign/FleetEncounterContext` — builds the
     recoverable-ships list (decompilable; `impl` package).
   - `com/fs/starfarer/api/campaign/listeners/ShipRecoveryListener` — a campaign
     listener hook fired around ship recovery.
   - `FleetInteractionDialogPluginImpl` — the post-battle interaction flow.
2. **Expect a runtime hook, not a static override.** If the limit sits in
   obfuscated UI code, it cannot be cleanly replaced by a data file or a
   subclass. The likely shape is a `BaseModPlugin` that, at the right moment,
   adjusts the limit via reflection or intercepts the dialog. Confirm the exact
   technique against how established mods touch the recovery dialog before
   committing to an approach.
3. **This mod will need compiled Java.** Plan for a `jars/` entry and a
   `modPlugin` class in `mod_info.json`.

Do not re-introduce a `settings.json`-only plan — it was based on an incorrect
reading of the mechanism.

When unsure how a hook is meant to be used, look at how established mods do it.
Good references: utility libraries like **LunaLib** (mod settings/config UI,
useful if this mod gains tunable options) and **MagicLib** (shared modding
helpers and examples). The official guide is the Starsector wiki
"Intro to Modding" page.

## Conventions

- The mod requires compiled Java (the cap is code-side — see above). Keep that
  Java minimal and surgical: touch only the recovery dialog's selection limit,
  nothing else, to limit compatibility risk across game versions and mods.
- If options become configurable, prefer LunaLib for the settings UI rather
  than hand-rolling one; declare it as a dependency in `mod_info.json`.
- Don't commit build artifacts. `.gitignore` already excludes `*.class`,
  `*.jar`, `*.zip`, and logs. The game install itself is never committed.
- Record the Starsector version this mod targets in `mod_info.json`
  (`gameVersion`) and in the README; recovery internals can shift between
  releases. The version string is shown on the Starsector launcher window and
  the main-menu screen — confirm it with the user before setting `gameVersion`.

## Local environment notes

- Starsector install: `C:\Program Files (x86)\Fractal Softworks\Starsector`.
  API to compile against: `starsector-core\starfarer.api.jar`.
- **Never modify anything under the install directory without asking first.**
  Read game files freely for reference; the mod is developed in *this* repo and
  copied/symlinked into the install's `mods\` folder only to test.
- Only the bundled **JRE** ships with the game (`Starsector\jre\bin`, Java 17) —
  there is no `javac`/`javap`. Building this mod needs a separately installed
  **JDK 17** to match that runtime. A Java decompiler (CFR, Vineflower, or
  Fernflower) is needed to inspect the obfuscated recovery dialog.

## Things Claude cannot do here

- Can't run or test the mod — that requires a local Starsector install and
  launching the game. Surface manual test steps for the user instead.
- The `starfarer.api.jar` is part of the user's game install and is not in this
  repo. Ask for its path (or relevant decompiled sources) before reasoning about
  exact API signatures.
