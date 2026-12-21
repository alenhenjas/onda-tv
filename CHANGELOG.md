# Changelog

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
