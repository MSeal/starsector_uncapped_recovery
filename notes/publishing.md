# Publishing checklist — Starsector forum release

Tracks everything needed to publish **Uncapped Recovery** as a release thread on
the Fractal Softworks forum (Mods board). Nothing here is posted automatically —
a forum mod release is just a regular thread with a download link; moderators
later add the mod to the [Mod Index](https://fractalsoftworks.com/forum/index.php?topic=177.0).

Status: **pre-release.** Owner is playtesting in-game and applying tweaks; the
forum post waits until the recovery flow is confirmed working.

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
- [ ] Re-confirm `gameVersion` matches the latest 0.98a RC at post time.
- [ ] Leave `id` (`uncapped_recovery`) unchanged — never change it after
      release or it breaks players' saves.

### Version Checker support
Lets players get in-game update notifications. See
https://starsector.wiki.gg/wiki/Version_Checker
- [ ] Add `uncapped_recovery.version` in the mod root: JSON with mod name,
      version object, `starsectorVersion`, `modThreadId` (the forum thread id,
      known only after posting), and `masterVersionFile` (online URL).
- [ ] Add `data/config/version/version_files.csv` pointing at that `.version`
      file.
- [ ] Host the `.version` file online (GitHub raw is ideal) and set
      `masterVersionFile` to that URL. On each release, re-upload the file with
      the new version data — that is what triggers the update notification.
- [ ] `modThreadId` / `masterVersionFile` can only be finalised after the
      thread exists and the file is hosted — do this last.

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
- [ ] Add `changelog.txt` (or `CHANGELOG.md`) — Version Checker can surface it,
      and forum readers expect one.
- [ ] Write the README / thread body: short feature list, install steps,
      config-key reference (`uncapped_recovery.json`), compatibility note,
      changelog.

### Forum thread assets
- [ ] Banner image (~600-900px wide) — a thread with no image gets little
      traction.
- [ ] At least one screenshot — the custom recovery selector in action is the
      natural choice.
- [ ] Host the release zip (Dropbox / Google Drive / GitHub releases /
      MediaFire — the forum does not host files).
- [ ] Host images (imgur or similar) for hot-linking in the post.

### Posting
- [ ] Create the thread in the Mods board with the title convention above.
- [ ] After posting, fill `modThreadId` / `masterVersionFile` and re-upload the
      `.version` file and release zip.

## Suggested order

1. Finish playtesting; confirm the cap is lifted in a real post-battle recovery
   (and the pursuit-autoresolve case).
2. Fix `mod_info.json` (description + version object).
3. Add packaging target to `build.ps1`; add `LICENSE` + `changelog.txt`.
4. Make banner + screenshot.
5. Host the zip; create the forum thread.
6. Add Version Checker files with the now-known `modThreadId`, host the
   `.version` file, re-package.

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
