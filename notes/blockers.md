# Blockers

Why the custom recovery selector (`RecoveryShipSelectorNative`) and its F1 ship
tooltip are built the way they are. Each entry is an API or environment
restriction that ruled out the obvious approach and forced the workaround that
is now in the code. See [CLAUDE.md](../CLAUDE.md) for the recovery-cap override
this builds on.

## Mod sandbox — no reflection, no file I/O

`java.lang.reflect.*` and direct file I/O are blocked for mod code.

- **Forced:** config is read from the mod's *own* JSON
  (`data/config/uncapped_recovery.json`) via `Global.getSettings().loadJSON` —
  the file read happens engine-side, so it is allowed. Mod-added keys in the
  shared `settings.json` are not reliably visible to `getInt`/`getBoolean`, so
  that route was out too. See `Config`.
- **Forced:** every interaction with an obfuscated internal is a *compile-time*
  call against a type on the classpath, never a reflective lookup. Anything not
  reachable that way simply cannot be used (see below).

## `CustomDialogDelegate` exposes only Confirm + Cancel

`InteractionDialogAPI.showCustomDialog` + `CustomDialogDelegate` give exactly two
dialog-level buttons (`getConfirmText`, `getCancelText`). There is no API to add
a third button to that row.

- **Forced:** the **All / None** controls cannot sit on the dialog's
  Recover/Cancel row. They are a separate footer panel placed bottom-right,
  inside the custom content, as close to that row as the API allows.

## `addShipList` is a display widget, not a picker

`TooltipMakerAPI.addShipList(cols, rows, iconSize, color, members, pad)` renders
genuine vanilla ship icons (with d-mod pips), which is why it is used — but:

- **It is display-only.** No selection, no click callback. **Forced:** a
  transparent `ClickCatcher` `CustomUIPanelPlugin` is layered over every cell to
  own the click-to-select.
- **It hardcodes `setUseBasicTooltip(true)`**, so its built-in tooltip is the
  non-expandable basic kind — no F1. **Forced:** the expandable ship tooltip is a
  hand-built `TooltipMakerAPI.TooltipCreator` attached with `addTooltipTo`,
  rather than reusing the widget's own tooltip.
- **It draws its own hover highlight** on the icon. This is *used* — the
  `ClickCatcher` leaves mouse-move events unconsumed so the widget renders its
  native ship-icon hover. Drawing a custom hover instead was tried and abandoned:
  a re-rendered hull sprite cannot be scale-matched to the widget's own icon
  sizing (`addShipList` keeps ships at relative sizes, not fit-to-box), and a
  cell-box fill or frame reads as highlighting the cell, not the ship.
- **It carries the standard list indent.** Anything added into a
  `TooltipMakerAPI` (like `addCustom`) gets a ~5px x-align offset; on the icon it
  read as a left pad. **Forced:** `iconHolder.getPrev().getPosition().setXAlignOffset(0f)`
  to zero it.

## The vanilla ship-tooltip renderer is uncallable

`com.fs.starfarer.ui.impl.CargoTooltipFactory` builds the real ship tooltip, but
it is obfuscated and **all of its methods are named `super`** (and other Java
keywords). A keyword-named method cannot be written in Java source, so the class
cannot be called at all.

- **Forced:** the entire F1 expanded tooltip — title, design type,
  description + sprite, CR/hull bars, the Logistical/Combat stat grids, systems,
  mounts, armaments, hull mods — is rebuilt by hand from public getters
  (`ShipHullSpecAPI`, `MutableShipStatsAPI`, `FleetMemberAPI`, `Description`,
  …) instead of delegating to the game's own builder.

## The codex's per-stat colour table can't be decompiled

The F2 codex / `StandardTooltipV2` assigns a colour per stat, but those
assignments live in inner classes (`StandardTooltipV2$4`, etc.) that CFR cannot
decompile — again because of keyword-named members. The named colour palette
*itself* is readable (`settings.json` + the `com.fs.starfarer.D` constants
class), the per-stat mapping is not.

- **Forced:** stat value colours are matched **by hand** — palette RGBs pulled
  from `settings.json`/class `D`, then confirmed by the project owner sampling
  screenshots of the real codex. `valueColorFor` is that hand-built table.

