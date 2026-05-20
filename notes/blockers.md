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

## Stale assumption corrected: ongoing-repair supply cost

Earlier work assumed the fleet's ongoing repair/recovery supply cost was only on
the obfuscated fleet-data impl (`getTotalRepairAndRecoverySupplyCostIgnoringLR()`)
and deferred the header line. It is in fact public:
`CampaignFleetAPI.getLogistics().getTotalRepairAndRecoverySupplyCost()`. The
"needed for ongoing repairs" line and the combined bar total now use it — a
reminder to check the public `FleetLogisticsAPI` before assuming an internal.
