<div align="center">

# SetPlay

### Dual-Edition Android Phone & Android TV IPTV Cinema & Live Football Companion

Engineered for **250K+ Xtream & M3U catalogs**, real-time **KickOff match intelligence**, **Media3 4K playback**, and **zero-cloud encrypted LAN Sync v3**.

<p>
  <a href="https://github.com/MPadberg-svg/SetPlay/releases/latest">
    <img src="https://img.shields.io/badge/Release-v2.22.0-FFB800?style=for-the-badge&logo=github&logoColor=black" alt="Release v2.22.0" />
  </a>
  <a href="https://github.com/MPadberg-svg/SetPlay/actions/workflows/android-apk-release.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/MPadberg-svg/SetPlay/android-apk-release.yml?style=for-the-badge&label=Dual-APK%20CI&logo=githubactions&logoColor=white" alt="Dual-APK CI" />
  </a>
  <a href="https://github.com/MPadberg-svg/SetPlay/releases/latest/download/SetPlay-Phone.apk">
    <img src="https://img.shields.io/badge/Download-SetPlay--Phone.apk-14919B?style=for-the-badge&logo=android&logoColor=white" alt="Download Phone APK" />
  </a>
  <a href="https://github.com/MPadberg-svg/SetPlay/releases/latest/download/SetPlay-TV.apk">
    <img src="https://img.shields.io/badge/Download-SetPlay--TV.apk-0F172A?style=for-the-badge&logo=androidtv&logoColor=FFB800" alt="Download TV APK" />
  </a>
</p>

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.09.00-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Media3-1.8.0-0F9D58?logo=googleplay&logoColor=white" alt="Media3 1.8.0" />
  <img src="https://img.shields.io/badge/Room-2.6.1%20(Schema%20v15)-3DDC84?logo=android&logoColor=black" alt="Room v15" />
  <img src="https://img.shields.io/badge/WorkManager-2.10.0-4285F4?logo=android&logoColor=white" alt="WorkManager 2.10.0" />
  <img src="https://img.shields.io/badge/Android%20SDK-Min%2024%20%7C%20Target%2035-34A853?logo=android&logoColor=white" alt="Android SDK 24-35" />
  <img src="https://img.shields.io/badge/Unit%20%26%20Robolectric-120%20Test%20Suites-00C853?logo=junit5&logoColor=white" alt="120 Test Suites" />
</p>

<p>
  <a href="#-screenshots">Screenshots</a> ·
  <a href="#-dual-edition-architecture">Phone vs. TV</a> ·
  <a href="#-highlights">Highlights</a> ·
  <a href="#-encrypted-lan-sync-v3">Sync v3</a> ·
  <a href="#-architecture">Architecture</a> ·
  <a href="#-build--development">Build &amp; CI</a>
</p>

</div>

---

## 📸 Screenshots

### Mobile Experience — KickOff, Live TV, Cinema Vault & LAN Sync

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_kickoff_slate.jpg" alt="KickOff Match Slate" width="100%" /><br />
      <sub><b>KickOff Match Slate</b><br/>Regional broadcaster pills &amp; match reminders</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_match_center.jpg" alt="Match Center Overview" width="100%" /><br />
      <sub><b>5-Tab Match Center</b><br/>Standings intelligence &amp; verified regional rights</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_live_tv_pip.jpg" alt="Live TV with Floating Mini-Player" width="100%" /><br />
      <sub><b>Live TV &amp; Floating Mini-Player</b><br/>Instant bouquet filtering with live PiP</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_series_hub.jpg" alt="Series Cinema Hub" width="100%" /><br />
      <sub><b>Cinema Hub &amp; Multi-Version Grouping</b><br/>Deduplicated titles with version badges</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_series_vault.jpg" alt="Series Details Vault" width="100%" /><br />
      <sub><b>Series Vault</b><br/>Multi-language edition pills &amp; episode queue</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/phone_tv_sync.jpg" alt="Phone to TV Encrypted Sync" width="100%" /><br />
      <sub><b>Phone ↔ TV Encrypted Sync v3</b><br/>QR camera pairing &amp; live capability diagnostics</sub>
    </td>
  </tr>
</table>

