# Approach notes

Design record for how Uncapped Recovery lifts the post-battle recoverable-ship
limit. See [CLAUDE.md](../CLAUDE.md) for the decompiled-code findings this builds
on.

## The problem, in two layers

1. **The data cap.** `FleetEncounterContext.getRecoverableShips(...)` hardcodes a
   local `maxRecoverablePerType = 24`, capping both the normal and the
   story-point recoverable lists. Lifting this is easy — override the method
   (already done in `UncappedFleetEncounterContext`).
2. **The UI cap.** The recovery dialog `FleetMemberRecoveryDialog` lays ships out
   in a **fixed 2-row grid**, columns = `max(8, ships/2)`, and `sizeToInner(w,h)`
   sizes the whole dialog to that content. So the dialog *widens without bound*
   and **does not scroll**. Vanilla's 24 → 12 columns → ~910px, which is exactly
   why 24 was chosen. Feed it more and the dialog (title, grid, buttons) runs
   off-screen. This layer is the hard part and the reason the data cap alone is
   not enough.

Confirmed: there is **no scrolling fleet-member picker anywhere in the game** —
`FleetMemberRecoveryDialog` is the only one, and the generic
`showFleetMemberPickerDialog` does not route to a scrolling alternative.

## Approaches considered

| Approach | Effort / risk | Result | Verdict |
| --- | --- | --- | --- |
| **Data-only `settings.json`** | Trivial | None | ✗ Rejected — the cap is code, not data. |
| **Subclass + huge cap, vanilla dialog** | Low | Breaks UI | ✗ Rejected — dialog overflows the screen. |
| **C — Safe bounded cap (~40)** | Trivial | Partial | Works, but ~40 is resolution-dependent and not a real uncap. |
| **B — Custom scrolling picker** | High | Best UX | Feasible (`CustomPanelAPI.createUIElement(w,h,true)` scrolls, `TooltipMakerAPI.addShipList` renders a grid) but `addShipList` is display-only — multi-select must be hand-built with a `CustomUIPanelPlugin`, then wired mid-dialog. Big build, real risk. |
| **A — Pagination** | Low–medium | Genuine uncap | ✓ **Selected.** Show the *unmodified* vanilla dialog in batches of ≤24. No custom UI, no bytecode editing. |

### Why pagination wins

- The vanilla dialog is reused pixel-perfect — no UI code, no obfuscated-class
  bytecode editing, low compatibility risk.
- It is a genuine uncap: any number of ships, just shown in batches.
- The recoverable list is already **priority-sorted**, so batch 1 is always the
  most-wanted ships — paging degrades gracefully.
- Integration is a *small* override, not a copy of a 600-line method (see below).

### Why not the custom picker (for now)

It is the best end-state UX (one scrolling list), but it is a substantial UI
build with genuine integration risk, and `addShipList` gives only rendering —
the selection behaviour, the core of a recovery picker, is hand-built. Left as a
possible future v0.2.

## Selected design — bidirectional pagination

### Mechanism

The recovery picker is launched from exactly one place:
`optionSelected(String, Object)`, `case OptionId.RECOVERY_SELECT` (the "Consider
ship recovery" option). Our dialog subclass intercepts just that option:

```java
@Override
public void optionSelected(String text, Object data) {
    if (data == OptionId.RECOVERY_SELECT) { pager.showMenu(); return; }
    if (data instanceof RecoveryAction) { pager.handle((RecoveryAction) data); return; }
    super.optionSelected(text, data);   // everything else stays vanilla
}
```

No large method is copied; everything non-recovery delegates to `super`.

### Flow

"Consider ship recovery" opens the **first page's picker straight away** (page 1
holds the highest-priority ships and is always worth seeing). Confirming or
cancelling that picker — and every page picker after it — drops the player onto
a navigation **menu** rendered in the interaction dialog's own text panel +
option list:

```
Ship recovery — page 2 of 4.   Selected so far: 17 ships (3 via story points).

  > Select ships on this page (8 currently selected)   -> opens vanilla picker
  > Next page (3 of 4)                                 -> page++, redraw menu
  > Previous page (1 of 4)                             -> page--, redraw menu
  > Finish — recover 17 ships                          -> commit + continue
  > Cancel — recover nothing                           -> recover nothing, continue
```

- **Bidirectional navigation** comes from the *Next page* / *Previous page*
  options — the player moves freely in both directions.
- *Select ships on this page* opens the stock `showFleetMemberRecoveryDialog`
  with only that page's ≤24-ship slice. On confirm, the page's ships are updated
  in the running selection; on cancel, the menu just redraws unchanged.
- *Finish* calls `FleetEncounterContext.recoverShips(...)` once with the union of
  all selections, then runs the vanilla post-recovery continuation.

### State (a `RecoveryPager` helper)

- Full normal + story recoverable lists (from the context, priority-sorted).
- `pageSize` — a UI-safe constant (24, the vanilla per-list fit).
- `currentPage`.
- `Set<FleetMemberAPI>` of selected ships, accumulated across all pages. Ships
  are unique and each belongs to one page, so reopening a page just rewrites
  that page's contribution to the set.

### Integration points (all verified accessible from a subclass)

