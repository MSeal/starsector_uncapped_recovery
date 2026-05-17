# Starsector — Uncapped Recovery

A mod for [Starsector](https://fractalsoftworks.com/) that lifts the default cap
on the number of ships you can recover after a combat engagement.

In vanilla, the post-combat recovery dialog only lets you *select* a limited
number of ships (~20–30) from the priority-ordered, non–story-point list — even
when more ships are recoverable. Fleets built from many smaller hulls suffer
most: losses pile up faster than that fixed slot count can replace them. This
mod raises (or removes) the dialog's selection limit so small-ship fleet builds
are a viable strategy.

## Status

🛠️ **Built, pending playtest.** The mod is implemented and compiles into a jar.
It has not yet been verified in a running game.

## Design

After a battle, Starsector's `FleetEncounterContext` builds the recoverable-ship
list but stops at a hardcoded 24 per list (the normal list and the story-point
list are capped separately). This mod swaps in a subclass that reads the cap
from a setting instead, and registers a campaign plugin so the post-combat
dialog uses it. The cap is configurable in
[data/config/settings.json](data/config/settings.json) via
`uncappedRecovery_maxRecoverablePerType` (default: effectively unlimited). See
[CLAUDE.md](CLAUDE.md) for the full implementation detail.

## Installation (once released)

1. Download the release and unzip it into your Starsector `mods/` folder:
   `<Starsector install>/mods/`.
2. Launch Starsector, click **Mods**, and enable **Uncapped Recovery**.
3. Start or load a game.

## Development requirements

To build this mod from source you need:

| Requirement | Version / notes |
| --- | --- |
| **Starsector** | A local install — provides `starfarer.api.jar` to compile against and is required to test. |
| **JDK** | **JDK 17.** The game bundles a Java 17 JRE (`Starsector/jre/`), and mod code runs on that runtime — match it. The bundled JRE has no compiler, so a full JDK must be installed separately. |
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

Run [test.ps1](test.ps1) to compile and execute the unit tests (the pagination
and selection logic in `RecoveryPaging`, plus the reflection-guard behaviour):

```powershell
.\test.ps1
```

## Contributing

See [CLAUDE.md](CLAUDE.md) for the mod folder structure and the implementation
detail. New to Starsector modding? Start with the official
[Intro to Modding](https://starsector.fandom.com/wiki/Intro_to_Modding) guide.

## Compatibility

Targets **Starsector 0.98a-RC7**. Recovery internals can change between game
releases, so other versions may need an update.

## License

[MIT](LICENSE) © 2026 Matthew Seal
