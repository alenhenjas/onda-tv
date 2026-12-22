<div align="center">

# ONDA

**Two apps that make a smart TV pleasant again: an ad-free web browser and an ad-free home screen, both designed for the remote.**

[![Release](https://img.shields.io/github/v/release/alenhenjas/onda-tv?label=release&color=338ced)](https://github.com/alenhenjas/onda-tv/releases/latest)
[![Build](https://github.com/alenhenjas/onda-tv/actions/workflows/build.yml/badge.svg)](https://github.com/alenhenjas/onda-tv/actions/workflows/build.yml)
![Android TV](https://img.shields.io/badge/Android%20TV-7.0%2B-00a888)
![Java](https://img.shields.io/badge/Java-17-e76624)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-9887ef)](LICENSE)
[![Donate](https://img.shields.io/badge/PayPal-support%20the%20project-003087?logo=paypal)](https://paypal.me/AlenHenjas)

[**Install**](#install) ·
[Architecture](docs/ARCHITECTURE.md) ·
[ONDA TV internals](docs/ONDA-TV.md) ·
[Data model](docs/DATA_MODEL.md) ·
[Performance](docs/PERFORMANCE.md) ·
[Dev log](docs/DEVLOG.md) ·
[Italiano](README.it.md)

<img src="docs/images/hero_suite.jpg" width="1000" alt="ONDA Browser and ONDA TV running on a TCL Google TV">

</div>

---

| | **ONDA Browser** | **ONDA TV** |
|---|---|---|
| What it is | A web browser for the remote | A home screen that replaces what you see when you press Home |
| Main job | Browse any site without ads, pop-ups or a mouse | Show only your apps, sites and HDMI inputs |
| Version | 1.3.0 | 1.3.0 |
| Package · folder | `com.onda.tv` · [`app/`](app) | `com.onda.home` · [`launcher/`](launcher) |
| Size | 7.3 MB (5 MB is the blocklist) | 0.3 MB, no third-party libraries |
| Requires | Android TV / Google TV 7.0+ | Google TV, Android 9+ (glass settings icons need Android 14) |
| Tested on | TCL 50Q7C, Xiaomi TV Box S | TCL 50Q7C |

Each app works on its own. Together, a site saved in the browser can sit on the TV home next to Netflix and open with its sign-in and ad blocking already in place.

## Contents

[Why](#why) · [ONDA Browser](#onda-browser) · [ONDA TV](#onda-tv) · [How it fits together](#how-it-fits-together) · [Results](#results) · [Install](#install) · [Build](#build-from-source) · [Structure](#project-structure) · [How it was built](#how-it-was-built)

## Why

The home screen of a modern TV is half advertising, and its browsers are built for a mouse nobody has. ONDA follows three rules:

1. **The remote is the input device.** Every screen works with the D-pad, OK and Back.
2. **Ads should not reach the screen**, on the web or on the home.
3. **It has to feel native.** Every change is measured on a real mid-range TV, not in an emulator ([results](docs/PERFORMANCE.md)).

## ONDA Browser

<div align="center">
<img src="docs/images/demo_home.gif" width="800" alt="Navigating the ONDA Browser home with the D-pad"><br>
<sub>Home navigation with the D-pad (UI recorded from the app's own assets)</sub>
</div>

| | |
|---|---|
| 🛡️ **Content blocker** | 258k domains, 1.9k URL rules, 33k cosmetic rules (EasyList, HaGeZi Pro, StevenBlack) |
| 🪟 **Pop-up control** | Pop-ups opened by a click become tabs; ad pop-ups are dropped; cross-site jumps without a user gesture are blocked |
| 🖱️ **Pointer mode** | Glass pointer with time-based acceleration, real touch clicks, scrolling at the edges, hides after 3 s |
| ⬆️ **Arrow mode** | Spatial navigation with beam scoring, occlusion checks and a glass picker for `<select>` |
| 🎬 **Video remote** | On HTML5 players: play/pause, seek with acceleration, speed, quality, audio track, subtitles |
| ▶️ **YouTube** | Opens in [SmartTube](https://github.com/yuliskov/SmartTube) when installed (4K60 AV1 + HDR), or in YouTube TV inside ONDA without ads in the player and in the feeds |
| 🏠 **Pin to the TV home** | Hold OK on a favourite → *Aggiungi alla home della TV* (with ONDA TV installed) |
| 🎙️ **Voice search** | Uses the TV's own Google speech service, with partial results on screen |
| 📶 **Speedtest** | Download, upload, ping and jitter over Cloudflare's edge, with history |
| 🔐 **Persistent sign-in** | Cookies and storage survive restarts; sign-in pop-ups and cookie walls are dismissed |
| 🎞️ **Startup animation** | A 1950s TV becomes the browser globe, then the logo. Vector, 3.7 s, skippable |

<table>
<tr>
<td><img src="docs/images/tv_home.jpg" alt="Browser home"><br><sub><b>Home</b>: search, favourites, Speedtest</sub></td>
<td><img src="docs/images/browser_favourite_sheet.jpg" alt="Favourite options"><br><sub><b>Favourite options</b>: pin to the TV home, rename, move</sub></td>
</tr>
<tr>
<td><img src="docs/images/tv_menu.jpg" alt="Menu"><br><sub><b>Menu</b> over a web page</sub></td>
<td><img src="docs/images/tv_speedtest.jpg" alt="Speedtest"><br><sub><b>Speedtest</b> in progress</sub></td>
</tr>
<tr>
<td><img src="docs/images/ui_video_panel_test.png" alt="Video panel"><br><sub><b>Video remote panel</b> on the test page</sub></td>
<td><img src="docs/images/ui_voice.jpg" alt="Voice search"><br><sub><b>Voice search</b> overlay</sub></td>
</tr>
</table>

## ONDA TV

<div align="center">
<img src="docs/images/demo_ondatv_settings.gif" width="800" alt="Moving through the TV settings redrawn by ONDA TV"><br>
<sub>The TV's own settings, redrawn live. Recorded on the TCL 50Q7C; the Wi-Fi name is masked.</sub>
</div>

| | |
|---|---|
| 🏠 **Only what you chose** | Your apps in your order, plus sites from ONDA Browser. No ads, no recommendations |
| 🔌 **Inputs** | HDMI ports with the name of the connected device, a signal dot, tuner and AirPlay |
| 🎛️ **Glass settings** | The stock settings app keeps running and doing the work; ONDA TV redraws its pages on top |
| ⏻ **Home key and power-on** | A short press on Home opens ONDA TV, a long press opens Google TV's quick panel; ONDA TV returns after every power-on |
| ✖️ **Really close an app** | Hold OK → *Chiudi app* uses the system's own “Force stop” |
| 🖼️ **Icon-only tiles** | Hide the name of a site and keep just the icon |
| ↩️ **Reversible** | Google's home stays installed and reachable. Turn the service off and the TV behaves as before |

<table>
<tr>
<td><img src="docs/images/ondatv_home.jpg" alt="ONDA TV home"><br><sub><b>Home</b>: apps, pinned sites (YouTube, Speedtest) and inputs</sub></td>
<td><img src="docs/images/ondatv_menu.jpg" alt="App menu"><br><sub><b>Hold OK</b>: close, move, remove, show name</sub></td>
</tr>
<tr>
<td><img src="docs/images/ondatv_settings.jpg" alt="Settings"><br><sub><b>Settings</b> with a live preview of the next page</sub></td>
<td><img src="docs/images/ondatv_apps.jpg" alt="Installed apps"><br><sub><b>Installed apps</b>, icons included</sub></td>
</tr>
</table>

<img src="docs/images/ondatv_before_after.jpg" alt="The same settings pages before and after">

> **About the accessibility permission.** Android offers no other way to catch the Home key or read the settings screen. The service receives window events from two packages only, Google's home and the TV settings ([configuration](launcher/src/main/res/xml/home_key.xml)). It also sees the remote's keys: it uses Home and passes all the others on unchanged. Pages with a password or a text field are never redrawn. ONDA TV has no internet permission, so it cannot send anything out.

## How it fits together

<img src="docs/images/arch_system.jpg" alt="System overview of the two apps, the TV hardware and the stock system">

The two apps talk through a small `ContentProvider` and one explicit intent. The provider checks that the caller is signed with the same key, so no other app can add tiles to the home.

```mermaid
sequenceDiagram
    actor U as User
    participant B as ONDA Browser
    participant P as LinksProvider (ONDA TV)
    participant H as Home screen
    U->>B: hold OK on a favourite → pin
    B->>B: download the site icon
    B->>P: call("add", url, {name, icon, hide})
    P->>P: checkSignatures(caller)
    P-->>B: ok
    P->>H: refresh tiles
    U->>H: OK on the site
    H->>B: intent OPEN_LINK (url)
    B-->>U: site opens, signed in and ad-free
```

More: [architecture](docs/ARCHITECTURE.md) · [how the settings are redrawn](docs/ONDA-TV.md) · [data model](docs/DATA_MODEL.md)

## Results

Measured on a TCL 50Q7C (Android 14, MediaTek MT5896) with `dumpsys gfxinfo`. Method and raw data are in [PERFORMANCE.md](docs/PERFORMANCE.md).

| | Before | After |
|---|---|---|
| Browser home, 90th percentile frame | 34 ms | **20 ms** |
| Settings redraw, 99th percentile frame (recorder on) | 150 ms | **89 ms** |
| Settings redraw, median frame (normal use) | – | **12 ms** |
| Ad requests in 3 YouTube videos | 5 | **0** |

<img src="docs/images/chart_ondatv_settings.png" width="760" alt="Frame times of the settings redraw before and after the rewrite">

<a id="install"></a>
## Install

### ONDA Browser, directly on the TV (no PC)

1. Install **Downloader** by AFTVnews from the Play Store of the TV.
2. Allow it to install apps: *Settings → Apps → Security & restrictions → Unknown sources → Downloader*.
3. In Downloader type `alenhenjas.github.io/onda-tv`, press **Install ONDA Browser**, then **Install**.

<img src="docs/images/qr_install.png" width="130" align="right" alt="QR code to the install page">

From a PC, over Wi-Fi: enable *Developer options* and *USB debugging* on the TV, then run [`install-windows.bat`](install/install-windows.bat), or on macOS / Linux:

```bash
curl -fsSL https://raw.githubusercontent.com/alenhenjas/onda-tv/main/install/install.sh | bash -s -- <TV-IP>
```

### ONDA TV

ONDA TV needs its accessibility service switched on. The PC installer does everything: it installs the app, enables the service without touching the other ones, and opens the home.

- **Windows:** [`install-onda-tv-windows.bat`](install/install-onda-tv-windows.bat)
- **macOS / Linux:** [`install-onda-tv.sh`](install/install-onda-tv.sh) `<TV-IP>` (add `--remove` to undo everything)

Without a PC: install [`ONDA-TV.apk`](https://alenhenjas.github.io/onda-tv/ONDA-TV.apk) with Downloader, then enable *Settings → System → Accessibility → ONDA TV*. Some TVs do not allow this for apps installed from outside the store; in that case use the PC installer.

> ONDA TV has been tested on one model, the TCL 50Q7C. Home, inputs and shortcuts use standard Android TV APIs. The glass settings depend on the layout of the manufacturer's settings app: when a page is not recognised, the original one is shown.

The interface of both apps is in Italian; English is on the [roadmap](docs/DEVLOG.md#next).

## Build from source

Requirements: JDK 17, Android SDK 34, Python 3 (for the filter lists).

```bash
git clone https://github.com/alenhenjas/onda-tv.git
cd onda-tv
./gradlew assembleRelease            # both apps; the first run downloads and compiles the filter lists
./gradlew :launcher:assembleRelease  # ONDA TV only
```

Without a `keystore.properties` file both apps are signed with the debug key, so they still recognise each other.

## Project structure

```
onda-tv/
├── app/                          # ONDA Browser · com.onda.tv
│   └── src/main/
│       ├── java/com/onda/tv/
│       │   ├── MainActivity.java   # WebView host, modes, bridge, pointer, voice, menu
│       │   ├── AdBlocker.java      # domain matcher (258k hosts, suffix lookup)
│       │   ├── Filters.java        # URL rules + cosmetic CSS per site
│       │   ├── CursorView.java     # glass pointer drawn natively
│       │   └── TvHome.java         # client of the ONDA TV provider
│       └── assets/                 # home, menu, speedtest, nav.js, sites.js
├── launcher/                     # ONDA TV · com.onda.home
│   └── src/main/java/com/onda/home/
│       ├── HomeActivity.java       # apps, inputs, network state, actions
│       ├── HomeView.java           # the whole home, drawn on one Canvas
│       ├── Apps.java · Links.java  # installed apps, tile artwork, pinned sites
│       ├── LinksProvider.java      # receives sites from the browser (signature check)
│       ├── HomeKeyService.java     # Home key, power-on, settings events
│       ├── Skin.java · SkinView.java  # reads and redraws the TV settings
│       └── Closer.java             # full close of an app
├── tools/                        # filter compiler, chart generator
├── install/                      # installers for Windows, macOS and Linux
└── docs/                         # documentation, measurements, install page
```

## How it was built

I designed ONDA, defined every feature and behaviour, tested each build on my own TV and directed the debugging. The code was written with the help of an AI coding assistant (Claude by Anthropic) working under my direction: I describe the goal, review the result on the device and decide what changes. The [dev log](docs/DEVLOG.md) documents that process, including what went wrong.

## Support the project

ONDA is free and open source. If it makes your TV nicer to use, you can buy me a coffee:

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-003087?style=for-the-badge&logo=paypal)](https://paypal.me/AlenHenjas)

## Legal

- ONDA Browser is a general-purpose web browser and ONDA TV a general-purpose home screen. Neither is affiliated with Google, YouTube, TCL, SmartTube, or any app or site shown in the screenshots. All trademarks belong to their owners.
- The content blocker uses third-party filter lists under their own licences; see [NOTICE.md](NOTICE.md).
- You are responsible for the sites you visit and for respecting their terms and local law.

## License

Copyright © 2026 **Alen Henjas**.
Released under the [GNU General Public License v3.0](LICENSE): you may use, study, share and modify ONDA, as long as derivative works stay open under the same licence and keep this copyright notice.
