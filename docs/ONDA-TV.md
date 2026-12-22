# ONDA TV — internals

ONDA TV (`com.onda.home`) is a home screen for Google TV written in plain Java: about 3,100 lines, no third-party libraries, a 0.3 MB APK. This page explains the three parts that are not obvious: becoming the home without replacing the system one, redrawing somebody else's settings, and closing an app for real.

## 1. Components

```mermaid
classDiagram
    direction LR
    class HomeActivity {
        apps, inputs, network state
        open() toggle() move() close()
    }
    class HomeView {
        one Canvas view
        focus, scroll, menu, animations
    }
    class Apps {
        installed apps, order, tile artwork
    }
    class Links {
        pinned sites, icons
    }
    class LinksProvider {
        list / add / remove
        signature check
    }
    class HomeKeyService {
        Home key, power-on
        settings events
    }
    class Skin {
        when to read, what to trust
        Page Row El
    }
    class SkinView {
        cached rows, highlight, scroll
    }
    class Closer {
        force stop behind a cover
    }
    class Panels {
        intents to stock screens
    }
    HomeActivity --> HomeView
    HomeActivity --> Apps
    HomeActivity --> Panels
    Apps --> Links
    LinksProvider --> Links
    LinksProvider ..> HomeActivity : refresh
    HomeKeyService --> Skin
    HomeKeyService --> Closer
    Skin --> SkinView
    Closer --> Skin : cover
```

## 2. Being the home without replacing it

Google TV has no setting to pick another launcher, and disabling the stock one is risky: it also provides the quick panel and the power-on flow. ONDA TV leaves it installed and steps in front of it.

```mermaid
stateDiagram-v2
    [*] --> Watching: accessibility service connected
    Watching --> OndaTV: short press on Home
    Watching --> OndaTV: Google home comes to the front
    Watching --> OndaTV: screen turns on
    Watching --> QuickPanel: long press on Home (550 ms)
    QuickPanel --> Watching: closed
    OndaTV --> GoogleHome: "Home originale di Google TV"
    GoogleHome --> OndaTV: next press on Home
    OndaTV --> Watching: an app is opened
```

- If the user opens the original home on purpose, the service leaves it alone until the next Home press.
- After an update the system can stay silent about window changes. The service changes and restores its own event mask, which makes the system announce it again.
- TCL adds its own `AUTO_START` permission. Without it the service does not return after a power cycle, so the installer grants it.

## 3. Glass settings

<img src="images/arch_skin.jpg" alt="Six steps from a remote key to the redrawn page">

Rewriting the settings would mean missing options and breaking at every system update. ONDA TV redraws them instead: the stock app stays open, receives every key and applies every change, and an opaque overlay (`TYPE_ACCESSIBILITY_OVERLAY`) shows the same items in the ONDA style.

### 3.1 Reading

The accessibility tree of `com.android.tv.settings` is walked into a `Page` made of rows and elements ([data model](DATA_MODEL.md#4-settings-page-in-memory)). There are two layouts on this TV: Google's horizontal columns and TCL's side panels.

Reading is not free. Every walk also occupies the settings app, which is busy drawing the page the user asked for. The first version read about 25 times per second and slowed down the very app it was mirroring. Now a key press schedules four reads (45, 170, 340 and 600 ms) and any two reads are at least 100 ms apart.

### 3.2 Trusting

A tree read during a scroll is wrong in ways that look like bugs in ONDA. A page is shown only if it passes these checks:

| Check | Problem it prevents |
|---|---|
| `epoch` unchanged since the read started | An old page appearing over the home after leaving the settings |
| Active column at its final position | A page caught halfway through its entrance |
| No overlapping rows | A list read while it was moving |
| No gap, no row far from its text, not suddenly shorter | A list still being filled; accepted only when two reads in a row are identical |
| No password or text field | Sensitive pages: the overlay is removed and the original is shown |

### 3.3 Drawing

```mermaid
flowchart LR
    P["Page accepted"] --> K{"Row already<br/>in cache?"}
    K -- yes --> R["reuse RenderNode"]
    K -- no --> N["record text, icon, glass<br/>into a RenderNode"]
    N --> R
    R --> F["every frame: move nodes,<br/>slide the highlight"]
    KEY["Arrow key"] --> PR["predict next row"] --> F
    P -. "confirms or corrects" .-> PR
```

- The highlight moves as soon as the key is pressed and the next read confirms it.
- A list scrolls with **one shared offset**, so two rows can never cross.
- Icons are not exposed by accessibility. They are cut from a single capture of the settings window, taken only when the page has stopped, then recoloured.

### 3.4 The bug worth remembering

Some rows vanished after fast scrolling. The reads were complete, so the fault had to be in the drawing. While the highlight covered a row, that row's node was skipped for one frame. Android discards the content of a `RenderNode` that leaves the tree, so the row came back empty. The fix is to keep every node in the tree, transparent if needed, and to record it again when `hasDisplayList()` is false.

## 4. Closing an app

Normal apps cannot stop another app. ONDA TV uses the button the system already offers.

```mermaid
sequenceDiagram
    actor U as User
    participant H as ONDA TV
    participant C as Closer
    participant S as TV settings
    U->>H: hold OK → Chiudi app
    H->>C: close(package)
    C->>C: opaque cover "Chiudo…", keys ignored
    C->>S: open the app's details page
    loop until the page is the right one
        C->>S: does it show this exact package name?
    end
    C->>S: Force stop → OK
    C->>S: is "Force stop" now disabled?
    C->>H: back to the home, cover fades out
```

Nothing is pressed until the package name is on the page, and the operation gives up after 12 seconds.

## 5. Drawing the home

`HomeView` is a single `View`. Backgrounds, shadows, glass panes and tile artwork are prepared once and uploaded to the GPU as hardware bitmaps; each frame only moves and scales them. Animations use an exponential approach based on elapsed time, so they look the same at 50, 60 or 120 Hz. The menu blur is computed once, on a 240×135 copy of the screen made with `PixelCopy`.

## 6. Permissions

| Permission | Why |
|---|---|
| Accessibility service | Home key, power-on, reading and redrawing the settings, closing apps |
| `QUERY_ALL_PACKAGES` | List the installed apps |
| `SYSTEM_ALERT_WINDOW` | Open the home from the background after power-on |
| `REQUEST_DELETE_PACKAGES` | Offer *Disinstalla* in the app menu (Android asks for confirmation) |
| `ACCESS_NETWORK_STATE` | Wi-Fi, cable or offline icon |

There is no `INTERNET` permission. The accessibility service receives window events from Google's home and the TV settings only. It sees every key of the remote, handles Home and passes the others on; they are blocked only for the few seconds in which an app is being closed.

## 7. Known limits

- Tested on one TV model, with the interface in Italian.
- The first opening of the settings after power-on shows the page outline for about a second, while the stock app starts. Later openings appear at once.
- Icons and sliders can arrive a moment after the text the first time a page is opened.
- The small help boxes next to TCL's picture settings are still the original ones.
