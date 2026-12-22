# Changelog

The repository contains two apps with their own version numbers: [ONDA TV](#onda-tv) and [ONDA Browser](#onda-browser).

# ONDA TV

## ONDA TV 1.3.0 — 2026-12-22

First public release.

- Settings redraw rewritten: no more overlapping rows, missing rows, half-loaded pages or old pages over the home.
- The settings tree is read a few times after each key press instead of about 25 times per second, so the original app is not slowed down.
- Rows are recorded once and then only moved; the highlight reacts immediately to the key.
- From the second time, the settings appear at once with the last known content.

## ONDA TV 1.2.0 — 2026-12-21

- New: the TV settings are shown in the ONDA style, redrawn over the original app. Can be turned off from *Tutte le app*.
- New: *Chiudi app* closes an app completely with the system's “Force stop”.
- New: ONDA TV reopens after every power-on.
- New: pinned sites can show the icon only.
- The app is now called **ONDA TV**.

## ONDA TV 1.1.0 — 2026-12-21

- New: sites pinned from ONDA Browser, with their icon. Accepted only from apps signed with the same key.

## ONDA TV 1.0.0 — 2026-12-21

- Home screen with chosen apps, HDMI inputs with device name and signal state, tuner, clock, network and shortcuts to settings and quick panel.
- The Home key opens ONDA TV; Google's home stays installed and reachable.

# ONDA Browser

## 1.3.0 — 2026-12-21

- The app is now called **ONDA Browser**, to tell it apart from **ONDA TV**, the companion home screen.
- New: favourites can hide their name and show the icon only (long-press OK → *Hide name*, or leave the name empty). The shortcut on the TV home follows the same choice.

## 1.2.0 — 2026-12-21

- New: long-press OK on a favourite (or on Speedtest) to open its options, including *Add to TV home* when the companion launcher ONDA TV is installed. The shortcut opens the site inside ONDA, so content blocking, pop-up control and saved sign-ins are exactly the same.
- YouTube: sponsored tiles are now removed from the feeds (home, search, suggestions, Shorts), not only from the player.
- Back from the first page of a shortcut returns to the TV home; reopening the same shortcut resumes where you left off.

## 1.1.0 — 2026-12-21

- New: startup animation. A 1950s TV switches on, its screen turns into the browser globe, a pointer clicks it, waves ripple out and the ONDA logo appears (about 3.7 s). Built in HTML/CSS/SVG with the Web Animations API (no video file, sharp at any resolution); only transforms, opacity and strokes are animated, so it stays smooth on TV chips.
- Any key skips it; it can be turned off in *Settings → Startup animation*. It plays only on a cold start, never when returning to the home.

## 1.0.3 — 2026-12-16

- Fix: long-press Back → Home sometimes stayed on the website or on YouTube. Keys pressed while the menu was still preparing its blurred background were later overridden by the menu's initial focus (on "Back"), so OK triggered "Back" instead of "Home". The menu is now initialised before the background is captured, so every key reaches it in order.

## 1.0.2 — 2026-12-16

- Fix: back on the home screen, pressing OK could open the tile that sat under the (now invisible) website pointer instead of the one selected with the remote. The pointer is now fully disabled outside websites: no clicks or hover reach the home, the OK press in progress is cancelled when the mode changes, and the home ignores any pointer/touch click.

## 1.0.1 — 2026-12-16

- Pointer: slower and more precise. Each key press starts with 0.25 s at 140 dp/s, then accelerates gently up to 1,200 dp/s (was 260 → 1,500 dp/s). Corrections no longer overshoot small buttons.

## 1.0.0 — 2026-12-16

First public release.

- Glass home screen with search, live suggestions, favourites, voice search and Speedtest tile
- Three-layer content blocker (258k domains, 1.9k URL rules, 33k cosmetic rules) and gesture-based pop-up / redirect control
- YouTube: SmartTube hand-off (4K60 AV1 + HDR) or YouTube TV inside ONDA with ad payloads stripped
- Apple-style pointer on websites (time-based acceleration, edge scrolling, auto-hide) and optional arrow navigation
- Universal video remote for HTML5 players (seek, speed, quality, audio, subtitles)
- Persistent sign-in; Google sign-in pop-ups and cookie walls dismissed automatically
- One-click installers and Downloader install page
