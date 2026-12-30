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

**Scope: Starsector 0.98a only. Do not port to 0.98.5a+.** 0.98.5a made the cap
a vanilla setting (`maxRecoverableShipsNormalOrStory` in `settings.json`, read by
`FleetEncounterContext.getRecoverableShips`) and clamped the vanilla recovery
dialog to 14 scrolling columns. Confirmed in game on 0.98.5a-RC9: with the
setting at 200 the vanilla roll returned 86 + 64 ships from 150. The project
owner decided the mod is therefore obsolete there (2026-12-30). An abandoned
0.98.5a port (setting-swap cap override, `StoryPoints`, juvenile-Dweller rule,
`DebugVanillaRecovery` harness) is shelved in the local git stash
`0.98.5a port + DebugVanillaRecovery harness`. The rest of this file describes
0.98a.

**v1.0.0 ready to release.** Fully implemented, playtested, and packaged.
`build.ps1 -Package` produces the shipping zip at
`dist/UncappedRecovery-1.0.0.zip`. Version Checker manifest
(`uncapped_recovery.version` + `data/config/version/version_files.csv`) is
in place; `changelog.txt` is bundled; forum-thread BBCode is drafted in
[notes/forum-thread.md](notes/forum-thread.md). What remains is user-side
only: push `main` to GitHub, create the `v1.0.0` release, and post the
forum thread — see [notes/publishing.md](notes/publishing.md) for the
full checklist.

### Repo layout

- `mod_info.json` — manifest; `modPlugin` = `uncappedrecovery.UncappedRecoveryModPlugin`.
- `data/config/uncapped_recovery.json` — the mod's own config (cap + selector
  options); see `Config` and the README's Configuration table.
- `data/config/settings.json` — registers `uncappedrecovery` in
  `ruleCommandPackages` so the rule engine finds our command classes.
- `data/campaign/rules.csv` — higher-scored rule rows that route station /
  pirate-base battles (`UncappedMarketCMD`) and Dweller fights
  (`UncappedDwellerCMD`) through the recovery dialog. The station rule has a
  second condition `$global.uncappedRecovery_active` that gates on the
  Nex-compat probe — when the probe fails the rule does not fire at all and
  Nex's own `nex_marketHostileEngageSel` wins by default (we never break Nex).
- `src/uncappedrecovery/` — `UncappedFleetEncounterContext` (the cap override),
  `UncappedFleetInteractionDialogPlugin` (routes recovery to the custom selector),
  `UncappedMarketCMD` (router: `MarketCMD` subclass that delegates to
  `UncappedNexMarketCMD` when Nexerelin is detected, else uses its own
  vanilla-derived `engage()`), `UncappedNexMarketCMD` (`Nex_MarketCMD` subclass
  preserving Nex's response-fleet handling; lazy-loaded so Nex absence does NOT
  crash), `NexCompat` / `DefaultNexCompat` (the strategy that does the
  lazy delegation + try/catch), `NexProbe` (interface for the startup
  Nex-compat sanity check), `UncappedDwellerCMD` (`DwellerCMD` subclass for
  Dweller fights), `RecoveryShipSelectorNative` (the scrolling recovery
  selector with native ship icons + F1/hover ship tooltip),
  `DebugSelector` (on-load test harness, gated by the `debugSelector` config key),
  `Config`, `Log`, `UncappedRecoveryCampaignPlugin`, `UncappedRecoveryModPlugin`.
- `test/uncappedrecovery/ModTests.java` — self-contained test harness (no
  JUnit dependency) covering every conditional path in the Nex-compat router
  and the startup probe. Runs via `test.ps1`.
- `build.ps1` — compiles `src/` and packages `jars/UncappedRecovery.jar`.
  **Build-time dependency:** Nexerelin's `ExerelinCore.jar` (needed because
  `UncappedNexMarketCMD extends Nex_MarketCMD`). On first build the script
  downloads a pinned Nex release from GitHub into `.cache/nex/` and SHA-256
  verifies it — no local Starsector install required for the dependency. The
  mod does NOT require Nexerelin at runtime — Java's lazy class loading keeps
  `UncappedNexMarketCMD` out of the resolution path for end users without Nex.
- `scripts/nex-jar.ps1` — dot-sourced by `build.ps1` and `test.ps1` to fetch
  the cached Nex jar (downloads on first call). Bump `$nexVersion` /
  `$nexSha256` together to target a newer Nexerelin.
