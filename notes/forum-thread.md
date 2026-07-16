# Forum thread body - ready to paste

BBCode for the initial forum post at
https://fractalsoftworks.com/forum/index.php?board=3.0

(Board 8 is the curated, read-only Mod Index - you post the release in
Board 3 ("Modding"), then optionally request inclusion in the index
afterwards. See
https://fractalsoftworks.com/forum/index.php?topic=177.0 for the index
inclusion process.)

**Thread title** (put in the "Subject" field, not the body):

```
[0.98a] Uncapped Recovery v1.0.0
```

**All URLs below are already filled in for v1.0.0** - download points at the
GitHub release, source at the repo, screenshot at the raw GitHub URL for
`docs/forum/mudskipper-capture.png`. The body block is paste-ready as-is;
re-verify only that the `[0.98a]` tag in the title still matches the latest
game RC before posting.

**Optional additions** - not in the body below; drop into place if you
decide to add them later:

- **Banner image** at the top. Small utility mods on the Mods board
  routinely skip this; it's a convention for the big content mods
  (factions, overhauls).
- **Second screenshot.** The mudskipper scene covers the "look how many
  ships" pitch on its own; a station-fight recovery shot would land the
  Nex-compat point too.

**Image hosting shortcut:** anything committed to `docs/forum/` in this
repo is hot-linkable directly from the forum post via its GitHub raw URL —
`https://raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/<file>` —
no imgur account needed. Fractal's forum accepts `raw.githubusercontent.com`
in `[img]` tags.

---

## Body (BBCode, paste-ready)

```bbcode
[center][size=14pt][b]Uncapped Recovery[/b][/size][/center]

Do you ever want to fire your recovery crew for leaving half of your frigates behind as scrap metal? Scared of running that mudskipper fleet because you can only send half of them to their ultimate fate safely? Are your dreams of 500 frigate fleets ruined by UI limitations?

Worry no more, with Uncapped Recovery!

The Uncapped Recovery mode lifts the vanilla cap on how many ships you can select from the post-battle recovery dialog, so fleets built from many small hulls are actually sustainable.

[hr]

[size=12pt][b]What it does[/b][/size]

In vanilla, when a battle leaves a large recoverable list, the post-combat dialog only lets you pick from the first ~24 ships. Fleets built from many small hulls suffer most: losses pile up faster than that fixed slot count can replace them, so lots of recoverable ships just get discarded.

This mod:
[list]
[*]Removes the per-list cap so every recoverable ship the game generated is selectable (normal and story-point lists governed by a single configurable max).
[*]Replaces the fixed-width vanilla recovery grid with a [b]scrolling selector[/b] that handles any number of ships.
[*]Shows each hull's design type on its cell, highlights your own recoverable ships against enemy ones, and (optionally) shows the assigned captain on your own ships.[/list]

[size=12pt][b]Screenshot[/b][/size]

[center]
[img]https://raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/mudskipper-capture.png[/img]
[/center]

[size=12pt][b]Coverage[/b][/size]

Uses the mod's selector:
[list]
[*]Normal fleet-vs-fleet battles.
[*]Station and pirate-base fights (with or without Nexerelin).
[*]Dweller fights.
[*]Remnant and Threat encounters, and the Ziggurat quest fight.[/list]

Stays on the vanilla dialog:
[list]
[*]Defended salvage sites (derelicts, probes, caches, hypershunts with a guarding force).
[*]Special bounties and modded combat encounters that use their own scripted dialogs.[/list]

[size=12pt][b]Compatibility[/b][/size]

[list]
[*]Targets [b]Starsector 0.98a-RC7[/b]. Recovery internals can shift between game releases, so other versions may need an update.
[*][b]Nexerelin-aware:[/b] preserves Nex's station-fight response-fleet handling when Nexerelin is installed. Detected automatically at load - no separate compat addon needed. If a future Nex release breaks the compat class, the mod defers to Nex's own station-engage rule, so your Nex install is never broken (at the cost of the uncapped selector for station fights until this mod is rebuilt against the new Nex).
[*]Should be save-compatible to add and remove: no persistent state introduced. Never change the mod id if this is ever forked.[/list]

[size=12pt][b]Configuration[/b][/size]

All options live in [b]data/config/uncapped_recovery.json[/b]:

[list]
[*][b]maxRecoverablePerType[/b] (default [b]999999[/b]) - per-list cap on recoverable ships. Vanilla's hidden value is 24; values <= 0 fall back to the default.
[*][b]cellDesignType[/b] (default [b]true[/b]) - show each hull's design type at the bottom of its cell (e.g. "Hegemony", "Low Tech"). Set false to hide.
[*][b]showOwnCaptains[/b] (default [b]true[/b]) - show the assigned captain on your own recoverable ships. Enemy ships never show a captain regardless.
[/list]

Edit and reload (or restart) to apply changes.

[size=12pt][b]Download[/b][/size]

[center][b][url=https://github.com/MSeal/starsector_uncapped_recovery/releases/download/v1.0.0/UncappedRecovery-1.0.0.zip]Uncapped Recovery v1.0.0[/url][/b] (for Starsector 0.98a-RC7)[/center]

[size=12pt][b]Changelog[/b][/size]

[b]v1.0.0[/b] - Initial public release.
[list]
[*]Lifts the vanilla 24-ship per-list recovery cap.
[*]Custom scrolling recovery selector.
[*]Nexerelin-aware station-fight routing with graceful fallback.
[*]Dweller-fight support.[/list]
```

---

## Forum-post checklist (what to actually click)

1. Go to https://fractalsoftworks.com/forum/index.php?board=3.0 → "New Topic".
2. Subject: `[0.98a] Uncapped Recovery v1.0.0` (bracketed game-version tag is
   how players filter the board).
3. Body: paste the BBCode block above verbatim.
4. Post. Then note the numeric thread id from the URL (the digits in
   `?topic=<id>.0`) - it goes into `uncapped_recovery.version` as
   `modThreadId`, and the updated file needs pushing to `main` and the zip
   re-uploaded to the GitHub release so Version Checker can pick it up.
5. Optionally submit the thread to the Mod Index maintainers so it shows up
   on https://fractalsoftworks.com/forum/index.php?topic=177.0 .
