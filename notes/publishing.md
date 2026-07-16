# Publishing checklist — Starsector forum release

Tracks everything needed to publish **Uncapped Recovery** as a release thread on
the Fractal Softworks forum (Mods board). Nothing here is posted automatically —
a forum mod release is just a regular thread with a download link; moderators
later add the mod to the [Mod Index](https://fractalsoftworks.com/forum/index.php?topic=177.0).

Status: **ready to package, ready to post.** All code work is done and
playtested; every technical artifact the mod itself needs is in place
(`mod_info.json`, `changelog.txt`, `uncapped_recovery.version`,
`data/config/version/version_files.csv`, release zip via `build.ps1 -Package`).
Only user-side actions remain: create the banner + screenshot, host the zip
and images somewhere Fractal's forum can reach, paste the drafted BBCode from
[forum-thread.md](forum-thread.md) into a new Mods-board thread, then loop
back to fill the real `modThreadId` into `uncapped_recovery.version`.

## Target release

- **Version:** `1.0.0` (first public release).
- **Game version:** `0.98a-RC7` — re-confirm against the latest RC at post time.
- **Mods board:** https://fractalsoftworks.com/forum/index.php?board=8.0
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
- [ ] **After the forum thread exists:** update `modThreadId` in
      `uncapped_recovery.version` to the numeric thread id (the digits in the
      `?topic=<id>.0` URL), commit and push, then re-run `build.ps1 -Package`
      and re-upload the release zip. That upload is what enables in-game update
      notifications for players who already installed v1.0.0.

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
- [ ] Host the release zip (Dropbox / Google Drive / GitHub releases /
      MediaFire — the forum does not host files).
- [x] Images in `docs/forum/` are hot-linkable via
      `raw.githubusercontent.com/MSeal/starsector_uncapped_recovery/main/docs/forum/<file>`
      — no imgur account needed. Fractal's forum accepts that origin in
      `[img]` tags.

### Posting
- [ ] Create the thread in the Mods board with the title convention above.
- [ ] After posting, fill `modThreadId` / `masterVersionFile` and re-upload the
      `.version` file and release zip.

## What's left — user-side only

Everything Claude can do from inside the repo is done. The remaining steps
all need actions outside the codebase:

1. **Push `main` to GitHub** — everything in `docs/forum/`,
   `uncapped_recovery.version`, and `data/config/version/` needs to be on
   `main` for the raw URLs (screenshot, `masterVersionFile`) to resolve.
2. **Create the `v1.0.0` GitHub Release** and attach
   `dist/UncappedRecovery-1.0.0.zip` — that URL becomes `{{DOWNLOAD_URL}}`
   in the forum post. (Alternatives: Dropbox / Google Drive / MediaFire —
   Fractal's forum doesn't host files itself.)
3. **Create the forum thread** in the Mods board:
   `[0.98a] Uncapped Recovery v1.0.0`. Paste the BBCode from
   [forum-thread.md](forum-thread.md), replacing the remaining `{{...}}`
   placeholders (`SHOT_1_URL` is already pre-filled with the mudskipper
   raw URL; `SHOT_2_URL` and the banner block are optional — see the
   thread draft for how to drop them).
4. **Loop back:** copy the numeric thread id from the URL into
   `uncapped_recovery.version` as `modThreadId`, commit + push, then
   `build.ps1 -Package` and re-upload the release zip. Version Checker
   notifications for future releases work from that point forward.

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