## `TooltipMakerAPI` grid cells are single-colour

`addToGrid(col, row, label, value, Color)` colours a whole value cell with one
colour. There is no way to colour part of a grid value.

- **Forced:** the F1 stat grids do **not** use `beginGrid`/`addToGrid`. Each row
  is a small `CustomPanelAPI` with an independently-coloured label element and a
  value element, so the value can render as a yellow figure followed by a
  red/green `(delta)` in a different colour. See `twoColStatGrid` /
  `addStatRowCell`.

## Out of scope: salvage-event ship recovery

Salvage specials (derelicts, debris fields, distress wrecks) recover ships
through a *separate* path from combat: the `sal_checkSpecialFound` rule fires
`SalvageSpecialInteraction`, which builds a `ShipRecoverySpecial` whose
`optionSelected("recover")` calls `dialog.showFleetMemberRecoveryDialog(...)` —
the same vanilla non-scrolling 2-row grid. The mod's combat fix does not reach
it (that fix subclasses `FleetInteractionDialogPluginImpl`; salvage never uses
that class).

Routing salvage recovery through the custom selector was investigated and
**deliberately not done.** The only interception point is a `data/campaign/
rules.csv` override of `sal_checkSpecialFound` plus a chain of `ShipRecoverySpecial`
subclasses. Decision and rationale:

- Salvage specials realistically offer a handful of ships — never close to the
  24 cap, rarely even 12 — so the vanilla grid does not overflow there. The
  overflow problem the mod exists to solve is specific to combat recovery.
- Shipping a `rules.csv` override risks silent conflicts with any mod pack that
  touches the same salvage rules, for what would be a purely cosmetic
  consistency gain.

If a future case ever shows >~12 ships in a salvage event, revisit; until then
the vanilla salvage dialog is left untouched.

## Recovery coverage: which fight types are hooked

The mod's primary hook — `UncappedRecoveryCampaignPlugin.pickInteractionDialogPlugin`
— only fires for plain fleet-vs-fleet encounters. Several special fight types
construct `FleetInteractionDialogPluginImpl` *directly* inside a rule command,
bypassing `pickInteractionDialogPlugin` entirely. A full scan of the API found
every such path:

- **Normal fleet encounters** — hooked via `pickInteractionDialogPlugin`.
- **Stations / pirate bases** — `MarketCMD.engage()`; hooked via `UncappedMarketCMD`
  + a `rules.csv` row override.
- **Dweller fights** — `DwellerCMD.engageFleet()`; hooked via `UncappedDwellerCMD`
  + three `rules.csv` row overrides.
- **Remnant fleets, Threat fleets, the Ziggurat fight** — these use
  `*FIDConfigGen` / `*FIDConfig` classes that only *customise* the config the
  normal fleet-interaction dialog builds; they do not construct it themselves,
  so they ride the normal hook and are **covered automatically**.

**Deliberately NOT covered:**

- **`SalvageDefenderInteraction`** (defended salvage sites — derelicts, probes,
  caches, hypershunts with a guarding force). It builds the dialog in one large
  `execute()` with ~60 lines of inline AI-core / salvage-value loot generation,
  and is referenced by ~13 `rules.csv` rows. Hooking it would mean copying that
  volatile loot logic and overriding all ~13 rows — too much version-fragility
  and mod-conflict surface for the benefit. Left on vanilla recovery.
- **Special bounties and modded combat encounters** — these use their own
  interaction classes outside the vanilla API, so there is nothing fixed to
  hook. Out of scope.

The `UncappedMarketCMD` / `UncappedDwellerCMD` copies (and the Dweller
`rules.csv` flavor text) are **version-fragile** — re-verify against vanilla
`MarketCMD` / `DwellerCMD` and their rule rows on every Starsector update.

## Nexerelin compat: lazy class loading + startup probe

`Nex_MarketCMD` adds substantial customization to station engages (response-
fleet despawn, faction-war hooks). To preserve that *and* run the mod's
uncapped recovery, `UncappedMarketCMD` is a router that delegates to
`UncappedNexMarketCMD extends Nex_MarketCMD` when Nex is present, and uses
its own vanilla-derived `engage()` otherwise. Reflection is not used.

