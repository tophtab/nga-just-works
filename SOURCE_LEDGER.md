# Source ledger

## Upstream baseline

- Source: <https://github.com/Justwen/NGA-CLIENT-VER-OPEN-SOURCE>
- Commit: `5d807617f8058950f7ea81dda405e38fb0cc37ec`
- Tree: `12511b22201c3dbfcfb9fd79ac9732b347c47255`
- License: GNU GPL version 2 (`LICENSE`)
- Imported scope: the root Gradle build, all 13 modules declared in
  `settings.gradle`, and upstream GitHub workflows.

This repository is an unofficial modified fork. It is not affiliated with or
endorsed by NGA or the upstream author.

## Fork changes

- Favorite boards use `fid + stid` as their stable identity and retain a
  global, persistent order that can be changed by direct long-press drag.
- Topic lists expose one direct post action and article views expose one direct
  reply action. The expandable floating menu and its refresh action are
  removed; pull-to-refresh remains available, and holding the selected article
  page number refreshes that page periodically until release.
- Embedded release keystore paths and passwords are removed. Signing material
  must be supplied outside version control.
- The legacy official-client user-agent claim and identity header are removed;
  requests use the neutral fork identifier `nga-just-works`.
- Upstream PSD design files are excluded from this fork; their branding rights
  are not established and they are not needed to build the application.
- The pinned upstream commit declares `minSdk 30`. This fork restores the
  installation floor to `minSdk 29` while keeping `compileSdk 35`,
  `targetSdk 35`, and the existing single `arm64-v8a` APK strategy.
- `lib_base_network` gains a shared client-side failure model
  (`ApiResult`, `ApiError`, `BusinessException`, `apiSafeCall`) whose structure
  is borrowed from upstream work in the `0b536408..36823f74` range. Only the
  structure is reused: the code is rewritten under this fork's
  `com.justwen.androidnga.base.network` package with a sealed result/error
  model instead of upstream's nullable data/error pair, and it changes no
  transport, Cookie, converter, or retry behavior.
- `lib_bu_message` splits its private-message list, detail and send pages into
  Activity / Compose Screen / ViewModel / Repository / Parser layers. The layer
  structure is borrowed from upstream work in the `ddb31bcb`, `c83bde29` and
  `44ea2d65` commits; only the structure is reused. Parsers, models, Miuix
  screens, request parameters and pagination are rewritten against this fork's
  existing `lib_core_data` models and ARouter routes, and both the default
  Compose and Miuix appearances share one ViewModel.
- An optional Miuix appearance is built on
  [compose-miuix-ui](https://github.com/compose-miuix-ui/miuix/tree/v0.9.5-rc08) `0.9.5-rc08`
  (Apache License 2.0), declared as the `miuix-ui`, `miuix-preference`,
  `miuix-icons-symbol` and `miuix-glass` Maven modules. The About backdrop adapts
  the [OS3 example](https://github.com/compose-miuix-ui/miuix/tree/14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd/example/shared/src/commonMain/kotlin/component/effect)
  with a dedicated shader and a software fallback. The OS4 glass host is API33-gated;
  older platforms retain the basic floating navigation bar. The earlier monolithic
  `miuix-android` dependency
  is no longer used. Vector drawables named
  `ic_miuix_*` that carry a "from compose-miuix-ui miuix-icons 0.8.8" header
  are converted from `MiuixIcons` path data of the same release; the thumb
  up/down, globe, text format and emoticon drawables are original outline icons
  drawn for this app.
  `miuix_alert_dialog*.xml` layouts are derived from AndroidX AppCompat 1.7.1
  `abc_alert_dialog_*_material.xml` (Apache License 2.0) and keep its view ids.

## Miuix notification bell

- Source: [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix),
  commit `542463a0863b393a3d6052237daae6c3da217e70`.
- Imported asset: `miuix-glass-icons/src/commonMain/kotlin/top/yukonga/miuix/kmp/icon/glass/NotificationOutline.kt`,
  **Regular** variant only (`NotificationOutline.Glass.Regular`). Copyright 2026,
  compose-miuix-ui contributors; Apache License 2.0 (upstream `LICENSE`).
- Local file: `nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/MiuixNotificationBell.kt`.
  Changed only package/accessor; retained the Regular path data, fill, transform,
  viewport and 28dp optical size. Search/More continue to use Miuix's Regular
  icons; no new icon dependency, Material notification glyph or launcher change.

No credentials, cookies, keystores, local Android SDKs, build output, or user
content are part of the imported source.

## First-run guide artwork

- `nga_phone_base_3.0/src/main/res/drawable-nodpi/welcome_*.webp`:
  exported from the NGA Just Works onboarding design v5. The welcome illustration
  uses the project's own launcher footprint; the static appearance, navigation and
  floating menu samples are offline renders of this app with sample board data.
  No remote assets, account data, API keys or additional SDKs are required.