### Built-In Media3 Player — Hold-to-Speed, Smart Subtitles & Multi-Source Switching

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone_player_speed.jpg" alt="Hold-and-Slide Playback Speed Boost" width="100%" /><br />
      <sub><b>Hold-and-Slide Speed Boost (1.25×–3.0×)</b><br/>Right-side long-press with 0.25× tactile detents &amp; instant release</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone_player_subtitles.jpg" alt="Online Subtitles Best Match Panel" width="100%" /><br />
      <sub><b>Smart Online Subtitles</b><br/>Episode-locked confidence ranking, release metadata &amp; 75%–175% scale</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone_live_sources.jpg" alt="Live TV 4K and FHD Source Switcher" width="100%" /><br />
      <sub><b>Live Multi-Source Switcher</b><br/>One-tap 4K UHD / 1080p FHD backup feed switching</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/phone_player_settings.jpg" alt="Player Settings Glass Overlay" width="100%" /><br />
      <sub><b>Obsidian Glass Player Settings</b><br/>Sleep timer, aspect ratio &amp; sensor auto-rotate lock</sub>
    </td>
  </tr>
</table>

---

## 📱📺 Dual-Edition Architecture

SetPlay compiles from a single Kotlin codebase into two purpose-built APKs selected at build time via `-PSETPLAY_TARGET` and routed at runtime through `BuildConfig.DEVICE_EDITION` (`EditionResolver`). Each edition owns its own ergonomics without compromising shared data.

| Capability | `SetPlay-Phone.apk` (`PHONE`) | `SetPlay-TV.apk` (`TV`) |
| :--- | :--- | :--- |
| **Target Hardware** | Android Phones, Tablets &amp; Foldables (API 24+) | Android TV, Google TV &amp; Fire TV (API 24+) |
| **Navigation & Input** | Touch-first floating pill nav, gesture zones, camera QR scanner | 10-foot D-Pad focus architecture, Leanback launcher banner, remote shortcuts |
| **KickOff Football** | Full 5-tab Match Center (Overview, Lineups, Stats, Table &amp; H2H, TV Guide), My Teams, reminders | Streamlined 7-day `TvSevenDayDateStrip`, 1-click `OK` direct regional broadcast playback |
| **Media3 Player** | Hold-and-slide `1.25×–3.0×` VOD speed boost, brightness/volume edge swipes, pinch zoom, PiP, auto-rotate | 10-foot D-Pad OSD, channel number zapper, right-side translucent drawers, automatic TV Host server |
| **Phone ↔ TV Sync v3** | Companion controller, QR/manual pairing, live remote &amp; delta sync | Always-ready LAN host (`_setplay._tcp.`), multi-phone per-device AES-GCM keys, rollback-safe stream switching |

---

## ✨ Highlights

### 🎬 Multi-Format IPTV Engine (250K+ Catalog Scale)

- **Unified Source Adapters (`IptvSourceAdapter`):** First-class support for **Xtream Codes API**, **M3U / M3U8 URLs** (including `.m3u.gz` and `Windows-1256` / `ISO-8859-1` charsets), and **Local SAF M3U Files** with disk-spooled NDJSON streaming (`m3u_spool_*.ndjson`) for flat-memory ingestion.
- **3-Level Cinema Organization:** Automatic Union-Find multi-version title deduplication (`TitleIdentityEngine`), franchise/collection grouping, and zero-cost Inverted Cloud Ranking (`docs/popularity_index.json` + `docs/collections_index.json`).
- **Watch History & Multi-Version Identity:** Real playback duration persistence, `>= 92%` auto-complete, compact version/language/quality badges on Continue Watching cards, and atomic history removal without losing favorites or catalog items.
- **Encrypted `.setplay` Vault Backup & Restore:** Zero-cloud, passphrase-protected PBKDF2 + AES-GCM portable backups of IPTV playlists, favorites, preferences, and KickOff teams across Phone and Android TV.
- **In-App GitHub Release Update Checker:** Edition-aware (`SetPlay-Phone.apk` / `SetPlay-TV.apk`) release checks with changelog previews and zero-permission update handoff.

### ⚽ KickOff Live Football Intelligence

