# ONDA — Development log

*Alen Henjas — December 2026*

This is the story of how ONDA went from an idea to an app I use every day on my TV, written as it happened: what I wanted, what broke, how I found out and what I changed. The code was written with an AI coding assistant under my direction; the testing, the decisions and every "this is not good enough yet" came from me sitting in front of the TV with the remote.

**Test device:** TCL 50Q7C · Google TV · Android 14 · MediaTek MT5896 · panel 3840×2160, UI 1920×1080 at 320 dpi.
**Setup:** builds were installed over Wi-Fi with `adb`, driven from my Windows PC through a small PowerShell bridge script, so every change could be tested on the real TV within a minute.

---

## Stage 0 — The problem

The browsers available on my TV were slow, covered in ads and pop-ups, and designed for a mouse. I wanted something that felt like the YouTube app: move with the arrows, press OK, done.

The first idea (working title *STREAMITY*) was a wrapper for a single website. I quickly widened it: if the navigation and blocking work well, they should work on **any** site. That became a general-purpose browser, first called **BROWSY**, then **ONDA** ("wave" in Italian) once I designed the logo.

## Stage 1 — Skeleton: WebView, home, blocker

**Goal:** full-screen browser that starts on a home screen with a search bar and favourites, and blocks ads from the first request.

- One activity hosting a `WebView` (`androidx.webkit`). The home, menu and speedtest are local HTML pages served from the APK through `WebViewAssetLoader`, so they load instantly and offline.
- Scripts are injected at document start in **every frame** (`addDocumentStartJavaScript`), so the blocker and the navigation work inside iframes too.
- The blocker started as a domain list checked in `shouldInterceptRequest`.

**Design decision:** liquid-glass look (translucent panels, blur, soft highlights) inspired by Apple's recent design language, with the Inter typeface bundled in the APK.

## Stage 2 — A blocker that behaves like Brave

**Requirement I set:** no ads, no pop-ups, no new pages opening by themselves, on normal sites and on YouTube.

What I ended up with is three layers, compiled at build time by `tools/build_filters.py`:

| Layer | Source | Rules |
|---|---|---|
| Domains | HaGeZi Pro, StevenBlack, EasyList `||domain^` | 258,320 |
| URL / path rules | EasyList | 1,918 |
| Cosmetic hiding | EasyList (generic `#id` / `.class` + site-specific) | 13,457 + 19,439 |

On YouTube, blocking requests is not enough because ads arrive inside the same JSON as the video. `sites.js` prunes `adPlacements`, `playerAds` and `adSlots` from the player responses before the player reads them. Measured result: **5 ad requests across 3 test videos before, 0 after.**

### Bug: "I can't continue on some sites"

The first pop-up rule blocked **everything**. Sign-in windows, "open in new tab" links and some players stopped working.

**Fix:** pop-ups are now judged by intent, not blocked blindly:
- a pop-up created by my click opens as a *tab* (a child WebView; Back closes it);
- a pop-up whose first URL is an ad domain is dropped silently;
- a top-level jump to another site is allowed if it comes from a click, a server redirect, an OK press in the last 8 seconds, a login flow or a site I visited recently. Only automatic jumps without any gesture are blocked.

I also added EasyList's pop-up list so the common pop-under networks never load at all.

## Stage 3 — Signing in once, forever

**Requirement:** sign in to Google/YouTube/Twitch once and never again, and never see the "Sign in with Google" pop-up on random sites.

- Cookies, `localStorage` and IndexedDB persist across restarts (no incognito-style clearing).
- `sites.js` dismisses Google One Tap / sign-in prompts and rejects cookie-consent walls automatically; a `SOCS` consent cookie is pre-set for Google domains.
- YouTube TV: the "who's watching?" step picks the already-linked account, or continues as guest, without asking.

## Stage 4 — Speedtest tile

**Requirement:** a fixed tile on the home, Ookla-style, based on my location.

Built as a local page that measures against Cloudflare's speed endpoints: latency and jitter, then parallel download and upload streams, with a live gauge, a throughput sparkline and a history of past tests. The server and location come from Cloudflare's `/meta` endpoint (requested from Java with the right `Referer`, because the browser request was rejected).

## Stage 5 — Getting it on the TV

- Enabled developer options and network debugging on the TV.
- I could not find the IP in the menus, so it was found by scanning the local network from the PC.
- The first pairing prompt on the TV was cancelled by mistake; a `disconnect` + `connect` made it appear again.
- From then on every build went: compile → `adb install -r` → test on the TV → read `logcat` / screenshots → fix.

## Stage 6 — 4K YouTube

**Question I asked:** is there really no way to get 4K?

The YouTube TV web interface inside a WebView is limited to what the WebView's player negotiates. The TV's chip decodes AV1 and VP9 in hardware up to 8K, so the bottleneck was the client, not the TV.

**Decision:** if **SmartTube** is installed, ONDA hands YouTube links to it by intent; otherwise it keeps using YouTube TV inside ONDA. I configured SmartTube over adb:

