# ONDA — Architecture

ONDA is made of two independent Android TV apps in one repository:

- **ONDA Browser** (`app/`, `com.onda.tv`), covered by sections 1 to 9 of this page;
- **ONDA TV** (`launcher/`, `com.onda.home`), the home screen, with its own page: [ONDA TV internals](ONDA-TV.md).

<img src="images/arch_system.jpg" alt="System overview: hardware, the two apps and the stock system">

Section 10 describes how the two apps talk to each other. What each one stores is in the [data model](DATA_MODEL.md).

ONDA Browser is a single-activity Android TV app. A native Java shell hosts one `WebView` (plus child WebViews for pop-up tabs) and talks to JavaScript injected into every page through a small bridge. The UI of the app itself (home, menu, speedtest) is also HTML, served from the APK through `WebViewAssetLoader`.

## 1. Component map

```mermaid
flowchart LR
    subgraph Native["Native layer (Java)"]
        MA["MainActivity<br/>modes · navigation · bridge"]
        CV["CursorView<br/>glass pointer"]
        AB["AdBlocker<br/>258k domains"]
        FI["Filters<br/>URL rules + cosmetic CSS"]
        BL["Blur<br/>menu backdrop"]
        VR["Voice<br/>SpeechRecognizer"]
    end
    subgraph Web["Web layer (assets)"]
        HOME["home/index.html<br/>home.js · glass.css"]
        MENU["home/menu.html"]
        ST["home/speedtest.html"]
        NAV["js/nav.js<br/>D-pad + video remote"]
        SITES["js/sites.js<br/>YouTube, consent, Google pop-ups"]
        COS["js/cosmetic.js"]
    end
    EXT["SmartTube<br/>(optional)"]
    GOO["Google speech service<br/>(on the TV)"]

    MA -- "loads" --> HOME
    MA -- "overlay" --> MENU
    MA -- "document-start scripts" --> NAV & SITES & COS
    NAV & SITES & COS & HOME -- "OndaBridge" --> MA
    MA --> CV
    MA -- "shouldInterceptRequest" --> AB & FI
    MA --> BL
    MA --> VR --> GOO
    MA -- "intent" --> EXT
```

| Component | Size | Responsibility |
|---|---|---|
| `MainActivity.java` | ~1,500 lines | Navigation modes, URL routing, WebView clients, bridge, pointer loop, menu overlay, voice |
| `CursorView.java` | small | Draws the glass pointer, hotspot, press animation |
| `AdBlocker.java` | small | Loads the domain list off the UI thread; suffix lookup per request |
| `Filters.java` | small | Path rules and per-host cosmetic CSS |
| `TvHome.java` | small | Adds, removes and lists the sites pinned to the ONDA TV home |
| `nav.js` | ~43 KB | Spatial navigation, scopes, `<select>` picker, universal video remote |
| `sites.js` | — | YouTube ad-payload pruning, account/guest skip, Google pop-up and consent handling |
| `tools/build_filters.py` | — | Compiles upstream filter lists into the three asset files at build time |

## 2. Navigation modes

The activity is always in exactly one mode; the mode decides who gets the remote's keys.

```mermaid
stateDiagram-v2
    [*] --> HOME
    HOME --> YT: open youtube.com
    HOME --> WEB: search / favourite / URL
    YT --> HOME: Back at top
    WEB --> HOME: Back with no history
    WEB --> WEB: link, tab
    YT --> SmartTube: SmartTube installed
    state WEB {
        [*] --> Pointer
        Pointer --> Arrows: setting "Frecce"
        Arrows --> Pointer: setting "Cursore"
        Pointer --> VideoRemote: page in full screen
        VideoRemote --> Pointer: leave full screen
    }
```

- **HOME** — keys go to the home page's own focus engine (`home.js`).
- **YT** — YouTube TV (`youtube.com/tv`) with a TV user agent, so YouTube serves its own remote-friendly UI. If SmartTube is installed ONDA hands the URL over by intent instead.
- **WEB** — any other site. The user chooses the *pointer* (default) or *arrow* navigation in Settings. When a video goes full screen, `nav.js` reports it through `videoMode` and the keys go to the video remote.

## 3. Request pipeline

Every network request of every frame passes through `shouldInterceptRequest`.

```mermaid
flowchart TD
    R["Request from page"] --> A{"appassets host?"}
    A -- yes --> L["WebViewAssetLoader<br/>serve from APK"]
    A -- no --> B{"Blocker on?"}
    B -- no --> N["Network"]
    B -- yes --> D{"Host or parent<br/>in 258k domain set?"}
    D -- yes --> X["Empty response<br/>(request never leaves the TV)"]
    D -- no --> U{"URL matches one of<br/>1,918 path rules?"}
    U -- yes --> X
    U -- no --> N
    N --> P["Page loads"]
    P --> C["cosmetic.js asks bridge<br/>cosmetic(host)"]
    C --> S["Generic + site CSS injected<br/>(display:none)"]
```

The domain matcher walks the host from the most specific label upward (`a.b.ads.example.com` → `b.ads.example.com` → `ads.example.com` …), so one hash lookup per label is enough and no regular expressions run on the hot path.

## 4. Pop-ups and redirects

```mermaid
flowchart TD
    W["window.open / target=_blank"] --> G{"Created by a user gesture?"}
    G -- no --> DROP["Dropped silently"]
    G -- yes --> T["Child WebView created"]
    T --> H{"First URL is an ad domain?"}
    H -- yes --> DROP
    H -- no --> TAB["Shown as a tab<br/>(Back closes it)"]

    NAV["Top-frame navigation"] --> SAME{"Same site?"}
    SAME -- yes --> OK["Allowed"]
    SAME -- no --> AD{"Target is an ad domain?"}
    AD -- yes --> BLOCKAD["Blocked + short toast"]
    AD -- no --> GEST{"User gesture, server redirect,<br/>OK pressed < 8 s ago,<br/>login flow or recent site?"}
    GEST -- yes --> OK
    GEST -- no --> BLOCK["Blocked (redirect without gesture)"]
```