- **Regional Broadcaster Priority:** Country-zone-aware channel ranking (`UserZoneRegistry`), bracketed ISO-date stale PPV rejection, and clear visual separation between confirmed regional feeds, typical competition rights, and non-regional playlist backups.
- **Hybrid Edge + Static Schedule Window:** Powered by a lightweight Cloudflare Worker edge proxy (`cloudflare-worker/`) and GitHub Actions scheduled snapshots (`docs/kickoff/schedule_window.json`) with DST-safe timezone conversion (`KickoffTimeEngine`).
- **Real-Time Finished-Match Reconciliation & Live Clock Guard:** Reconciles completed fixtures from live feeds so finished matches never revert to `UPCOMING`, while capping stale live clocks (`STALE_LIVE_MAX_AGE_MS`) against stuck match feeds.
- **5-Tab Match Center, Spoiler Protection & Dedicated Stream Pickers (PH-51):** Modular Phone Match Center (Overview, adaptive pitch Lineups, truthful Stats & shot maps, live/published Standings & H2H, TV Guide) with session-only spoiler masking across cards, tabs, and goal alerts, plus dedicated Phone and Android TV broadcaster-to-IPTV stream pickers.

### 🎞️ Media3 1.8.0 Cinema Player

- **Hold-and-Slide Speed Boost (Phone VOD):** Long-press the right side of Movies or Series to temporarily boost playback (`2.0×` default), slide horizontally across `1.25×–3.0×` in `0.25×` tactile detents, and release to restore your exact base speed — gated against Live TV and Android `WindowInsets.systemGestures`.
- **Smart Online Subtitles & Appearance Presets:** Episode-locked Wyzie/SubDL search with IPTV prefix/release parsing (`extractMediaHints`), multi-signal confidence ranking, persisted `75%–175%` font scaling, and Classic / Cinema Yellow / High-Contrast presets wired to both Media3 `SubtitleView` and Compose overlays on Phone and TV.
- **Cinema Playback Polish (Audio-Sync & TV Auto Frame Rate):** Real-time `-500ms` to `+500ms` Audio-Sync Offset (`AudioSyncDelayProcessor`, supporting both `PCM_16BIT` and `PCM_FLOAT` output) and seamless Android TV Auto Frame Rate matching (`VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS`).
- **Player Stability Hardening (PH-52):** Rotation-safe double-tap rewind (`GestureZones.resolveDoubleTapSeekDirection`), duration-clamped quiet touch seeking without flashing the full HUD, pause-aware `keepScreenOn` across Phone and Android TV to prevent OLED burn-in and battery drain, and 32-bit float PCM audio-sync support.

---

## 🔐 Encrypted LAN Sync v3

Zero external cloud servers. Zero third-party accounts. Phone and TV synchronize directly over your home Wi-Fi using **ECDH key exchange + AES-GCM encrypted WebSockets**, **Hybrid Logical Clocks (HLC)**, and **capability negotiation**:

```mermaid
flowchart LR
    Phone["SetPlay Phone<br/>(Controller · Edition: PHONE)"]
    TV["SetPlay TV<br/>(LAN Host · Edition: TV)"]
    Phone -- "1. NSD (_setplay._tcp. TXT: did, ws, pv=3)<br/>+ ECDH Pairing (Crockford 6-Char / QR)" --> TV
    Phone <-- "2. Encrypted WebSocket (Per-Device AES-GCM Key)<br/>SYNC_HELLO Capability Negotiation" --> TV
    Phone <-- "3. Paginated HLC Delta Sync + DELTA_ACK<br/>(400ms Debounced Live Push)" --> TV
    Phone -- "4. Sequenced Remote Control<br/>(CMD_PLAY / PAUSE / SEEK / ROLLBACK)" --> TV
```

- **Capability-Driven Independence (`SyncCapabilities.kt` & `SyncCoordinator.kt`):** On connect, peers exchange a `SYNC_HELLO` frame advertising protocol version, edition, `installId`, supported navigation targets, and per-domain read/write permissions. TV advertises `kickoff.teams` as read-only and restricts match-day mirroring to `FORWARD_SEVEN_DAYS`, preventing simplified TV views from ever wiping Mobile data.
- **Per-Device Multi-Key Trust Store:** Up to 5 paired phones connect/alternate seamlessly using individual ECDH-derived AES-GCM keys (`X-SetPlay-Device-Id` handshake header) with brute-force lockout and automatic DHCP IP recovery via NSD TXT records.
- **Conflict-Free & Reinstall-Safe:** HLC clock-skew reception (`HybridLogicalClock.receive`), `originDeviceId` echo suppression, 30-day tombstones, 10-minute farthest-progress merge for watch state, and read-first bootstrap hydration on fresh installs.