- side menu reduced to Home, Subscriptions, History, Playlists (Shorts hidden);
- dark blue theme, automatic frame-rate switching on;
- video preset **4K · 60 fps · AV1 + HDR**;
- player buttons reduced to speed, subtitles, play/pause, next, previous, advanced settings.

**Verified on the TV** with SmartTube's stats overlay: 3840×2160 @ 60, AV1 decoded by `c2.mtk.av1.decoder` (hardware), about 26 Mbps.

## Stage 7 — Voice search

### Bug: a system chooser appeared instead of the microphone

`RecognizerIntent` opened a chooser between Google and a TTS app.

**Fix 1:** target the TV's Google speech package directly — the chooser disappeared, but the result came back through a full-screen system UI.
**Fix 2 (final):** use `SpeechRecognizer` bound to the TV's recognition service, and draw my own glass overlay with partial results while I speak. `RecognizerIntent` remains as a fallback on TVs without that service. Verified: the audio is captured and the query fills the search bar.

## Stage 8 — Typing

### Bug: text invisible while typing

With the on-screen keyboard open, the characters I typed did not appear in the search field until I closed it.

**Cause:** the WebView took focus back after the keyboard opened, so the input connection pointed at the wrong view.
**Fix:** re-focus the field after the WebView has focus and restart the input connection. Verified on the TV by typing a query through `adb shell input text`.

## Stage 9 — Crash when opening a new tab

**Symptom:** some links that open a new window closed the app.

**Diagnosis** from the crash log on the TV:
`A WebView method was called on thread 'ThreadPoolForeg'` in the child WebView's `shouldInterceptRequest`.

**Cause:** the pop-up tab's request filter called `getUrl()` on the WebView from the network thread, which Android forbids.
**Fix:** the tab keeps its current host in a `volatile` field updated in `onPageStarted`, the filter reads that field, and the whole interceptor is wrapped in a `try/catch` so a single bad request can never take the app down. Verified: no crash after re-testing the same links.

## Stage 10 — Navigation on any site

Making the D-pad work on arbitrary websites was the hardest part.

### 10a. Spatial navigation (arrow mode)

`nav.js` finds the next element in the arrow's direction with a *beam* rule (prefer what is aligned with the current element) and an occlusion test, so it does not jump to elements hidden under overlays.

### 10b. Bug: drop-down menus could not be used

Season / episode selectors and other `<select>`s either opened the native Android dialog or trapped the focus.

**Fix:** navigation *scopes* (when a menu or dialog is open, the arrows stay inside it) and a glass picker drawn in a shadow DOM for `<select>`. Back closes the picker before anything else.

### 10c. Universal video remote

On sites with custom players, pause, seek, quality and language were unreachable with arrows.

**Fix:** when a video is full screen, the keys go to a remote built into `nav.js`: OK play/pause, ←/→ seek (10 s, stepping up to 30 s and 60 s on repeated presses), ↓ opens a panel with speed, quality and audio track (read from hls.js, JW Player and Video.js), subtitles, native full screen and the site's own controls. Tested on a cross-origin iframe player: speed 1.5×, subtitles on, Back closes the panel.

### 10d. Decision: bring back a pointer

Even with all that, some sites were still awkward with arrows only, and I could not scroll freely past the search bar on some pages. I decided:

- **YouTube stays as it is** (TV interface, arrows);
- **on websites, a modern Apple-style pointer**: a glass circle drawn natively (`CursorView`), not a mouse arrow.

The pointer:
- moves on a `Choreographer` loop; speed is based on elapsed time, so it is precise for small moves and still crosses the screen quickly (tuned again in 1.0.1, see Stage 13);
- sends real hover events, so menus that open on hover work;
- at the edges it sends mouse-wheel events, which scroll the page **and** horizontal carousels or inner panels;
- clicks with a real touch event at its hotspot;
- fades out after 3 s without input and reappears in the same place.

Arrow navigation stays available as a setting for people who prefer it.

## Stage 11 — Speed and smoothness

**Requirement I set:** every movement, including on the home, must be faster and smoother.

I measured the home with `dumpsys gfxinfo` (10 D-pad moves per run) and changed one thing at a time:

| Step | Median | 90th pct |
|---|---|---|
| Baseline (live blur, large shadows) | 30 ms | 34 ms |
| Smaller shadows, no `drop-shadow` filters | 20 ms | 32 ms |
| Experiment: removed `will-change` layers | 32 ms | **77 ms** ❌ |
| Layers restored (1.0.0) | **19 ms** | **20 ms** |

The failed experiment was useful: without compositor layers every focus change repainted the glass panels, so I put them back. Details and charts are in [PERFORMANCE.md](PERFORMANCE.md).

Other fixes in this stage:
- **Removed the WebView's hardware layer** (`setLayerType(HARDWARE)`): it forced a copy of every video frame and caused stutter on video.
- **Removed off-screen pre-raster**, kept a high renderer priority.
- **Bug:** the home background did not show — the `body` background covered the `z-index:-1` layer. Moved the background to `html`.
- The video panel no longer uses `backdrop-filter` (too expensive over a playing video).

## Stage 12 — Release

