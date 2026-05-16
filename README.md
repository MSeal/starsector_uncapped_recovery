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

🚧 **Early development.** The mod is being scaffolded; it is not yet playable.

## Design

The cap lives in the game's recovery dialog UI, not in a data file, so the mod
needs a small compiled Java component that raises the dialog's selection limit
at runtime. See [CLAUDE.md](CLAUDE.md) for the implementation plan.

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

## Building / contributing

See [CLAUDE.md](CLAUDE.md) for the mod folder structure and the implementation
plan. New to Starsector modding? Start with the official
[Intro to Modding](https://starsector.fandom.com/wiki/Intro_to_Modding) guide.

## Compatibility

Targets a specific Starsector version — see `gameVersion` in `mod_info.json`
once it exists. Recovery internals can change between game releases.

## License

[MIT](LICENSE) © 2026 Matthew Seal
