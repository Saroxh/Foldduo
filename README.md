<p align="center">
  <img src="docs/images/folio-icon.png" width="96" alt="Icône de Fold Duo">
</p>

<h1 align="center">Fold Duo</h1>

<p align="center">
  <b>Un écran d’accueil façon iPhone pour le Galaxy Z Fold 7</b><br>
  Dynamic Island autour de la caméra, Control Center qui bascule pour de vrai, animations et haptiques d’iOS.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
  <img src="https://img.shields.io/badge/root-pas%20n%C3%A9cessaire-2E5E66" alt="Root pas nécessaire">
  <img src="https://img.shields.io/badge/fait%20pour-Galaxy%20Z%20Fold%207-6DB7B4" alt="Fait pour le Galaxy Z Fold 7">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-MIT-blue" alt="Licence MIT"></a>
</p>

Fold Duo est un fork personnel de [Folio](https://github.com/McCal-Codes/folio) par McCal-Codes, un launcher Android
inspiré de l’iPhone. Le but : que mon Galaxy Z Fold 7 ressemble et réagisse le plus possible à un iPhone, sur l’écran
externe comme sur l’écran interne.

## Ce que Fold Duo change par rapport à Folio

- **Recherche comme sur iOS** : la pilule « Rechercher » au-dessus du dock ouvre Spotlight pour chercher une app,
  au lieu d’ouvrir Google. (L’ancien comportement reste dans Settings › Search.)
- **Dynamic Island à la caméra** : une petite pilule noire reste toujours autour du trou de caméra, comme sur iPhone,
  et s’agrandit pour la musique, les appels, les minuteurs et les notifications
  (Settings › Island › Always Show at the Camera).
- **Control Center qui agit directement** : Bluetooth, Wi-Fi, données mobiles, mode Avion, Localisation,
  économie d’énergie et mode sombre se basculent d’un toucher, sans passer par les Paramètres. Android ne laisse plus
  une app faire ça seule, donc il faut [Shizuku](https://shizuku.rikka.app/) (sans root, démarré par le Débogage sans fil).
  Sans Shizuku, la tuile ouvre le panneau système comme avant.
- **Animations d’iOS** : l’écran d’accueil s’enfonce quand une app s’ouvre depuis son icône et revient sur un ressort
  quand tu reviens, en plus des ressorts iOS du Control Center.
- **Icônes iOS** : toutes les icônes d’apps sont découpées en squircle à coins continus, comme sur iPhone.
- **Liquid Glass** dans le Control Center et **haptiques iOS** dans toute l’app (`IosHaptics.kt`).

Et tout ce que Folio fait déjà : Notification Center, Spotlight, Today View, Smart Stacks, mode jiggle, dossiers,
App Library, modes Focus, menus d’appui long façon iOS, thèmes et tweaks inspirés du jailbreak.

## Installer

À chaque push sur `main`, le workflow **Build APK** compile un APK debug :
GitHub › Actions › Build APK › dernier run › Artifacts › `foldduo-apk`. Ouvre l’APK sur le téléphone, autorise
l’installation, puis appuie sur Accueil et choisis **Fold Duo**.

### Pour les bascules directes du Control Center

1. Installe **Shizuku** depuis le Play Store.
2. Démarre-le avec **Débogage sans fil** (les étapes sont dans l’app Shizuku).
3. Ouvre le Control Center de Fold Duo et touche Bluetooth : Shizuku demande l’accès une fois, accepte.

Shizuku doit être redémarré après un redémarrage du téléphone.

## Compiler

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tests : `./gradlew :app:testDebugUnitTest`

## Limites d’Android

- **Écran de verrouillage** : un launcher ne peut pas remplacer celui d’Android.
- **L’intérieur des autres apps** ne peut pas être changé par un launcher : Fold Duo change l’écran d’accueil,
  les icônes, les menus et ses propres écrans.
- **Ouverture des apps** : seul un launcher système peut animer la fenêtre d’une autre app image par image.
  Fold Duo fait grandir l’app depuis son icône et anime l’écran d’accueil autour.
- **Plier depuis l’accueil sur Samsung** : Paramètres › Affichage › Continuer les apps sur l’écran externe › Toujours.

## Crédits

- **[Folio](https://github.com/McCal-Codes/folio)** par McCal-Codes (MIT) : la base de Fold Duo.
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
Folio is an independent project and is not affiliated with or endorsed by Apple, Google or Samsung.

## Licence

Fold Duo est sous [licence MIT](LICENSE), comme Folio (© McCal-Codes) et DuoLauncher dont Folio est parti ; leurs
avis de licence sont conservés dans `LICENSE`. Les licences des dépendances sont dans
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Fold Duo est un projet indépendant, sans lien avec Apple, Google ou
Samsung.
