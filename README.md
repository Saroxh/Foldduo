<p align="center">
  <img src="docs/images/folio-icon.png" width="96" alt="Fold Duo icon">
</p>

<h1 align="center">Fold Duo</h1>

<p align="center">
  <b>An iPhone-style Home Screen for the Galaxy Z Fold 7, and for Samsung phones that don't fold</b><br>
  An iPhone layout on the cover screen, iOS folders, motion, icons and haptics, a side-key island for live activities and a news page.
  Two APKs: <b>Fold Duo</b> for the Fold, <b>Fold Duo Slab</b> for a Galaxy S or A.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
  <img src="https://img.shields.io/badge/root-not%20needed-2E5E66" alt="Root not needed">
  <img src="https://img.shields.io/badge/made%20for-Galaxy%20Z%20Fold%207-6DB7B4" alt="Made for the Galaxy Z Fold 7">
  <img src="https://img.shields.io/badge/also-slab%20Galaxy%20phones-6DB7B4" alt="Also for Galaxy phones that don't fold">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="License: MIT"></a>
</p>

Fold Duo is a personal fork of [Folio](https://github.com/McCal-Codes/folio) by McCal-Codes, an iPhone-inspired Android
launcher. The goal: make the Galaxy Z Fold 7 look and feel as much like an iPhone as possible, on both the cover and the
inner screen. **Fold Duo Slab** brings the same launcher to an ordinary Samsung phone, with the iPhone layout always on.

## What Fold Duo changes from Folio

- **Search like iOS:** the Search pill above the dock opens Spotlight to find an app, instead of opening Google.
  (The old behavior is still in Settings › Search.) Spotlight ends with **Ask Claude**, which sends what you typed to Claude.
- **Open Beside:** in an app's menu on the unfolded screen; the next app you tap opens with it in split screen.
- **App pairs:** Create Pair in an app's menu, then tap a second app: one icon on Home that opens both side by side.
- **Car mode:** connected to a car's Bluetooth, Home shows big buttons for maps, music, phone and messages.
- **Night Home:** a Focus that dims the wallpaper or goes dark (Sleep, on its schedule) dims Home and turns the icons Dark.
- **iPhone layout when folded:** on the cover screen, the status bar is at the top and the dock along the bottom, like an
  iPhone. Unfolded, the inner screen keeps the iPhone Duo layout (Settings › Status › iPhone Layout When Folded).
- **Folders like iPhone:** in edit mode, hold an app over the middle of another one and let go to make a folder. It opens
  right away and is named after the kind of apps in it (Social, Games, Utilities…). Folder icons show nine apps in a 3×3
  grid, open folders show three columns, and folders can go in the dock.
- **Gather apps while moving:** while carrying an app, tap other apps with a second finger. They stack under your finger
  with a count, and land together: one after another on Home or in the dock, into a folder, or into a new folder.
- **App widgets fit in:** widgets from other apps (Claude, Gmail…) are drawn as their app made them, with iOS's rounded corners,
  and a widget that needs more room than its place is scaled down to fit instead of being cut off.
- **Claude widget like iOS:** a built-in Claude widget with a Chat pill over Camera and Voice buttons, laid out like
  Claude's iOS widget.
- **Swap places:** dropping an app on another one swaps the two; nothing else on the page shifts.
- **App drawer:** the App Library is Android's app list, a grid of icons grouped by category (Social, Games, Utilities…), A to Z within each, with search on top.
  A light tick marks each category as you scroll, and an index of category icons on the right edge jumps to one.
  Recently Added comes first.
- **Weather on the Side Bar:** the condition and temperature under the time.
- **Bluetooth batteries on the Side Bar:** under the phone's status, a small ring with the charge of each connected device that reports one (earbuds, a watch), up to two.
- **Side-key island:** an upright island on the right edge by the fingerprint sensor, shown only while a live activity
  runs (Settings › Status › Live Activities by the Side Key): music, calls, timers, and trips in maps, transit and ride apps
  (turn arrow and distance). A tap opens it, a tap on the open island opens its app, a tap elsewhere closes it. It also
  shows the charge for a moment when you plug in, earbuds dropping to 10%, a red timer while the screen is recorded, and
  the hotspot while it's on. Two at once: the next one waits in a small circle under the island, like iPhone's.
- **The page left of Home is the news:** the Today View with search, the date and one tall news card, no suggestions,
  widgets, Google Discover or compass button (no Google app needed; the card's header opens Google News).
- **Metric** weather (°C), whatever the phone's region.
- **Photo Shuffle:** a background that moves through photos you pick, on each unlock, hourly or daily (Settings › Wallpaper).
- **Require Fingerprint:** in an app's menu; the app asks for your fingerprint (or PIN) before it opens from Home.
- **Weather wallpaper:** a third background choice: the sky outside by day and night, with sun, clouds, rain and snow,
  lightly animated (Settings › Wallpaper).
- **Unlock onto Home:** the icons zoom in and settle, like iPhone.
- **iOS motion:** Home pushes in as an app opens from its icon and springs back when you return. Coming back to Home stays
  smooth: background work waits until the animation is over.
- **iOS icons:** every app icon is masked as a continuous-corner squircle, like on iPhone. Icon Style's **Dark** and
  **Tinted** are drawn like iOS 18 (on black, from the app's themed icon), Dark can follow dark mode, and **Accent From
  Wallpaper** colors badges, Tinted icons and the Today View's day (Settings › Icons).
- **iOS haptics** throughout the app (`IosHaptics.kt`).
- **No camera Dynamic Island**, and **Android's own shade**: a swipe down opens Android's notifications and Quick Settings.
- **Lighter:** no Google Discover, Simple Mode, Screenshot Mode, Lock Cover, Market or camera island; English and French only.
- **Fold Duo Slab:** a second APK for phones that don't fold: iPhone layout always, no fold settings, its own app id.

Plus everything Folio already does: Notification Center, Spotlight, Today View, Smart Stacks, jiggle mode, App Library,
Focus modes, iOS-style long-press menus, themes and jailbreak-inspired tweaks.

## Install

Download the latest APK from [Releases](https://github.com/Saroxh/Foldduo/releases), open it on the phone and allow the
install, then press Home and pick **Fold Duo**. Every push to `main` also builds the APKs:
Actions › Build APK › latest run › Artifacts › `foldduo-apk` (and `foldduo-slab-apk`).

**Phone that doesn't fold (a Galaxy S, A…)?** Take `FoldDuoSlab-<version>.apk` instead: **Fold Duo Slab**, the same
launcher with the iPhone layout always on (status along the top, dock along the bottom) and no fold settings (fold
animation, fold timing, staying awake when closing). It is a separate app, so it never replaces the Fold build.

APKs are the optimized "fast" build (R8, not debuggable), all signed with the same key, so each one installs over the
last and keeps your layout.

## Releases

Settings › General › Software Update checks these releases and installs the right APK (Fold or Slab) over the one you have.

Adding `release-notes/<version>.md` on `main` builds both APKs (Fold Duo and Fold Duo Slab) and publishes the GitHub release `foldduo-v<version>`
with that file as its notes (`.github/workflows/foldduo-release.yml`).

## Build

```bash
./gradlew :app:assembleFast
adb install -r app/build/outputs/apk/fast/app-fast.apk
# Fold Duo Slab, for a phone that doesn't fold:
./gradlew :app:assembleFast -PfoldduoSlab=true
```

Tests: `./gradlew :app:testDebugUnitTest`

## Android limits

- **Lock screen:** a launcher can't replace Android's.
- **Inside other apps:** a launcher can't change them. Fold Duo changes Home, icons, menus and its own screens.
- **Opening apps:** only a system launcher can animate another app's window frame by frame. Fold Duo grows the app from
  its icon and animates Home around it.
- **Folding from Home on Samsung:** set Settings › Display › Continue apps on cover screen › Always.

## Credits

- **[Folio](https://github.com/McCal-Codes/folio)** by McCal-Codes (MIT): the base of Fold Duo.
- **[DuoLauncher](https://github.com/jakesgoodapps/DuoLauncher)** by [jakesgoodapps](https://github.com/jakesgoodapps) and the Duo Launcher contributors (MIT): Folio's starting codebase, giving it the iPhone Duo-style right-side dock and layouts for both Fold screens, paired Home pages and the unfolded workspace, Android widgets, folders, work profiles, wallpapers with sunrise/sunset switching, and Google search/Discover.
- **[iphone-duo](https://github.com/chuspeeism/iphone-duo)** by chuspeeism (MIT): the blur/darkening curves and hinge-angle model that Folio's fold shader follows, and, by way of Duo Fold Live, the projection behind Duet's iPhone Duo and Classic Glass styles.
- **[Duo Fold Live](https://github.com/joeconsorti/duo-fold-live)** by joeconsorti (MIT), **[hingewave](https://github.com/Ant-lib/hingewave)** by Ant-lib (MIT) and **[FoldFX](https://github.com/iamkeeler/FoldFX)** by Gary Keeler (MIT): Duet's Classic Glass, Deep and style-catalog designs. Details in `third_party/duet/PROVENANCE.md`.
- **u/moomanjohnny** on r/GalaxyFold: the Galaxy Z Fold 8 proof of concept that showed screenshots + shaders + hinge sensors can recreate the iPhone Duo unfold; inspired Folio's screenshot-morph fold style. No code was released or used.
- **[ZFoldDuo](https://github.com/nnnnnnn0090/Z-Fold-Duo-TEST)** by nnnnnnn0090 (MIT): showed that a Galaxy Z Fold7/Fold8 can read Samsung's internal hinge angle on the phone itself, without root, using Wireless Debugging. Research for Enhanced Fold Tracking, which is being explored; no ZFoldDuo code is in Folio yet.
- **FoldFX** by u/FixHour8452 on r/GalaxyFold: ideas for the fold transition (a haptic tick halfway, a light sweep, a slight scale, and following a smooth hinge angle where the phone reports one). Re-created from scratch; no code was used.
- **[QuickLaunch](https://github.com/AhmedTheGeek/QuickLaunch)** by AhmedTheGeek (GPL-3.0): ideas for Spotlight, namely requesting the keyboard after the first frame, frecency ranking with a 7-day half-life, and drag-to-split-screen. Re-implemented independently; no QuickLaunch code is included.
- **iOS jailbreak tweaks** (ideas only, re-created from scratch; no code): Velox by Phillip Tennen (app panels), Activator by Ryan Petrich (gesture and event actions), Axon by Nepeta (notification app row), Velvet by NoisyFlake & HiMyNameisUbik (tinted notifications), ColorFlow by David Goldman (album-art colors), Harbor by Evan Swick (dock magnification), SnowBoard by SparkDev (themes), Apex by Sticktron (Icon Stacks), Icon Restore (Layout History), Lynx 2 (recent-app dots), ColorBadges (badges that match the app), Barrel by Aaron Ash (Flipbook), and Cylinder by Reed Weichler (Flipbook's effects as add-ons, and Inside Cube), with Page Squeeze by Beta382 for Cylinder (Stack). Authors for Velox through Harbor as credited by iDownloadBlog.

Folio started from [DuoLauncher](https://github.com/jakesgoodapps/DuoLauncher)
(commit `f1bc0f1`, 10 Sep 2026), © 2026 Duo Launcher contributors, used under the MIT License (see `LICENSE`).
Third-party dependency licenses are listed in `THIRD_PARTY_NOTICES.md`.
Apple, iPhone and iPad are trademarks of Apple Inc., registered in the U.S. and other countries and regions.
Google and Android are trademarks of Google LLC. Samsung and Galaxy are trademarks of Samsung Electronics Co., Ltd.

## License

Fold Duo is released under the [MIT License](LICENSE), like Folio (© McCal-Codes) and DuoLauncher, which Folio started
from; their notices are kept in `LICENSE`. Third-party licenses are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
Fold Duo is an independent project and is not affiliated with or endorsed by Apple, Google or Samsung.
