# MixxDeck

MixxDeck — a personal retro game frontend for Android handhelds.

An original retro game frontend for Android handhelds, built for Vern's fleet
(Retroid Pocket Duo / Duo Lite, Anbernic RG DS Plus / Vita Pro / Rotate,
Mangmi Air X / Air Y). Ideas inspired by Kame/iBox, Daijishō, RetroHrai and
RetroForge; all code written fresh. No ROMs, BIOS, emulators or cores are
bundled. No accounts, no tracking, no ads.

Package: `com.mixxdeck.app` · minSdk 26 · targetSdk 34 · landscape, D-pad/controller navigable.

## Artwork (0.1.1)
- Launcher icon: "7B" puzzle M on vinyl — adaptive icon (mipmap-anydpi-v26,
  dark background + circular-masked foreground in the safe zone), round icon,
  and density PNGs mdpi–xxxhdpi
- Splash screen: "9B" groove M, shown ~1.2s on launch, tap or any key skips
- Source art in `icon-options/`; regenerate resources with
  `python3 tools/make_artwork.py` (Pillow)

## Features (MVP)
- Home screen with system tiles (game counts + chosen core), Favorites, Recent, All Games
- SAF folder picker; scans ES-DE style system subfolders (nes, snes, gb, gbc, gba,
  n64, gc, wii, nds, 3ds, genesis/megadrive, segacd, saturn, dreamcast, psx, ps2,
  psp, arcade/mame/fbneo, tg16, atari2600/7800, sms, gamegear, wonderswan, ngp,
  virtualboy, dos, amiga, c64), including one wrapper level (e.g. `roms/nes`)
- Box art from `<system>/images`, `media`, `covers`, `boxart`, `screenshots`, or a
  same-basename .png/.jpg beside the ROM; placeholder tiles otherwise
- Search, favorites (long-press), recently played — persisted in SharedPreferences
- Settings: ROM folder, accent color (Sixers blue/red default theme), grid columns
- Can be set as the device Home launcher

## RetroArch integration (first-class engine)
- Detects `com.retroarch.aarch64`, `com.retroarch`, `com.retroarch.ra32`;
  status + version shown on the home status line, Settings, and the RetroArch tab
- If missing: one-tap buttons to Google Play and retroarch.com. MixxDeck does
  **not** bundle the RetroArch APK or cores (size, licensing, and so RetroArch
  updates normally)
- Per-system default libretro cores, changeable per system (persisted):
  nes→fceumm (mesen alt), snes→snes9x, gb/gbc→gambatte, gba→mgba,
  n64→mupen64plus_next, gc/wii→dolphin (standalone preferred), nds→melonds,
  3ds→citra (standalone Azahar preferred), genesis→genesis_plus_gx,
  segacd→genesis_plus_gx, saturn→beetle_saturn, dreamcast→flycast,
  psx→pcsx_rearmed (beetle_psx alt), ps2→play (standalone NetherSX2 preferred),
  psp→ppsspp, arcade→fbneo (mame alt), tg16→mednafen_pce_fast, etc.
- Launch intent: `RetroActivityFuture` with `ROM`, `LIBRETRO`
  (`/data/data/<pkg>/cores/<core>_libretro_android.so`) and `CONFIGFILE` extras.
  SAF URIs are resolved to real paths (`/storage/emulated/0/…`, `/storage/<vol>/…`)
  because RetroArch prefers file paths
- RetroArch tab: install status, Open RetroArch, core-download guidance
  (Online Updater → Core Downloader, exact core names), and a per-system core
  checklist/picker
- Standalone emulators offered when installed: Dolphin, PPSSPP(+Gold), DraStic,
  melonDS(+Nightly), Azahar, Citra, NetherSX2/AetherSX2, DuckStation, Flycast,
  Mupen64Plus FZ — launched via VIEW intent with URI grant