- `optionSelected(String, Object)` — public, overridable.
- `OptionId` — `public` nested enum, so `OptionId.RECOVERY_SELECT` is referenceable.
- `dialog`, `textPanel`, `options`, `context`, `playerFleet`, `otherFleet`,
  `membersInOrderPreEncounter` — all `protected`.
- `winningPath()`, `goToEncounterEndPath()`, `showFleetInfo()`,
  `restoreOrigCaptains()` — all `protected` (the post-recovery continuation).
- `OptionPanelAPI.addOption(text, dataObject, ...)` accepts an arbitrary data
  object, so custom nav options carry our own `RecoveryAction` values.
- Recoverable lists are read from our `UncappedFleetEncounterContext` via added
  getters — the dialog's own `recoverableShips`/`storyRecoverableShips` fields
  are `private`.
- `FleetEncounterContext.recoverShips(...)` and `ListenerUtil.reportShipsRecovered(...)`
  are public static.

### Known limitations

- **Batched view.** The player picks per page, not from one list; cannot compare
  a page-1 ship against a page-3 ship side by side. Softened by priority sorting.
- `pageSize` must stay UI-safe (≤ ~24); it is not the same knob as the
  `uncappedRecovery_maxRecoverablePerType` total cap.

### Restoring a page's prior picks (the "pre-highlight" problem — solved)

The vanilla picker always opens with nothing selected and exposes no
"initially selected" input, so revisiting a page would lose its earlier picks
visually. Solved by **replaying clicks**: `RecoveryDialogReflector` locates the
live `FleetMemberRecoveryDialog` instance (object-graph scan from the
`InteractionDialogAPI`, matched by stable class name) and calls its public,
un-obfuscated `fleetMemberClicked(member, icon, null)` for each ship that was
previously selected on that page. The `null` third argument skips the
fleet-size / story-point warning popups — correct for restoring an
already-valid selection. It runs **synchronously**, right after
`showFleetMemberRecoveryDialog` returns (the dialog is built in its
constructor), and logs whether the dialog was found so a failure is
diagnosable from `starsector.log` rather than silent.

Caveats of this mechanism:
- **Reflection into obfuscated internals.** Every step is wrapped; any failure
  degrades silently to "no restore" — paged recovery still works. The
  graceful-degradation guards are unit-tested.
- Restoring many ships at once plays the per-click select sound for each — a
  brief sound burst. Minor; could be muted later.
- The object-graph scan is heuristic (depth/'`com.fs.starfarer`'-prefixed,
  budget-bounded); fragile across game versions, but contained.

### Edge cases

- **≤ one page of ships:** skip the menu entirely and behave exactly like
  vanilla (open the picker directly).
- `recoverShips(...)` is called once at *Finish*, never per page — avoids any
  repeat-invocation issues.
- The dialog's `private recoveredShips` list (read later by loot generation) is
  populated before `winningPath()` via reflection; failure is non-fatal.

### Story-point recovery — premature spend (Option A)

The vanilla `FleetMemberRecoveryDialog` spends story points on its **own**
Recover button (`actionPerformed`, gated on a non-empty story list having been
passed to it). Reused as a per-page picker, that means each page-confirm would
spend story points — prematurely, and again on every revisit. It also fires the
bonus-XP grant and the "exceptional efforts" campaign event early.

**Fix (Option A):** every page's ships — normal and story-point alike — are
handed to the picker in its *normal* slot, with an **empty story slot**. The
picker therefore never spends story points; it is a pure selection tool. The
normal/story lists are still sliced independently per page (`numPages =
max(pages(normal), pages(story), 1)`), and a page's two slices are concatenated
for the picker.

The mod then owns story-point handling, at Finish only:
- `RecoveryPaging` tracks which selected ships came from the story list
  (`getSelectedStoryList()`, `selectedStoryCount()`).
- The story-point **budget is enforced by the mod** (the picker no longer does):
  if more story-point recoveries are selected than the player has story points,
  the excess is trimmed in priority order and a message is shown.
- Story points are spent once, via `MutableCharacterStatsAPI.spendStoryPoints`,
  with bonus XP summed from `Misc.getBonusXPForRecovering` — mirroring what the
  vanilla dialog would have done.

Cost of Option A: inside the picker, story ships are not drawn in a separate
"Difficult recovery" section — they look like normal entries. The navigation
menu shows the story-point usage (`N via story points, M available`) instead.

### Implementation status

Implemented across:
- `RecoveryPaging` — pure, game-API-free pagination + selection bookkeeping.
- `UncappedFleetInteractionDialogPlugin` — the menu, the `optionSelected` /
  `optionMousedOver` intercepts, the synchronous preselect restore, and the
  Finish-time story-point spend.
- `RecoveryDialogReflector` — the guarded reflection bridge for preselect.
- `UncappedFleetEncounterContext` — `getComputedRecoverableShips()` getter.

Small recoveries (each list within one page) bypass the menu entirely and use
the untouched vanilla path. `RecoveryPaging` and the reflector guards are
covered by `test/ModTests` (run via `test.ps1`). The jar compiles and tests
pass; in-game runtime testing is still pending.
