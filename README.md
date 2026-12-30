# Starsector — Uncapped Recovery

A mod for [Starsector](https://fractalsoftworks.com/) that lifts the default cap
on the number of ships you can recover after a combat engagement.

In vanilla, the post-combat recovery dialog only lets you *select* a limited
number of ships (~20–30) from the priority-ordered, non–story-point list — even
when more ships are recoverable. Fleets built from many smaller hulls suffer
most: losses pile up faster than that fixed slot count can replace them. This
mod raises (or removes) the dialog's selection limit so small-ship fleet builds
are a viable strategy.

> **Starsector 0.98a only.** From **0.98.5a** on, the game itself makes the
> recovery cap a `settings.json` value, so this mod is not needed (and is not
> updated) for 0.98.5a or later. To lift the cap there, raise
> `maxRecoverableShipsNormalOrStory` (vanilla default `24`, applied to each of
> the two lists) from any mod's `data/config/settings.json`:
>
> ```json
> { "maxRecoverableShipsNormalOrStory": 200 }
> ```
>
> The 0.98.5a recovery dialog also stops widening at 14 columns, so a long
> list no longer pushes it off screen. See
> [Starsector 0.98.5a and later](#starsector-0985a-and-later) below.

## Status

**v1.0.0 released.** Downloads and discussion at the
[Fractal Softworks forum thread](https://fractalsoftworks.com/forum/index.php?topic=35744).

![Recovery selector — 1 Paragon + 50 Mudskippers](docs/forum/mudskipper-capture.png)

## Design

After a battle, Starsector's `FleetEncounterContext` builds the recoverable-ship
list but stops at a hardcoded 24 per list (the normal list and the story-point
list are capped separately). This mod swaps in a subclass that reads the cap
from a setting instead, and registers a campaign plugin so the post-combat
recovery routes through a custom scrolling selector that handles any number of
ships. The cap and selector options are configurable in
[data/config/uncapped_recovery.json](data/config/uncapped_recovery.json) — see
[Configuration](#configuration) below. See [CLAUDE.md](CLAUDE.md) for the full
implementation detail.

## Installation (once released)

1. Download the release and unzip it into your Starsector `mods/` folder:
   `<Starsector install>/mods/`.
2. Launch Starsector, click **Mods**, and enable **Uncapped Recovery**.
3. Start or load a game.

## Configuration

All options live in
[data/config/uncapped_recovery.json](data/config/uncapped_recovery.json). The
file is read on game load; edit it and reload (or restart) to apply changes.

| Key | Default | What it does |
| --- | --- | --- |
| `maxRecoverablePerType` | `999999` | The maximum number of ships allowed in each recoverable list. The normal list and the story-point list are limited separately, so this is a per-list cap. Vanilla's hidden limit is 24; the default here is effectively unlimited. A value of 0 or less is treated as the default. |
| `cellDesignType` | `true` | `true` shows each hull's design-type caption (e.g. `Hegemony`, `Low Tech`) along the bottom of its cell in the selector. `false` hides it. |
| `showOwnCaptains` | `true` | `true` shows the assigned captain on the recovery cell of one of *your own* recoverable ships. `false` hides it. Enemy ships never show a captain regardless. |

Any key may be omitted — each falls back to the default above. There is also a
development-only `debugSelector` key (default `false`); it is for mod
development, has no use during normal play, and is stripped from release builds.

## Known limitations

Most fight types route through the mod's uncapped recovery dialog, but a few
specific cases stay on the vanilla 2-row dialog (and the vanilla 24-ship cap):

- **Defended salvage sites** (derelicts, probes, caches, hypershunts with a
  guarding force). The interception point copies large vanilla
  loot-generation logic and would override many `rules.csv` rows; left out
  as a deliberate trade-off.
- **Special bounties and modded combat encounters** — these run through
  their own scripted interaction dialogs outside the vanilla API, so there
  is nothing fixed to hook.
- **Station / pirate-base fights on a Nexerelin install where this mod's
  Nex-compat class fails its startup probe** (e.g. a Nexerelin release
  changed `Nex_MarketCMD` in a way that breaks the subclass). When this
  happens the mod automatically defers to Nex's own `nex_marketHostileEngageSel`
  so Nexerelin's behavior is preserved unbroken — at the cost of the
  uncapped recovery on station fights until the mod is rebuilt against the
  new Nexerelin. Logged at WARN. Without Nexerelin, and on Nexerelin
  installs where the probe passes, station fights use the mod's selector
  normally (and Nexerelin's response-fleet handling is preserved).

Normal fleet-vs-fleet battles, station / pirate-base fights (including with
Nexerelin when the compat probe passes), Dweller fights, Remnant and Threat
encounters, and the Ziggurat quest fight all use the mod's selector with the
cap lifted.

## Development requirements

To build this mod from source you need:

| Requirement | Version / notes |
| --- | --- |
| **Starsector** | A local install — provides `starfarer.api.jar` to compile against and is required to test. |
| **JDK** | **JDK 17.** The game bundles a Java 17 JRE (`Starsector/jre/`), and mod code runs on that runtime — match it. The bundled JRE has no compiler, so a full JDK must be installed separately. |
| **Nexerelin** | Auto-downloaded by `build.ps1` from GitHub releases into `.cache/nex/` (pinned + SHA-256 verified) for the Nex-compat class to compile. No local Nex install required. The mod itself does NOT require Nex at runtime. |
| **Java decompiler** *(optional)* | [CFR](https://www.benf.org/other/cfr/), [Vineflower](https://github.com/Vineflower/vineflower), or Fernflower — for inspecting the obfuscated recovery dialog. |
| **Archive tool** | To package the mod folder into a release `.zip`. |

> **Check your install's Java version** rather than assuming — older Starsector
> releases shipped Java 7. Run `Starsector/jre/bin/java -version` and use a
> matching JDK.

An IDE such as IntelliJ IDEA is recommended: create a project, add
`starsector-core/starfarer.api.jar` as a library, and set the language level to
match the JDK above.

## Building

Run [build.ps1](build.ps1) — it compiles `src/` against the Starsector API and
packages `jars/UncappedRecovery.jar`:

```powershell
.\build.ps1
```

Edit the `$jdk` and `$starsector` paths at the top of the script if your
install locations differ.

Pass `-Package` to also build a forum-ready release zip under `dist/`:

```powershell
.\build.ps1 -Package
```

## Contributing

See [CLAUDE.md](CLAUDE.md) for the mod folder structure and the implementation
detail. New to Starsector modding? Start with the official
[Intro to Modding](https://starsector.fandom.com/wiki/Intro_to_Modding) guide.

## Compatibility

Targets **Starsector 0.98a-RC7**. Do not install it on 0.98.5a or later: it is
built against 0.98a, its recovery step calls a game method 0.98.5a removed, and
its cap override is a copy of the 0.98a recovery code that would replace the
newer rules.

## Starsector 0.98.5a and later

0.98.5a changed both halves of the problem this mod solved:

- **The cap is a setting.** `FleetEncounterContext.getRecoverableShips` now reads
  `maxRecoverableShipsNormalOrStory` from `settings.json` instead of a hardcoded
  `24`. A one-line `settings.json` override lifts it; no Java is needed.
- **The dialog no longer runs off screen.** Its grid stops at 14 columns instead
  of widening by one column per two ships, and each list is built on the game's
  scrolling list widget (read from the decompiled dialog, not yet seen in play).

Checked on 0.98.5a-RC9 with the cap set to `200`: the vanilla roll produced 86
standard and 64 story-point recoveries from 150 disabled ships, well past 24 on
both lists. That test did not get far enough to judge how the vanilla dialog
handles a list that long in play.

## License

[MIT](LICENSE) © 2026 Matthew Seal