## Known limits (0.1.1)
- RetroArch must have storage permission to read ROMs on SD/internal storage
  (Android Settings → Apps → RetroArch → Permissions), and cores must be
  downloaded inside RetroArch first — MixxDeck cannot see inside RetroArch's
  private core folder to verify them
- Some standalone emulators ignore VIEW intents for certain formats; RetroArch
  is the reliable path
- No scraping/metadata download yet; art comes from your folders
- Single-screen layout for now (dual-screen Duo/RG DS polish is next)
- Debug-signed APK (sideload only, not Play Store)

## Build
Manual toolchain build (no Gradle): aapt2 → javac → d8 → zipalign → apksigner.
Requires JDK 17 + Android platform 34 + build-tools 34 under `~/workspace/tools/`
(override with `TOOLS=`). Then:

```sh
./build.sh
# -> build/mixxdeck-<version>.apk
```

Note: `sdkmanager` could not traverse this VM's proxy, so the platform and
build-tools zips were fetched directly from dl.google.com and unpacked into
`~/workspace/tools/android-sdk/`.

Signing: `debug.keystore` lives at the project root (not in `build/`, which
the build script wipes) so every build keeps the same key and installs over
the previous version.

## 0.1.2 (Dec 28, 2026) — device-test fixes
- Top nav now in a horizontal scroller with smaller text/padding on narrow
  screens and subtitle hidden under 900dp: nothing clips on RG Vita Pro /
  Mangmi Air Y widths.
- Replaced GridView-inside-ScrollView (swallowed item clicks, tiles
  unreachable by D-pad) with manual tile rows: every tile/chip has its own
  click + long-click handler, focus highlight + scale, scroll-into-view.
- Gamepad: A/Start = select, B = back, X = long-press (favorite);
  left stick/hat moves focus. Splash removes itself instantly (no fading
  overlay intercepting input) and restores focus.
- Game lists paginate 240 at a time ("Show more") for huge libraries;
  column count adapts to screen width; tiles size to content.
- System tiles now show original programmatic console/handheld illustrations
  (ConsoleArt.java, Canvas-drawn generic silhouettes, distinct accent per
  system, all 29 systems; no photos/logos/trademarked art, ~4 KB in APK).

## 0.1.3 (Dec 28, 2026) — in-app updates
- Auto-check on launch, throttled to once per day, silent when up to date or
  offline. When a newer version exists, a red "⬆ MixxDeck update available"
  banner/button appears at the top of Home (with release notes) — no popup.