The first version blocked every pop-up and many sign-in flows broke; the gesture-based rule above is what replaced it (see the [dev log](DEVLOG.md)).

## 5. Pointer pipeline

```mermaid
sequenceDiagram
    participant R as Remote (D-pad)
    participant A as MainActivity
    participant C as Choreographer
    participant V as CursorView
    participant W as WebView
    R->>A: KEY_DOWN (arrow)
    A->>C: start frame loop
    loop every vsync
        C->>A: doFrame(t)
        A->>A: speed = 140 dp/s for 0.25 s, then up to 1200 dp/s, step = speed·dt
        A->>V: moveTo(x, y)
        A->>W: MotionEvent HOVER_MOVE
        alt pointer at an edge
            A->>W: ACTION_SCROLL (wheel) up/down/left/right
        end
    end
    R->>A: KEY_UP
    R->>A: OK
    A->>W: DOWN + UP touch at hotspot
    Note over A,V: 3 s without input → pointer fades out,<br/>next arrow shows it at the same spot
```

Speed is computed from elapsed frame time rather than per frame, so a dropped frame does not slow the pointer down.

## 6. Key handling priority

```mermaid
flowchart LR
    K["Key event"] --> M{"Menu open?"} -- yes --> MENU["menu.html"]
    M -- no --> V{"Voice overlay?"} -- yes --> VOICE["cancel / ignore"]
    V -- no --> F{"Video full screen?"} -- yes --> VR["nav.js video remote"]
    F -- no --> MODE{"Mode"}
    MODE -- HOME --> HJ["home.js"]
    MODE -- YT --> YTK["YouTube TV app"]
    MODE -- WEB/pointer --> PTR["native pointer"]
    MODE -- WEB/arrows --> SN["nav.js spatial nav"]
```

`Back` is resolved in order: menu (its own sub-pages first) → native full-screen video → pop-up tab (its history, then close) → the page (picker, video panel, history) → home. On the home screen a second Back within 2 s exits. A long press on Back opens the menu from anywhere.

## 7. Spatial navigation (arrow mode)

`nav.js` collects focusable elements in the current *scope* (the page, or an open menu/dialog), then scores each candidate in the arrow's direction:

- candidates must be in the half-plane of the direction and visible (an `elementFromPoint` probe rejects ones covered by overlays);
- a *beam* rule: candidates that overlap the current element on the perpendicular axis always win over those that do not;
- inside each group the score is `primary distance + 3 × gap + k × centre offset` (k = 0.05 in the beam, 0.4 outside, where the primary distance also weighs 1.5×);
- the six best candidates are probed in order and the first one that is not covered wins.

`<select>` elements open a glass picker drawn in a shadow root, so it looks the same on every site and never opens the native Android dialog.

## 8. Universal video remote

When a `<video>` is playing in (pseudo-)full screen, `nav.js` takes over the keys:

| Key | Action |
|---|---|
| OK | Play / pause |
| ← / → | Seek ±10 s; repeated presses step up to 30 s and then 60 s |
| ↓ | Panel: speed, quality, audio track, subtitles, full screen, site controls |
| ↑ | Back to the pointer |
| Back | Close panel, then leave full screen |

Quality and audio tracks are read from hls.js, JW Player and Video.js when the page uses them; subtitles from `video.textTracks`.

## 9. Build pipeline

```mermaid
flowchart LR
    E["EasyList"] --> PY
    H["HaGeZi Pro"] --> PY
    SB["StevenBlack hosts"] --> PY
    PY["tools/build_filters.py"] --> A1["adhosts.txt<br/>258,320 domains"]
    PY --> A2["net_rules.txt<br/>1,918 rules"]
    PY --> A3["cosmetic_generic.css<br/>13,457 selectors"]
    PY --> A4["cosmetic_specific.txt<br/>19,439 rules"]
    A1 & A2 & A3 & A4 --> G["Gradle assembleRelease"]
    G --> APK["ONDA.apk (browser)"]
    G --> APK2["ONDA-TV.apk (home, no filter lists)"]
```

The generated files are not committed: the Gradle task `buildFilters` regenerates them on the first build, so every release ships the current lists.

## 10. Browser ↔ TV home

```mermaid
flowchart LR
    subgraph B["ONDA Browser"]
        F["favourite"] --> T["TvHome<br/>downloads the icon"]
        O["MainActivity<br/>OPEN_LINK"]
    end
    subgraph L["ONDA TV"]
        P{"LinksProvider<br/>same signature?"}
        S["links + icon on disk"]
        H["tile on the home"]
    end
    T -- "call add / remove / list" --> P
    P -- no --> X["SecurityException"]
    P -- yes --> S --> H
    H -- "explicit intent + url" --> O
```

Design choices:

- **A provider with `call()` instead of a broadcast.** The browser gets an answer, so it can say whether the site was really added, and `list` shows the right menu entry (*add* or *remove*).
- **Signature check in code.** The provider is exported because the two apps are different packages. `checkSignatures` on the caller's uid makes it usable only by apps signed with my key.
- **The link opens inside the browser.** Content blocking, pop-up control and sign-ins are the browser's, so a pinned site behaves exactly like one opened from its favourites. Reopening the same link resumes where it was; Back on its first page returns to the TV home.
- **Only `http(s)` addresses and `onda:speedtest`** are accepted on both sides.

If ONDA TV is not installed the call fails silently and the browser hides the option.
