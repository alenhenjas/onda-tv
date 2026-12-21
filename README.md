<div align="center">

<img src="docs/images/logo.png" width="120" alt="ONDA logo">

# ONDA

**A fast, ad-free web browser designed for the TV remote.**
Liquid-glass interface · built-in content blocker · 4K YouTube · voice search · Apple-style pointer

[![Release](https://img.shields.io/github/v/release/alenhenjas/onda-tv?label=release&color=338ced)](https://github.com/alenhenjas/onda-tv/releases/latest)
[![Build](https://github.com/alenhenjas/onda-tv/actions/workflows/build.yml/badge.svg)](https://github.com/alenhenjas/onda-tv/actions/workflows/build.yml)
![Android TV](https://img.shields.io/badge/Android%20TV-7.0%2B-00a888)
![Java](https://img.shields.io/badge/Java-17-e76624)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-9887ef)](LICENSE)
[![Donate](https://img.shields.io/badge/PayPal-support%20the%20project-003087?logo=paypal)](https://paypal.me/AlenHenjas)

[**Download APK**](https://github.com/alenhenjas/onda-tv/releases/latest/download/ONDA.apk) ·
[Install on your TV](#install) ·
[Architecture](docs/ARCHITECTURE.md) ·
[Dev log](docs/DEVLOG.md) ·
[Performance](docs/PERFORMANCE.md) ·
[Italiano](README.it.md)

<img src="docs/images/hero.jpg" width="900" alt="ONDA home screen on a TCL Google TV">

</div>

---

## Why ONDA

Browsing on a smart TV is usually painful: the stock browsers are slow, full of ads and pop-ups, and built for a mouse that a TV does not have. ONDA is a browser for Android TV / Google TV built around three ideas:

1. **The remote is the input device.** Every screen works with the D-pad, OK and Back. On web pages a smooth glass pointer moves with the arrows, scrolls at the edges and hides itself after 3 seconds.
2. **Ads should not reach the screen.** A three-layer blocker (domains, URL rules, cosmetic CSS) built from public filter lists, plus pop-up and redirect control.
3. **It has to feel native.** 60 fps target on a mid-range TV chip, measured with `dumpsys gfxinfo` on real hardware ([results](docs/PERFORMANCE.md)).

## Features

| | |
|---|---|
| 🏠 **Glass home screen** | Search bar with live suggestions, favourites with site icons, fixed Speedtest tile, voice button |
| 🛡️ **Content blocker** | 258k blocked domains, 1.9k URL rules, 33k cosmetic rules (EasyList, HaGeZi Pro, StevenBlack) |
| 🪟 **Pop-up control** | Pop-ups opened by a click become tabs; ad pop-ups are dropped silently; cross-site redirects without a user gesture are blocked |
| ▶️ **YouTube** | Opens in [SmartTube](https://github.com/yuliskov/SmartTube) when installed (4K60 AV1 + HDR, simplified UI), otherwise the YouTube TV interface inside ONDA with ad payloads stripped |
| 🖱️ **Pointer mode** | Time-based acceleration, real touch clicks, mouse-wheel scrolling at the edges (vertical and horizontal), auto-hide after 3 s |
| ⬆️ **Arrow mode** | Spatial navigation with beam scoring, occlusion checks, scoped navigation inside menus and a glass picker for `<select>` |
| 🎬 **Universal video remote** | On any HTML5 player: OK play/pause, ←/→ seek with acceleration, ↓ opens a panel for speed, quality, audio track, subtitles, full screen |
| 🎙️ **Voice search** | Uses the TV's own Google speech service, with a glass overlay showing partial results |
| 📶 **Speedtest** | Download, upload, ping, jitter over Cloudflare's edge, with history |
| 🎞️ **Startup animation** | A 1950s TV turns into the browser globe and then into the ONDA logo — vector, 3.7 s, skippable, can be turned off |
| 🔐 **Persistent sign-in** | Cookies and storage survive restarts; Google sign-in pop-ups and cookie walls are dismissed automatically |

The interface and voice search are currently in Italian; an English UI is on the [roadmap](docs/DEVLOG.md#next).

## Demo

<div align="center">
<img src="docs/images/demo_home.gif" width="800" alt="Navigating the ONDA home with the D-pad"><br>
<sub>Home navigation with the D-pad: favourites, search bar, settings (UI recorded from the app's own assets)</sub>
</div>

## Screenshots

<table>
<tr>
<td><img src="docs/images/tv_home.jpg" alt="Home"><br><sub><b>Home</b> — real capture from a TCL 50Q7C</sub></td>
<td><img src="docs/images/tv_search_typing.jpg" alt="Search"><br><sub><b>Search</b> — suggestions while typing</sub></td>
</tr>
<tr>
<td><img src="docs/images/tv_menu.jpg" alt="Menu"><br><sub><b>Menu</b> — blurred glass over the page</sub></td>
<td><img src="docs/images/tv_speedtest.jpg" alt="Speedtest"><br><sub><b>Speedtest</b> — test in progress</sub></td>
</tr>
<tr>
<td><img src="docs/images/ui_settings.jpg" alt="Settings"><br><sub><b>Settings</b></sub></td>
<td><img src="docs/images/ui_voice.jpg" alt="Voice"><br><sub><b>Voice search</b> overlay</sub></td>
</tr>
<tr>
<td><img src="docs/images/ui_video_panel_test.png" alt="Video panel"><br><sub><b>Video remote panel</b> on the test page</sub></td>
<td><img src="docs/images/ui_select_picker_test.png" alt="Select picker"><br><sub><b>Glass picker</b> for drop-down menus</sub></td>
</tr>
</table>

<a id="install"></a>
## Install

### Option A — directly on the TV with Downloader (no PC)

1. On the TV install **Downloader** by AFTVnews from the Play Store.
2. Allow it to install apps: *Settings → Apps → Security & restrictions → Unknown sources → Downloader*.
3. Open Downloader and type:

   ```
   alenhenjas.github.io/onda-tv
   ```

4. Press the big **Install ONDA** button, then **Install** when Android asks.

> Prefer the direct file? Type `alenhenjas.github.io/onda-tv/ONDA.apk` instead.

<img src="docs/images/qr_install.png" width="140" align="right" alt="QR code to the install page">

### Option B — from a phone or PC

Scan the QR code or open **[alenhenjas.github.io/onda-tv](https://alenhenjas.github.io/onda-tv/)** and use *Send Files to TV*, a USB stick, or the PC installer below.

### Option C — one-click from a Windows PC (adb over Wi-Fi)

1. On the TV enable *Developer options* (tap *Android TV OS build* 7 times) and *USB debugging*.
2. Download [`install-windows.bat`](install/install-windows.bat) and double-click it.
3. Type the TV's IP address and confirm the prompt on the TV. The script downloads adb and the latest APK, installs and opens ONDA.

macOS / Linux: `curl -fsSL https://raw.githubusercontent.com/alenhenjas/onda-tv/main/install/install.sh | bash -s -- <TV-IP>`

### Recommended companion

For the best YouTube experience install **SmartTube** (`org.smarttube.stable`) from [its official site](https://github.com/yuliskov/SmartTube). ONDA detects it and opens YouTube there; you can switch this off in *Settings*.

## Build from source

Requirements: JDK 17, Android SDK 34, Python 3 (for the filter lists).

```bash
git clone https://github.com/alenhenjas/onda-tv.git
cd onda-tv
./gradlew assembleRelease     # downloads the filter lists and builds the blocklists on first run
```

Without a `keystore.properties` file the release build is signed with the debug key, so anyone can build and sideload it. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for how the code is organised.

## Project structure

```
onda-tv/
├── app/src/main/
│   ├── java/com/onda/tv/
│   │   ├── MainActivity.java   # WebView host, modes, bridge, pointer, voice, menu
│   │   ├── CursorView.java     # glass pointer drawn natively
│   │   ├── AdBlocker.java      # domain matcher (258k hosts, suffix lookup)
│   │   ├── Filters.java        # URL rules + cosmetic CSS per site
│   │   ├── Blur.java           # menu background blur (PixelCopy + downscale)
│   │   └── OndaWebView.java    # IME tweaks for the TV keyboard
│   └── assets/
│       ├── home/               # home, menu, speedtest (HTML/CSS/JS)
│       └── js/                 # nav.js (D-pad + video remote), sites.js, cosmetic.js
├── tools/build_filters.py      # compiles public filter lists into compact assets
├── install/                    # one-click installers (Windows, macOS/Linux)
└── docs/                       # architecture, dev log, performance, landing page
```

## Documentation

- [Architecture](docs/ARCHITECTURE.md) — components, request pipeline, input model, diagrams
- [Development log](docs/DEVLOG.md) — how ONDA was built step by step, bugs and fixes included
- [Performance](docs/PERFORMANCE.md) — frame-time measurements on real hardware

## How it was built

I designed ONDA, defined every feature and behaviour, tested each build on my own TV and directed the debugging. The code was written with the help of an AI coding assistant (Claude by Anthropic) working under my direction: I describe the goal, review the result on the device and decide what changes. The [dev log](docs/DEVLOG.md) documents that process honestly, including what went wrong.

## Support the project

ONDA is free and open source. If it makes your TV nicer to use, you can buy me a coffee:

[![Donate with PayPal](https://img.shields.io/badge/Donate-PayPal-003087?style=for-the-badge&logo=paypal)](https://paypal.me/AlenHenjas)

## Legal

- ONDA is a general-purpose web browser. It is not affiliated with Google, YouTube, TCL, SmartTube or any website. All trademarks belong to their owners.
- The content blocker uses third-party filter lists under their own licences; see [NOTICE.md](NOTICE.md).
- You are responsible for the sites you visit and for respecting their terms and local law.

## License

Copyright © 2026 **Alen Henjas**.
Released under the [GNU General Public License v3.0](LICENSE): you may use, study, share and modify ONDA, as long as derivative works stay open under the same licence and keep this copyright notice.
