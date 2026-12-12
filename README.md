<p align="center">
  <img src="docs/images/folio-icon.png" width="96" alt="Fold Duo icon">
</p>

<h1 align="center">Fold Duo</h1>

<p align="center">
  <b>An iPhone-style Home Screen for the Galaxy Z Fold 7, and for Samsung phones that don't fold</b><br>
  An iPhone layout on the cover screen, iOS folders, motion and Tinted icons, a side-key island for live activities,
  split screen and app pairs, and a news page.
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

### Home and apps

- **iPhone layout when folded:** on the cover screen, the status bar is at the top and the dock along the bottom, like an
  iPhone. Unfolded, the inner screen keeps the iPhone Duo layout (Settings › Status › iPhone Layout When Folded).
- **Folders like iPhone:** hold an app over another in edit mode to make a folder, named after the kind of apps in it.
  Folder icons show nine apps in a 3×3 grid, open folders show three columns, and folders can go in the dock.
- **Gather apps while moving:** while carrying an app, tap others with a second finger; they land together.
- **Swap places:** dropping an app on another swaps the two; nothing else on the page shifts.
- **Search like iOS:** the Search pill opens Spotlight. Its last row, **Ask Claude**, sends what you typed to Claude.
- **App drawer:** Android's app list, grouped by category with Recently Added first, an index of category icons on the
  right edge and a light tick at each category as you scroll.
- **Require Fingerprint:** in an app's menu; the app asks for your fingerprint (or PIN) before it opens from Home.
- **Unlock onto Home:** the icons zoom in and settle, like iPhone.
- **Put away into the icon:** back from an app, a card in its color shrinks into the icon (or folder) it was opened from.

### Split screen (unfolded)

- **Open Beside:** in an app's menu; the next app you tap opens with it side by side.
- **App pairs:** Create Pair in an app's menu, then tap a second app: one icon on Home that opens both side by side.

### Side-key island

- An upright island on the right edge by the fingerprint sensor, shown only while a live activity runs: music, calls,
  timers and stopwatches (with their pause, resume and cancel buttons), and trips in maps, transit and ride apps (turn
  arrow, distance and a progress line).
- Like iPhone: a tap opens the activity's app, a long press opens its controls; a tap elsewhere closes them.
- It also shows the charge when you plug in, earbuds dropping to 10%, the screen being recorded and the hotspot.
- **Two at once:** the next activity splits off the island like a drop of liquid and waits in a circle under it; a
  long press on the circle opens its controls in the island.

### Look

- **iOS icons:** every icon is a continuous-corner squircle. Icon Style's **Dark** and **Tinted** are drawn like iOS 18;
  with Tinted, Home's widgets, folders and the news take the tint too. Tinted can take its color from the wallpaper, or
  from one of the wallpaper's main colors.
- **Accent From Wallpaper:** one color from the wallpaper for badges, Tinted icons and the Today View's day.
- **Wallpapers:** Android's, Fold Duo's own background, **Weather** (the sky outside, lightly animated) or **Photo
  Shuffle** (photos you pick, changing on unlock, hourly or daily).
- **Customize on Home:** a long press on Home, then the icon looks: style, tint, Small or Large icons, Automatic dark
  icons and the wallpaper, without opening Settings.
- **Night Home:** a Focus that dims the wallpaper or goes dark (Sleep, on its schedule) dims Home and turns the icons Dark.
- **iOS motion and haptics** throughout.

### Widgets and pages

- **The page left of Home is the news:** search, the date and one tall news card (no Google app needed).
- **Shortcuts widget:** one tap each for the flashlight, a Focus, a 25-minute Pomodoro, your app pairs, Internet,
  Bluetooth, alarms, Do Not Disturb, auto-rotate, the camera and Lock. Pick which and in which order in Settings.
- **Claude widget like iOS**, and widgets from other apps drawn as their app made them, scaled to fit.
- **Side Bar status:** the weather under the time, and the charge of connected Bluetooth devices (earbuds, a watch).
- **Metric** weather (°C), whatever the phone's region.

### StandBy

- **Standing as a tent** on the cover screen, on its side on a charger, or half open, as before.
- **Screens, swiped sideways like iPhone's:** Widgets (two stacks side by side), the clock, **Study** (a Pomodoro timer
  that turns on the Work Focus while you work) and **Music** while something plays (the cover large, the controls).
- **Live activities full screen:** a timer, a trip, a call or a download gets a screen of its own when it starts.
- **Burn-in care:** black background, a small shift every minute, red and dim at night, and untouched widgets or a
  paused song go back to the clock after five minutes.

### Phone

- **Android's own shade:** a swipe down opens Android's notifications and Quick Settings.
- **Updates inside the app:** Settings › General › Software Update installs new Fold Duo releases.

### Lighter

No Notification Center or Control Center of its own, no Google Discover, Simple Mode, Screenshot Mode, Lock Cover,
Market or camera island; English and French only.

### Fold Duo Slab

A second APK for phones that don't fold: the iPhone layout always, no fold settings, and its own app id.

Plus what Folio already does: Spotlight, Today View, Smart Stacks, jiggle mode, Focus modes, iOS-style long-press menus,
themes and jailbreak-inspired tweaks.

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