---

## 🏗️ Architecture

```text
SetPlay/
├── app/src/main/java/com/example/
│   ├── data/
│   │   ├── local/          # Room v15 (StreamVaultDatabase, StreamVaultDao, migrations 13→15)
│   │   ├── model/          # Entities, SyncSectionStateEntity, SyncDeltaRecordEntity
│   │   ├── remote/         # Xtream API, M3U/XMLTV streaming parsers, WyzieSubtitleService, KickoffEdgeClient
│   │   ├── repository/     # IptvRepository, FootballRepository, KickoffTimeEngine, MatchCenterModels
│   │   └── sync/           # Sync v3 (TvSyncManager, SyncTransport, SyncCryptoEngine, SyncDeltaEngine,
│   │                       #   SyncCapabilities, SyncCoordinator, SyncCommandProtocol, SyncPairingController)
│   │                       # + CatalogTaskOrchestrator, CatalogDiffEngine, TitleIdentityEngine
│   ├── player/             # Media3 1.8.0 PlaybackEngine, PlayerTrackManager, CatchupUrlResolver
│   └── ui/
│       ├── home/           # KickOff (Phone MatchCenterDialog + TV TvKickoffStadiumScreen)
│       ├── livetv/         # Live TV bouquets, search, recent channels, EPG
│       ├── vod/            # Movies & Series discovery hubs, Franchises, Continue Watching
│       ├── player/         # Shared PlayerViewModel + Phone (GestureZones, HoldSpeed, Glass Panels) & TV shells
│       ├── playlists/      # Multi-format IPTV Sources manager (Xtream, M3U URL, Local SAF)
│       └── sync/           # TvSyncCompanionSheet, QR Scanner & Sync v3 Diagnostics Card
├── app/schemas/            # Exported Room schemas (13.json, 14.json, 15.json)
├── cloudflare-worker/      # Optional edge proxy for KickOff schedule & match intelligence
├── scripts/                # CI Gradle normalizer + daily popularity & KickOff index builders
└── .github/workflows/      # Dual-APK CI/CD release pipeline & automated daily index updates
```

---

## 🛠️ Build & Development

<details>
<summary><b>Prerequisites & Local Gradle Commands</b></summary>

- JDK 17 (Kotlin JVM target 11)
- Android SDK (`compileSdk 35`, `minSdk 24`, `targetSdk 35`)

```bash
# Run the full 120-suite JUnit + Robolectric test harness
./gradlew :app:testDebugUnitTest

# Build SetPlay Phone & Tablet edition (default)
./gradlew :app:assembleRelease -PSETPLAY_TARGET=PHONE

# Build SetPlay Android TV / Google TV / Fire TV edition
./gradlew :app:assembleRelease -PSETPLAY_TARGET=TV
```

</details>

<details>
<summary><b>GitHub Actions CI/CD & Versioning</b></summary>

- **Monotonic Release Versioning:** Controlled in `gradle.properties` via `SETPLAY_VERSION_CODE` and `SETPLAY_VERSION_NAME`.
- **`android-apk-release.yml`:** Runs preflight validation, compiles and executes all 120 unit/Robolectric test suites, and assembles signed `SetPlay-Phone.apk` and `SetPlay-TV.apk` artifacts.
- **`update-popularity-index.yml` & `update-kickoff-index.yml`:** Automated daily workflows keeping `docs/popularity_index.json`, `docs/collections_index.json`, and `docs/kickoff/schedule_window.json` fresh at $0/month.

</details>

<details>
<summary><b>Security & Privacy</b></summary>

- IPTV credentials are encrypted at rest via `SecurityManager` and never logged in plaintext.
- LAN Sync v3 uses ephemeral 90-second Crockford pairing codes, ECDH key exchange with fingerprint verification, per-device AES-GCM keys, and explicit user confirmation before importing any foreign IPTV source URL.
- Local SAF M3U files (`M3U_LOCAL`) never leave the originating device.

</details>

---

> **Disclaimer:** SetPlay is an independent IPTV media player and sports schedule companion. It does not provide, host, or distribute any media streams, playlists, or copyrighted content. Users must supply their own lawful Xtream Codes or M3U/M3U8 sources.