- `test.ps1` — compiles `test/` against the production classes and runs
  `uncappedrecovery.ModTests` as a plain Java main. Exits non-zero on any
  failed assertion.
  `jars/`, `build/`, `dist/`, `.cache/` are gitignored.
- `notes/blockers.md` — API/sandbox restrictions and design rationale.

To test, the mod folder must be in `<Starsector install>\mods\` — copy it there
or symlink it (ask before touching the install directory).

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

**Confirmed by decompiling `starfarer.api.jar` (CFR).** The cap is *not* in
`settings.json` and *not* in obfuscated UI code — it is a hardcoded local
variable in a readable `api/impl` class:

- `com.fs.starfarer.api.impl.campaign.FleetEncounterContext.getRecoverableShips(...)`
  declares `int maxRecoverablePerType = 24;`.
- That `24` caps **two** lists independently, as ships are added in
  priority order:
  - the normal (non–story-point) recoverable list — `if (result.size() >= maxRecoverablePerType) continue;`
  - the story-point recoverable list — `... || storyRecoverableShips.size() >= maxRecoverablePerType) continue;`
- So the real vanilla limit is **24 per list** (the project owner recalled
  "20–30" — it is 24). The `settings.json` recovery keys only influence *which*
  ships roll as recoverable; they do not impose this count.

The post-combat flow that hits it:
`com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl` holds a
`protected FleetEncounterContext context = new FleetEncounterContext();` and
calls `context.getRecoverableShips(...)`. That dialog is selected by
`CoreCampaignPluginImpl.pickInteractionDialogPlugin(...)`, which returns
`new FleetInteractionDialogPluginImpl()` at `PickPriority.CORE_GENERAL` for
`CampaignFleetAPI` targets.

Decompiled reference sources are kept (gitignored) at
`C:\Users\mseal\Downloads\ss_decompiled\src\` — `FleetEncounterContext.java`,
`FleetInteractionDialogPluginImpl.java`, `CoreCampaignPluginImpl.java`.

### Recommended implementation (clean modding API, no bytecode hacking)

1. `UncappedFleetEncounterContext extends FleetEncounterContext` — override
   `getRecoverableShips(...)` with a copy of the vanilla method body, raising
   `maxRecoverablePerType`. The method's only non-public dependency, the
   `private` field `salvageRandom`, is reachable via the public
   `getSalvageRandom()` getter — no reflection needed.
2. `UncappedFID extends FleetInteractionDialogPluginImpl` — in its constructor,
   reassign the `protected context` field to `new UncappedFleetEncounterContext()`
   (the parent's field initializer runs first; the constructor body overrides it).
3. A `BaseCampaignPlugin` subclass whose `pickInteractionDialogPlugin(...)`
   returns `UncappedFID` for `CampaignFleetAPI` targets at a priority above
   `CORE_GENERAL` (e.g. `MOD_GENERAL`), so it wins over the core dialog.
4. A `BaseModPlugin` that registers that campaign plugin in `onGameLoad(...)`
   via `Global.getSector().registerPlugin(...)`. `BaseCampaignPlugin.isTransient()`
   is `true`, so the plugin is not saved — re-registering each load is correct
   and does not duplicate. An `unregisterPlugin(id)` guard before registering
   covers dev-mode reloads.

This mod **needs compiled Java** — plan for a `jars/` entry and a `modPlugin`
class in `mod_info.json`.

### CRITICAL UI constraint — the recovery dialog does not scroll

Decompiled from `starfarer_obf.jar`:
`com.fs.starfarer.ui.newui.FleetMemberRecoveryDialog` is the UI behind
`InteractionDialogAPI.showFleetMemberRecoveryDialog(...)`. Its layout:

- rows are **fixed at 2** (`int n2 = 2`);
- columns **scale with the list**: `n3 = max(8, round(list.size() / 2))`;
- cell size is `74px`, and the panel width `f7 = n3 * 74 + 24` also sizes the
  **title bar and divider bars** — i.e. the whole dialog widens, it is not a
  fixed viewport;
- there is **no scroller / clip / viewport** anywhere in the class.

So the dialog is a 2-row grid that grows horizontally without bound. Vanilla's
cap of 24 → 12 columns → ~912px wide, which is why 24 was chosen: it is a
**UI-fit number**, not just a balance knob. Rough fit on a 1080p-class window is
~40 ships (~1500px); 100 ships would be ~3700px wide — title, grid and buttons
run off-screen and become unusable.

**Consequence:** feeding a large list to the vanilla recovery dialog breaks the
UI. A truly "uncapped" list needs either a UI-safe finite cap or a custom
scrolling picker — see open items.

### Open items / caveats

- **UI-safe cap vs. custom picker.** With the vanilla dialog the practical
  ceiling is resolution-dependent (~40 on 1080p, fewer on smaller windows).
  Investigation outcome: **there is no vanilla scrolling fleet-member picker.**
  `FleetMemberRecoveryDialog` is the only fleet-member picker class; the generic
  `showFleetMemberPickerDialog` does not route to a scrolling alternative. So a
  true uncap needs a **custom UI**. The modern API can do a scrolling grid —
  `CustomPanelAPI.createUIElement(w, h, true)` yields a scroller and
  `TooltipMakerAPI.addShipList(cols, rows, iconSize, color, members, pad)`
  renders a ship grid — but `addShipList` is a display widget; multi-select
  (the core of a recovery picker) likely has to be hand-built with a
  `CustomUIPanelPlugin` handling mouse input. That is a substantial build, and
  it must be wired into the mid-dialog recovery step. Do not ship the 999999
  default until the UI is solved.
- The override copies a ~165-line vanilla method, so it is **version-fragile** —
  re-verify against `FleetEncounterContext` on every Starsector update.
- The **autoresolve** path is covered: `BattleAutoresolverPluginImpl.resolve()`
  never builds a recoverable-ships list, and the player-facing pursuit
  autoresolve (`resolvePlayerPursuit`) reuses the dialog's own `context`. The
  recoverable-ships list is only ever produced via `FleetInteractionDialogPluginImpl`,
  so overriding its `context` covers all player-facing recovery.
- Alternative worth considering: a load-time **bytecode transform** of just the
  `24` constant — more robust across versions, but more advanced.
- Do not re-introduce a `settings.json`-only plan; it cannot lift this cap.

When unsure how a hook is meant to be used, look at how established mods do it.
Good references: utility libraries like **LunaLib** (mod settings/config UI,
useful if this mod gains tunable options) and **MagicLib** (shared modding
helpers and examples). The official guide is the Starsector wiki
"Intro to Modding" page.

## Conventions

- **Never `git commit` or `git push` without the user's explicit go-ahead in
  the current turn.** Finish the work, summarize what changed, and ask. "Commit
  this" earlier in the session does not authorize later commits — each one needs
  its own confirmation.
- The mod requires compiled Java (the cap is code-side — see above). Keep that
  Java minimal and surgical: touch only the recovery dialog's selection limit,
  nothing else, to limit compatibility risk across game versions and mods.
- If options become configurable, prefer LunaLib for the settings UI rather
  than hand-rolling one; declare it as a dependency in `mod_info.json`.
- The mod's config keys live in `data/config/uncapped_recovery.json` and are
  read by `Config.java`. They are documented in the **Configuration** table in
  `README.md`. Whenever a config key is added, removed, renamed, or its
  behaviour changes, update that README table in the same change so the
  user-facing docs stay accurate.
- Don't commit build artifacts. `.gitignore` already excludes `*.class`,
  `*.jar`, `*.zip`, and logs. The game install itself is never committed.
- Target Starsector version: **0.98a-RC7** (confirmed by the project owner).
  Use this for `gameVersion` in `mod_info.json`. Recovery internals can shift
  between releases — re-verify the decompiled findings above when bumping it.

## Local environment notes

- Starsector install: `C:\Program Files (x86)\Fractal Softworks\Starsector`.
  API to compile against: `starsector-core\starfarer.api.jar`.
- **Never modify anything under the install directory without asking first.**
  Read game files freely for reference; the mod is developed in *this* repo and
  copied/symlinked into the install's `mods\` folder only to test.
- The game ships only a JRE (`Starsector\jre\bin`, Java 17, no compiler).
  Build tooling installed on this machine:
  - **JDK 17** — Temurin 17.0.19 at
    `C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot` (`JAVA_HOME` and
    `PATH` set machine-wide; needs a fresh shell to be visible).
  - **CFR decompiler** — `tools\cfr-0.152.jar` in this repo. Run e.g.
    `java -jar tools\cfr-0.152.jar <class-or-jar> [--outputdir <dir>]`.
    `tools\` is untracked (`.gitignore` excludes `*.jar`); re-download CFR on a
    fresh clone.

## Things Claude cannot do here

- Can't run or test the mod — that requires a local Starsector install and
  launching the game. Surface manual test steps for the user instead.
- The `starfarer.api.jar` is part of the user's game install and is not in this
  repo. Ask for its path (or relevant decompiled sources) before reasoning about
  exact API signatures.