- Settings > Updates: current version, "Check for updates" button (reports
  "You're on the latest version (0.1.x)", an update dialog, or a plain
  couldn't-reach message — never crashes), download button when an update
  is known, and an editable update manifest URL (persisted; resettable).
- Tapping download uses Android DownloadManager (progress + completion
  notification), then prompts install via a private content provider
  (ApkProvider, serves only the app's Downloads folder). "Open in browser"
  fallback in the update dialog. New permissions: INTERNET,
  REQUEST_INSTALL_PACKAGES.
- Update source: JSON manifest
  `{"versionCode":4,"versionName":"0.1.3","apkUrl":"https://…","notes":"…"}`
  fetched over HTTPS. Since 0.1.4 the default manifest URL is
  https://raw.githubusercontent.com/jusdef/MixxDeck/main/update-manifest.json
  (still editable in Settings > Updates if hosting ever moves).

## Supported systems (80)

3DO, Amiga, Amstrad CPC, Apple II, Arcade, Arduboy, Atari 2600, Atari 5200, Atari 7800, Atari Jaguar, Atari Lynx, Atari ST, Atomiswave, Channel F, ColecoVision, Commodore 64, CPS-1, CPS-2, CPS-3, DOS, Dreamcast, EasyRPG, Famicom Disk System, Game & Watch, Game Boy, Game Boy Advance, Game Boy Color, Game Gear, GameCube, Genesis / Mega Drive, Intellivision, MAME, Master System, Mega Duck, MSX, Naomi, Neo Geo, Neo Geo CD, Neo Geo Pocket, NES, Nintendo 3DS, Nintendo 64, Nintendo DS, Nintendo Switch, Odyssey 2, OpenBOR, PC-98, PC-FX, Philips CD-i, PICO-8, PlayStation, PlayStation 2, PlayStation 3, Pokemon Mini, PS Vita, PSP, ScummVM, Sega 32X, Sega CD, Sega Chihiro, Sega Model 2, Sega Model 3, Sega Saturn, Sega ST-V, SG-1000, Sharp X68000, Super Nintendo, Supervision, TIC-80, Triforce, TurboGrafx-16 / PC Engine, TurboGrafx-CD, Vectrex, Virtual Boy, Wii, Wii U, WonderSwan, Xbox, Xbox 360, ZX Spectrum.

Tiles only appear for systems where games are found.

## 0.1.23 (Jan 1, 2027) — grid columns exact
- Home system tiles no longer use cols-1; setting = tiles per row everywhere.

## 0.1.22 (Jan 1, 2027) — grid columns fix
- Grid columns 3-8 all respected exactly; width cap that ignored 7/8 removed.

## 0.1.21 (Jan 1, 2027) — update notifications
- Daily background update check (survives reboot); Android notification
  when a newer version is available, tap opens MixxDeck. Notification
  permission requested on first launch (Android 13+).

## 0.1.20 (Jan 1, 2027) — app favorites
- Favorites tab sections: Retro games, Favorite Android Games, Favorite Apps.
- X / long-press in Android Games or Apps toggles favorite.

## 0.1.19 (Jan 1, 2027) — Android Games & Apps tabs
- New tabs beside Home/Favorites/Recent: "Android Games" lists installed
  games (Android game category), "Apps" lists other installed apps.
  Icons + names, alphabetical, tap/A launches.

## 0.1.18 (Dec 31, 2026)
- Settings: "Art & scraping" heading for ScreenScraper/import art.

## 0.1.17 (Dec 31, 2026) — art, backup, achievements
- Per-game (Y button): upload art, scrape one game via libretro or
  ScreenScraper.fr (your account, credentials stay on device).
- Import art from another frontend's art folder, matched by file name.
- Settings backup/restore as a JSON file you can keep in any cloud
  storage (Drive, Dropbox, etc.) via the system picker.
- RetroAchievements sync: username + web API key shows points/rank;
  unlocks happen in RetroArch signed in with the same account.

## 0.1.16 (Dec 31, 2026) — public system list
- Expanded to 80 systems for public sharing.

## 0.1.15 (Dec 31, 2026) — sixteen more systems
- Added Naomi, Neo Geo CD, TurboGrafx-CD, PC-FX, Famicom Disk System,
  ColecoVision, Intellivision, Atari Lynx, Atari Jaguar, 3DO, MSX,
  ZX Spectrum, Vectrex, Pokemon Mini, TIC-80 and ScummVM.

## 0.1.14 (Dec 31, 2026) — four more systems
- Added Game & Watch, PICO-8, SG-1000 and Atomiswave.

## 0.1.13 (Dec 31, 2026) — alphabetical system tiles
- Home system tiles sorted A-Z by system name.

## 0.1.12 (Dec 31, 2026) — original Xbox / HakuX
- Added original Xbox (folder "Xbox") with HakuX, HakuX-Advanced and
  X1 BOX as standalone choices. HakuX is OG Xbox, not 360.

## 0.1.11 (Dec 31, 2026) — more systems, forgiving folder names
- Added Atari 5200 (atari800 core), Sega 32X (PicoDrive), PS Vita
  (Vita3K standalone) and Xbox 360 (assign any installed app).
- Folder matching ignores spaces/underscores/hyphens: "PS Vita",
  "Xbox 360", "Sega 32X" folders now scan correctly.

## 0.1.10 (Dec 28, 2026) — any installed app as emulator
- Emulator-per-system picker gains **Other installed app…**: a searchable
  list of every launchable installed app, so emulators outside MixxDeck's
  built-in list can be assigned to any console/handheld. Choice persists
  per system (`pkg:<package>`) and displays by app name.

## 0.1.9 (Dec 28, 2026) — PPSSPP Duo option
- PSP standalone choices now include PPSSPP Duo (`org.ppsspp.ppssppduo`,
  dual-screen fork); when installed it is the Auto default for PSP.

## 0.1.8 (Dec 28, 2026) — companion panel + box-art scraping
- Dual-screen companion panel (Presentation API, auto-detected second
  display): focused game/system details, Play/Favorite/Emulator/Search
  touch buttons, favorites/recents quick launch on Home. Toggle in
  Settings > Dual screen. Panel dismisses on pause so emulators get both
  screens.
- Metadata scraping: Settings > Metadata & box art downloads missing
  cover art from thumbnails.libretro.com (Named_Boxarts) matched by ROM
  filename; stored in app storage, user art always wins, progress in the
  status line, tap again to stop.

## 0.1.7 (Dec 28, 2026) — grid-exact controller navigation
- Focus movement is structural now: left/right = sibling tile in the row,
  up/down = same column in the next row; geometric fallback (45° cone)
  only for nav-bar/content hops. Duplicate keycode+hat events from one
  D-pad press are deduped, so one press = one step.

## 0.1.6 (Dec 28, 2026) — multiple ROM folders
- Import from more than one folder: Settings > ROM folders > Add another
  folder, or Home > Add folder. Internal storage, SD card, and single
  system folders (e.g. a lone `3ds` folder) merge into one library;
  duplicates (same system + filename) are dropped. Folders can be removed
  individually in Settings. Existing single-folder setups migrate as-is.

## 0.1.5 (Dec 28, 2026) — controller nav, direct launch, emulator choice
- D-pad / joystick / hat navigation rewritten: geometric focus movement,
  focusable-in-touch-mode tiles, reliable initial focus on every screen.
- Tapping a game (or pressing A) launches it directly with the chosen
  emulator. The old options dialog collapsed its item list off-screen
  (message + items together); fixed, and now on Y / Ask mode.
- Settings > Emulator per system: MixxDeck picks a default per
  console/handheld (standalone preferred for GameCube/Wii/3DS/PS2/PSP,
  RetroArch core otherwise); user can change any system to RetroArch,
  a standalone emulator, Auto, or Ask every time.
- RetroArch launch intent now includes DATADIR/APK extras and a URI
  read grant; standalone launch falls back to a real file path.

## 0.1.4 (Dec 28, 2026) — GitHub update hosting live
- `DEFAULT_UPDATE_MANIFEST_URL` now points at
  https://raw.githubusercontent.com/jusdef/MixxDeck/main/update-manifest.json
- Release APKs are committed under `releases/` and served via raw URLs;
  the manifest's `apkUrl` points at the current release APK.
- Source now lives at https://github.com/jusdef/MixxDeck

## Release procedure (future versions)
1. Bump `android:versionCode` (+1) and `android:versionName` in
   `app/src/main/AndroidManifest.xml`; update the APK filename in `build.sh`.
2. Build: `./build.sh` (signs with the project-root `debug.keystore` —
   NEVER commit the keystore; `.gitignore` covers `*.keystore`).
3. Copy the APK to `releases/mixxdeck-<version>.apk`.
4. Update `update-manifest.json` at the repo root: new `versionCode`,
   `versionName`, `apkUrl`
   (`https://raw.githubusercontent.com/jusdef/MixxDeck/main/releases/mixxdeck-<version>.apk`),
   and release `notes`.
5. Add a changelog section to this README, commit everything, push to `main`.
6. Only the current version stays public: convert previous GitHub Releases
   to drafts and remove their APKs from `releases/` (Vern's rule, Dec 28, 2026).
7. Verify: fetch the raw manifest URL (parses, matches the new version) and
   HEAD the raw APK URL (200). Devices on the previous version will see the
   Home update banner within a day, or immediately via Settings > Updates >
   Check for updates.
