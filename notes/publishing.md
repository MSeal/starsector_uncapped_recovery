# Publishing checklist — Starsector forum release

Tracks everything needed to publish **Uncapped Recovery** as a release thread on
the Fractal Softworks forum (Mods board). Nothing here is posted automatically —
a forum mod release is just a regular thread with a download link; moderators
later add the mod to the [Mod Index](https://fractalsoftworks.com/forum/index.php?topic=177.0).

Status: **released.** v1.0.0 is live at
https://fractalsoftworks.com/forum/index.php?topic=35744 with the zip attached
to the [GitHub v1.0.0 release](https://github.com/MSeal/starsector_uncapped_recovery/releases/tag/v1.0.0).
`modThreadId` in `uncapped_recovery.version` now points at the real thread id,
so Version Checker polling works end-to-end.

## Target release

- **Version:** `1.0.0` (first public release).
- **Game version:** `0.98a-RC7` — re-confirm against the latest RC at post time.
- **Modding board (post here):** https://fractalsoftworks.com/forum/index.php?board=3.0
- **Mod Index (curated, read-only — request inclusion after posting):**
  https://fractalsoftworks.com/forum/index.php?topic=177.0
- **Thread title convention:** `[0.98a] Uncapped Recovery v1.0.0`
  (the bracketed game-version tag at the front is how players filter mods).

## Tasks

### Pre-release blockers
- [x] **`data/campaign/rules.csv` scoring is correct.** Condition default
      score is *1*, not 0 (see `notes/blockers.md`), so the original
      `score:1` plan tied with vanilla. Now: Dweller rules use `score:2`
      (clean win, no competitor); the station rule uses `score:2` on the
      option plus `$global.uncappedRecovery_active` as a second condition
      (default 1) for a sum of 3 — cleanly beats vanilla (1) AND
      Nexerelin's `nex_marketHostileEngageSel` (2) when active. The
      `$global.uncappedRecovery_active` flag is set by
      `UncappedRecoveryModPlugin.publishActiveFlag` based on a Nex-compat
      probe at startup; when the probe fails (e.g. a future Nexerelin
      update breaks `UncappedNexMarketCMD`'s link) the flag is `false`,
      the rule does not fire, and Nexerelin's behavior is preserved
      unbroken.
- [x] **Nexerelin compatibility: in-mod router with graceful degradation.**
      `UncappedMarketCMD` is a router that delegates to
      `UncappedNexMarketCMD extends Nex_MarketCMD` when Nex is installed
      (preserving response-fleet handling) and uses its own vanilla-derived
      `engage()` otherwise. Java's lazy class loading keeps
      `UncappedNexMarketCMD` out of the resolution path for non-Nex players
      — no separate compat addon needed. Test coverage: 11 tests in
      `test/uncappedrecovery/ModTests.java` covering every conditional path
      (router x3, DefaultNexCompat x5, probe outcomes x3).

### mod_info.json
- [x] Fix the stale `description` — pointed to `data/config/settings.json`;
      now points to `data/config/uncapped_recovery.json`.
- [x] Bump `version` to the object form `{"major":1,"minor":0,"patch":0}`
      (required for Version Checker; replaced the `"0.1.0"` string).
- [x] `gameVersion` set to `0.98a-RC7` — re-confirm this is still the latest
      RC at the moment the forum thread is posted; bump if not.
- [x] `id` is `uncapped_recovery` and will stay that way — never change it
      after release or it breaks players' saves.

### Version Checker support
Lets players get in-game update notifications. See
https://starsector.wiki.gg/wiki/Version_Checker
- [x] Added `uncapped_recovery.version` at repo root — mod name, `modVersion`
      object, `starsectorVersion` object, `masterVersionFile` pointing at
      `raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/uncapped_recovery.version`,
      and `modThreadId: 0` as a placeholder. **Important:** the file must be
      strict JSON — no `//` comments. Starsector's core `loadJSON` accepts
      them, but LunaLib's Version Checker uses a stricter parser and crashes
      the game at load with a `JSONException` if it finds any (learned the
      hard way — the crash trace is at `VCModPlugin.onApplicationLoad`).
- [x] Added `data/config/version/version_files.csv` pointing at that file.
- [x] `masterVersionFile` URL resolves automatically as soon as the file is
      pushed to the `main` branch on GitHub — no separate hosting step.
- [x] `modThreadId` set to `35744` (from
      https://fractalsoftworks.com/forum/index.php?topic=35744). Committed,
      pushed, zip repackaged with the updated file, and re-uploaded to the
      v1.0.0 GitHub release. Version Checker polling works end-to-end.

### Packaging
- [x] Added a packaging target to `build.ps1`: run `build.ps1 -Package` to
      produce `dist/UncappedRecovery-<version>.zip` (builds the jar first).
- [x] Release zip top-level folder is `uncapped_recovery/`, containing
      `mod_info.json`, `data/`, `jars/UncappedRecovery.jar`, `LICENSE`.
      `changelog.txt` and the `.version` file are bundled automatically once
      they exist in the repo root.
- [x] Excludes `src/`, `build/`, `tools/`, `notes/`, `.git/`, `CLAUDE.md`,
      `build.ps1`, and the decompiled reference sources.

### License
- [x] `LICENSE` file present at repo root — **MIT** (see note below).

### Documentation
- [x] Added `changelog.txt` at repo root — bundled into the release zip
      automatically.
- [x] README covers install steps, the config-key table, and the
      compatibility notes. Forum-thread BBCode drafted in
      [forum-thread.md](forum-thread.md) with `{{PLACEHOLDER}}` markers for
      the image and download URLs.

### Forum thread assets
- [x] At least one screenshot — [docs/forum/mudskipper-capture.png](../docs/forum/mudskipper-capture.png)
      shows the 1 Paragon + 50 Mudskippers recovery scene generated by the
      (now-removed) screenshot harness. Enough on its own for a small
      utility mod.
- [ ] **(Optional) banner image** (~600-900px wide) — a convention for
      big content mods (factions, overhauls). Small utility mods on the
      Mods board routinely skip it; adds visual polish but not required.
      If made, drop into [docs/forum/](../docs/forum/) alongside the
      screenshot.
- [x] Release zip hosted at the
      [v1.0.0 GitHub release](https://github.com/MSeal/starsector_uncapped_recovery/releases/tag/v1.0.0).
- [x] Images in `docs/forum/` are hot-linkable via
      `raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/<file>`
      — no imgur account needed. Fractal's forum accepts that origin in
      `[img]` tags.

### Posting
- [x] Thread posted:
      https://fractalsoftworks.com/forum/index.php?topic=35744
- [x] `modThreadId` filled, `.version` pushed to `main` (so the
      `masterVersionFile` URL serves the updated content), zip repackaged
      and re-uploaded to the v1.0.0 GitHub release.

## Lessons learned — next-release notes

The forum-post plumbing turned up a few gotchas worth remembering for the
next release cycle:

- **`.version` files must be strict JSON.** LunaLib's Version Checker
  uses a stricter parser than Starsector's core `loadJSON` and crashes
  the game at load with a `JSONException` if there are `//` comments.
  Keep this file comment-free; put explanatory notes in surrounding docs.
- **Windows `Compress-Archive` is flaky.** It silently produces a
  partial or missing zip when it hits a file lock (AV on-access scan of
  the freshly-copied jar was the trigger here). `build.ps1` uses
  `System.IO.Compression.ZipFile.CreateFromDirectory` instead.
- **Explorer drag-and-drop follows symlinks.** Moving `mods/uncapped_recovery`
  (a symlink to the repo) via Explorer will move the *target* directory,
  not the symlink. Use `Move-Item` from PowerShell for reparse points.
- **Fractal's forum rejects some non-ASCII characters.** SMF's anti-spam
  layer refused submits with `—` (em-dash) and `≤` in the body -
  the error was a generic "Please try again" with no specific reason.
  Preview passed; submit failed. Sticking to ASCII bypasses this
  entirely.
- **Forum board layout:** Board 8 is the read-only Mod Index; releases
  are posted in board 3 (Modding). The Mod Index is
  https://fractalsoftworks.com/forum/index.php?topic=177.0 and moderators
  add releases to it after they exist.
- **Post-release update flow:** bump the `modVersion` in
  `uncapped_recovery.version`, commit, push, `build.ps1 -Package`,
  create a new GitHub release with the fresh zip. Players' Version
  Checker polls `masterVersionFile` on `main`, sees the newer version,
  notifies them in-game.

## License note

For a **code mod** (this ships compiled Java), a permissive software license is
the right category. Creative Commons is **not** suitable — Creative Commons
itself recommends against using CC licenses for software, since they don't
address source/object distinction or patent grants.

That leaves **MIT** vs **BSD-3-Clause**:

- **MIT** — shortest, most widely recognised, permissive. Just attribution.
- **BSD-3-Clause** — same permissions as MIT plus a non-endorsement clause
  (others can't use the author's name to promote derivatives).

Both are fine. **Recommendation: MIT** — it's the simplest, the most common
choice for small mods, and the non-endorsement clause of BSD-3 adds little for a
hobby mod. Pick BSD-3-Clause only if the no-endorsement wording is specifically
wanted.