**How the optional dependency works without crashing for non-Nex users.** The
JVM resolves a class reference only when an opcode that uses the class
actually executes (the `new`, `invokevirtual`, etc., not at class-load /
verification time). The single line that touches `UncappedNexMarketCMD` is
isolated in `DefaultNexCompat.invokeNexDelegate`, behind an
`isModEnabled("nexerelin")` check. When Nex isn't installed the JVM never
runs that opcode, so `UncappedNexMarketCMD` (and its superclass
`Nex_MarketCMD`) is never resolved — no `NoClassDefFoundError`.

**Startup probe — defer to Nex when our compat goes stale.** Even with Nex
present, a future Nexerelin update could rename/restructure something the
subclass depends on, breaking link at runtime.
`UncappedRecoveryModPlugin.onGameLoad` runs a probe — instantiates
`UncappedNexMarketCMD` once inside `try/catch (Throwable)` — and publishes
`$global.uncappedRecovery_active`:

- Nex absent → flag `true`, rule fires the vanilla-derived path.
- Nex present + probe OK → flag `true`, rule fires the Nex-aware path.
- Nex present + probe **fails** → flag `false`, **our rule does not fire at
  all**. Nex's own `nex_marketHostileEngageSel` wins the picker and station
  fights get pure Nex behavior. The mod degrades silently and never breaks
  Nex's response-fleet logic from a stale compat copy.

`DefaultNexCompat.tryDelegate` still wraps the runtime delegate call in
try/catch as a last-line defense for the rare case where the probe succeeds
but a deeper method call throws later — that catch falls back to the
vanilla-derived path inside our router rather than throwing into the game.

**Binary-compat summary.** Nex internal changes (engage body, loot tweaks,
unreferenced classes) are safe. Nex API-surface changes that affect what
`UncappedNexMarketCMD` references at compile time → the probe trips at
startup, mod defers to Nex. No game crash in either case. The cost of the
single compile-time dependency on Nex's jar is paid by the mod author at
build time, not by end users at runtime.

The `test/uncappedrecovery/ModTests.java` harness covers every conditional
path in this design: the router's three branches (null / TRUE / FALSE from
the compat strategy), `DefaultNexCompat`'s five (Nex disabled, isModEnabled
throws, delegate returns TRUE / FALSE, delegate throws), and the probe's
three (Nex absent, probe OK, probe failed). Run via `test.ps1`.

## Rules.csv: condition default score is 1, not 0

Discovered while debugging why Dweller fights weren't routing through the
mod. Starsector's `Condition` class
(`com.fs.starfarer.campaign.rules.super`) declares its score field as
`private int … = 1;`. So a condition without an explicit `score:N` token
has score **1**, not 0. Two implications for mod rules:

- A mod rule with `score:1` does NOT beat vanilla (also score 1) — it
  *ties*, and the picker uses `WeightedRandomPicker`, so a "tied" mod
  rule wins only ~50% of the time. To cleanly beat vanilla a rule needs
  score >= 2; to cleanly lose, score <= 0.
- Adding a second condition is a clean way to score 2 without an
  explicit `score:N` (two conditions × default 1 = 2). Used by the
  station rule to gate on a Nex-presence memory flag — see the comment
  block at the top of `data/campaign/rules.csv`.

This is the kind of thing that only shows up under playtest: the symptom
was a Dweller fight that randomly used vanilla recovery despite our rule
being loaded and (apparently) higher-scored.

## Stale assumption corrected: ongoing-repair supply cost

Earlier work assumed the fleet's ongoing repair/recovery supply cost was only on
the obfuscated fleet-data impl (`getTotalRepairAndRecoverySupplyCostIgnoringLR()`)
and deferred the header line. It is in fact public:
`CampaignFleetAPI.getLogistics().getTotalRepairAndRecoverySupplyCost()`. The
"needed for ongoing repairs" line and the combined bar total now use it — a
reminder to check the public `FleetLogisticsAPI` before assuming an internal.
