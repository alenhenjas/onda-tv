# ONDA — Data model

<img src="images/data_model.jpg" alt="Preferences, provider contract, link and settings page structures">

Everything lives on the TV. There is no ONDA account, no ONDA server and no analytics.

## 1. What is stored

```mermaid
erDiagram
    BROWSER_PREFS ||--o{ FAVOURITE : "favs (JSON)"
    BROWSER_PREFS {
        string engine "google, duckduckgo, bing"
        boolean adblock
        boolean cursor "pointer or arrows"
        boolean desktop "desktop user agent"
        boolean smarttube "open YouTube there"
        boolean intro "startup animation"
    }
    FAVOURITE {
        string url "key"
        string name
        boolean hide "icon only"
    }
    LAUNCHER_PREFS ||--o{ LINK : "links (JSON)"
    LAUNCHER_PREFS {
        string order "ids on the home, comma separated"
        boolean skin "glass settings"
    }
    LINK {
        string id "web: + UUID of the url"
        string url
        string name
        boolean hide
    }
    LINK ||--o| ICON_FILE : "files/uuid.png"
    FAVOURITE |o--o| LINK : "pinned to the TV home"
    SPEED_TEST {
        long t "timestamp"
        float dl "Mbps"
        float ul "Mbps"
        float ping "ms"
        float jit "ms"
    }
```

| Where | Owner | Content |
|---|---|---|
| `SharedPreferences("onda")` | Browser | Settings and favourites |
| WebView storage | Browser | Cookies, `localStorage`, IndexedDB of the sites; `onda_speed` keeps the last 20 speed tests |
| `SharedPreferences("home")` | ONDA TV | Tile order, pinned sites, glass settings switch |
| `files/*.png` | ONDA TV | Icons of the pinned sites |

Example of a pinned site in `links`:

```json
[{ "url": "https://www.youtube.com/tv", "name": "YouTube", "hide": true }]
```

The id is **derived from the address** (`"web:" + UUID.nameUUIDFromBytes(url)`), so adding the same site twice updates it instead of duplicating it, and both apps refer to it without exchanging ids. In `order`, an installed app is identified by its package name and a site by this id. Apps that are uninstalled stay in the list, so they return to the same place if they are installed again.

## 2. Provider contract

`content://com.onda.home.links`, through `ContentResolver.call(method, arg, extras)`:

| Method | `arg` | Extras in | Result |
|---|---|---|---|
| `list` | – | – | `links`: JSON array of addresses |
| `add` | url | `name`, `icon` (PNG bytes, optional), `hide` | `ok` |
| `remove` | url | – | `ok` |

`add` on an existing address updates name and visibility and keeps the old icon if none is sent. A caller with a different signature gets a `SecurityException`; an address that is not `http(s)` or `onda:speedtest` is ignored.

## 3. Compiled filter lists

`tools/build_filters.py` turns the public lists into five files made to be loaded fast:

| File | One line is | In memory |
|---|---|---|
| `adhosts.txt` | a domain | hash set, one lookup per label of the host |
| `net_rules.txt` | `allow/block` + `party` + tab + pattern | literal text, or a compiled regular expression |
| `cosmetic_generic.css` | selector `{display:none!important}` | a single string injected in every page |
| `cosmetic_specific.txt`, `cosmetic_exceptions.txt` | domain + tab + selector | map from domain to CSS / to exceptions |

## 4. Settings page in memory

The page read by ONDA TV exists only while it is on screen.

```mermaid
classDiagram
    class Page {
        int mode "FULL, SIDE, GUIDE"
        int window
        String title
        String next "preview on the right"
        Rect active "list with the focus"
        boolean ready
        boolean moving
        boolean secret
        Map spots "original positions"
    }
    class Row {
        Rect r
        Rect clip "list it belongs to"
        boolean focused
        boolean enabled
        String name
    }
    class El {
        int kind "TEXT IMAGE SWITCH RADIO CHECK SLIDER TOGGLE LEFT RIGHT"
        Rect r "where it is drawn"
        Rect src "where it is in the original"
        String text
        boolean on
        float frac "slider value 0..1"
        Bitmap img
    }
    Page "1" *-- "many" Row
    Page "1" *-- "many" El
    Row "1" o-- "many" El
```

Two reads are the same page, and still, when window, title and `spots` are equal. That comparison decides when an incomplete list may be shown and when it is safe to capture the icons.