- Clean repository with a reproducible build: the filter lists are downloaded and compiled by Gradle on the first build, never committed.
- Release APK signed with my own key (RSA 4096) — `CN=Alen Henjas, OU=ONDA, L=Modena, C=IT`.
- One-click installers for Windows and macOS/Linux, and an install page reachable from the TV with the Downloader app.

## Stage 13 — 1.0.1: a calmer pointer

After a day of real use on two devices (the TCL TV and a Xiaomi TV Box S, where I installed ONDA through Downloader from the public install page to test the whole release path), one problem stood out: **the pointer was too fast**. It overshot small buttons and I had to go up and down several times to land on them.

**Cause:** the pointer started at 260 dp/s and accelerated by 2,400 dp/s every second, so even a short press travelled far; and the acceleration kept running when I changed direction, so corrections were as fast as the original move.

**Fix:**
- the first 0.25 s of every key press now runs at a constant 140 dp/s, slow enough for pixel-level aiming;
- after that it accelerates more gently (1,800 dp/s²) up to 1,200 dp/s, so crossing the screen takes about 1.3 s instead of 0.7 s;
- every new key press restarts the slow phase, so short corrections stay precise.

## Stage 14 — 1.0.2: a pointer that stays out of the home

**Bug (found on the Xiaomi box):** if the website pointer happened to stop exactly where a home tile is (for example Speedtest), then after going back to the home screen pressing OK on YouTube could open Speedtest instead.

**Cause:** the pointer is hidden on the home, but the WebView still remembered the last mouse position, and a click synthesised by the pointer could still reach the page in some timing windows (an OK pressed on a website and released after the switch to the home).

**Fix, in three layers:**
- every pointer click is refused unless the pointer is active (websites only), and an OK press is ignored if the mode changed while the button was down;
- when the pointer turns off, its movement stops and a mouse "exit" event moves the WebView's pointer off the page;
- the home and speedtest pages ignore every real pointer/touch click and accept only the clicks generated by the remote's focus system.

**Verified on the Xiaomi:** pointer parked over the Speedtest tile, back to the home, OK → the selected item opened, not Speedtest.

## Stage 15 — 1.0.3: the menu's "Home" button

**Bug (Xiaomi box, already seen once on YouTube):** long-press Back, move to **Home**, press OK → the app stayed on the website or on YouTube.

**Cause:** a race. The menu opens in two steps: the app captures and blurs the screen (asynchronous, slower on the Xiaomi), then initialises the menu and puts the focus on "Back". Arrow presses made during the capture moved the focus, and then the late initialisation moved it back to "Back" — so OK executed "Back" (one step back in the site, or inside YouTube) instead of "Home".

**Fix:** the menu is initialised immediately when it opens, before the screen capture. JavaScript calls to the same WebView run in order, so every key pressed afterwards is applied to an already-initialised menu.

**Verified on the Xiaomi:** from YouTube, menu + left + OK sent in one burst → back on the home.

## Stage 16 — 1.1.0: a startup animation

**Idea:** open the app with a short story of what ONDA is — from the old TV to the web, on the TV.

**Choice of technique:** I considered an AI-generated video, but a video would be a fixed-resolution file, heavier to decode on a TV chip and impossible to keep in the exact style of the app. I built it instead as code in the home page: HTML/CSS for the TV and the glass elements, SVG for the globe lines and the pointer, and the Web Animations API for the timeline. It is vector-sharp at 4K, weighs a few KB, and uses only cheap-to-composite properties.

**Storyboard (3.7 s):** the TV fades in → the CRT switches on (a horizontal line that opens to full screen, then a short flicker) → the cabinet dissolves while the screen morphs into a circle → the globe lines draw themselves → a browser pointer flies in and clicks → three waves ripple out (*onda* means wave) → the globe shrinks into the ONDA logo and the wordmark slides in → fade to the home.

**Details:**
- one animation per element over the whole timeline, so seeking to any instant is exact; a preview mode (`index.html?intro=preview`) exposes a seek function used to record the preview frame by frame;
- the app adds `?intro=1` only on a cold start, and the page removes it from the history, so going back to the home never replays it;
- any remote key skips it, and *Settings → Startup animation* turns it off.

<p align="center"><img src="images/intro.gif" width="720" alt="ONDA startup animation"></p>

## What I learned

- **Measure on the real device.** Effects that look free on a laptop (blur, shadows) cost a lot on a TV chip, and removing something "obviously expensive" made it worse.
- **Threads matter.** A single WebView call from the wrong thread was enough to crash the app on one specific kind of link.
- **Blocking is about intent.** Blocking all pop-ups is easy and breaks the web; telling a user's click from an automatic redirect is what makes it usable.
- **The remote is not a mouse.** The best input model depends on the site: TV interfaces want arrows, the open web wants a pointer.

## Next

- [ ] English interface (the UI and voice language are Italian for now)
- [ ] Tabs overview and bookmarks editor on the TV
- [ ] Automatic filter-list updates without a new release
- [ ] Test on more devices (Chromecast with Google TV, NVIDIA Shield, Fire TV)
