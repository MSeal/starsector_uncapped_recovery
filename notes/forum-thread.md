# Forum thread body — draft

Ready-to-paste BBCode for the initial forum post at
https://fractalsoftworks.com/forum/index.php?board=8.0

**Thread title** (put in the "Subject" field, not the body):

```
[0.98a] Uncapped Recovery v1.0.0
```

**Placeholders** that must be filled in before posting:

- `{{DOWNLOAD_URL}}` — release zip URL (GitHub release / Dropbox / MediaFire)
- `{{SOURCE_URL}}`   — repo URL: `https://github.com/MSeal/starsector_uncapped_recovery`

**Optional** — the block for these is commented out in the BBCode below;
uncomment / fill in if you decide to add them:

- `{{BANNER_URL}}`  — a banner image at the top. Small utility mods on the
  Mods board routinely skip this; it's a convention for the big content
  mods (factions, overhauls). Not needed here unless you want the polish.
- `{{SHOT_2_URL}}`  — a second screenshot. `mudskipper-capture.png` alone
  covers the "look how many ships" pitch; a station-fight recovery shot
  would land the Nex-compat point too.

**Image hosting shortcut:** anything committed to `docs/forum/` in this
repo is hot-linkable directly from the forum post via its GitHub raw URL —
`https://raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/<file>` —
no imgur account needed. Fractal's forum accepts `raw.githubusercontent.com`
in `[img]` tags. Currently in `docs/forum/`:

- `mudskipper-capture.png` — the 1 Paragon + 50 Mudskippers recovery scene;
  already wired into the first screenshot slot below.

The current Starsector version tag `[0.98a]` in the title is what players
filter on — re-check it against the latest RC before posting.

---

## Body (BBCode, paste-ready once placeholders are filled)

```bbcode
[size=14pt][b]Uncapped Recovery[/b][/size] lifts the vanilla cap on how many
ships you can select from the post-battle recovery dialog, so fleets built from
many small hulls are actually sustainable.

[hr]

[size=12pt][b]What it does[/b][/size]

In vanilla, when a battle leaves a large recoverable list, the post-combat
dialog only lets you pick from the first ~24 ships. Fleets built from many
small hulls suffer most: losses pile up faster than that fixed slot count can
replace them, so lots of recoverable ships just get discarded.

This mod:
[list]
[li]Removes the per-list cap so every recoverable ship the game generated is
selectable (normal and story-point lists governed by a single configurable max).[/li]
[li]Replaces the fixed-width vanilla recovery grid with a [b]scrolling
selector[/b] that handles any number of ships.[/li]
[li]Shows each hull's design type on its cell, highlights your own recoverable
ships against enemy ones, and (optionally) shows the assigned captain on your
own ships.[/li]
[/list]

[size=12pt][b]Screenshot[/b][/size]

[center]
[img]https://raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/mudskipper-capture.png[/img]
[/center]

[size=12pt][b]Coverage[/b][/size]

Uses the mod's selector:
[list]
[li]Normal fleet-vs-fleet battles.[/li]
[li]Station and pirate-base fights (with or without Nexerelin).[/li]
[li]Dweller fights.[/li]
[li]Remnant and Threat encounters, and the Ziggurat quest fight.[/li]
[/list]

Stays on the vanilla dialog:
[list]
[li]Defended salvage sites (derelicts, probes, caches, hypershunts with a
guarding force).[/li]
[li]Special bounties and modded combat encounters that use their own scripted
dialogs.[/li]
[/list]

[size=12pt][b]Compatibility[/b][/size]

[list]
[li]Targets [b]Starsector 0.98a-RC7[/b]. Recovery internals can shift between
game releases, so other versions may need an update.[/li]
[li][b]Nexerelin-aware:[/b] preserves Nex's station-fight response-fleet
handling when Nexerelin is installed. Detected automatically at load — no
separate compat addon needed. If a future Nex release breaks the compat class,
the mod defers to Nex's own station-engage rule, so your Nex install is never
broken (at the cost of the uncapped selector for station fights until this mod
is rebuilt against the new Nex).[/li]
[li]Should be save-compatible to add and remove: no persistent state
introduced. Never change the mod id if this is ever forked.[/li]
[/list]

[size=12pt][b]Configuration[/b][/size]

All options live in [b]data/config/uncapped_recovery.json[/b]:

[code]
maxRecoverablePerType  (default 999999)   Per-list cap; vanilla's hidden value
                                          is 24. Values <= 0 use the default.
cellDesignType         (default true)     Show each hull's design type
                                          on its cell (e.g. "Hegemony",
                                          "Low Tech").
showOwnCaptains        (default true)     Show the assigned captain on your
                                          own recoverable ships. Enemy ships
                                          never show a captain.
[/code]

Edit and reload (or restart) to apply changes.

[size=12pt][b]Download[/b][/size]

[center][b][url={{DOWNLOAD_URL}}]Uncapped Recovery v1.0.0[/url][/b] (for Starsector 0.98a-RC7)[/center]

Source: [url={{SOURCE_URL}}]github.com/MSeal/starsector_uncapped_recovery[/url] — MIT.

[size=12pt][b]Changelog[/b][/size]

[b]v1.0.0[/b] — Initial public release.
[list]
[li]Lifts the vanilla 24-ship per-list recovery cap.[/li]
[li]Custom scrolling recovery selector.[/li]
[li]Nexerelin-aware station-fight routing with graceful fallback.[/li]
[li]Dweller-fight support.[/li]
[/list]
```

---

## Forum-post checklist (what to actually click)

1. Fill in the four placeholders above (banner, two screenshots, download).
2. Go to https://fractalsoftworks.com/forum/index.php?board=8.0 → "New Topic".
3. Subject: `[0.98a] Uncapped Recovery v1.0.0` (bracketed game-version tag is
   how players filter the board).
4. Body: paste the filled-in BBCode block above.
5. Post. Then note the numeric thread id from the URL — it goes into
   `uncapped_recovery.version` as `modThreadId`, and both this file and the
   hosted `masterVersionFile` need re-uploading with the real id.
6. Optionally submit the thread to the Mod Index maintainers so it shows up
   on https://fractalsoftworks.com/forum/index.php?topic=177.0 .
