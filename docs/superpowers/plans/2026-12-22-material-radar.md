# Material Radar implementation plan

**Goal:** the app described in the design, built, tested and installable.
**Spec:** `docs/superpowers/specs/2026-12-22-material-radar-design.md`
**Method:** built inline, a failing test first for everything that computes; the whole suite and lint before each commit.

## Global constraints

minSdk 26 · targetSdk 36 · compileSdk 37 · Java 17 · no Google services · no keys · generic User-Agent without
personal data · American spelling in the app · every network failure keeps the last good data on screen.

## Tasks

- [x] 1. Scaffold: Gradle, manifest, theme, motion, effects, expressive parts from Classy Calc. *Done when an empty app builds and its screenshot matches the theme.*
- [x] 2. `core`: units, weather codes, sun and moon, projection. *Tests: conversions, code table, NOAA sunrise values, tile round trips.*
- [x] 3. `data`: Open-Meteo, air quality, geocoding, NWS alerts, places, preferences, state file, cache. *Tests on recorded responses; damaged files fall back; unknown values are ignored.*
- [x] 4. Words and scores: against yesterday, rain soon, briefing, activities. *Tests per rule.*
- [x] 5. Weather page and its cards; screenshots folded, unfolded, book, tabletop, light and dark.
- [x] 6. `radar`: color tables to values, palettes, windows, sources, timeline, player. *Tests on recorded tiles; NOAA and IEM must agree on the same storm.*
- [x] 7. Map screen: style from the theme, timeline, layers, station mode, wind, tap to read, time machine.
- [x] 8. Overlays. *Tests on recorded feeds, including the coded front bulletin.*
- [x] 9. Places and settings with search, previews, presets and backup.
- [x] 10. Background refresh, notifications, widgets. *Tests: what is sent when, never twice, quiet hours.*
- [ ] 11. CI, emulator QA, README, listing, icon, draft PR, APK.

## Review focus

- No network, slow network or one source down: old data stays, the message is short, nothing crashes.
- A place in another time zone: days, hours and the sky follow the place, not the phone.
- Folding and turning in the middle of playing, searching or dragging: nothing is lost.
- Midnight, daylight saving changes and polar days: no missing or doubled hours, no crash without a sunrise.
- Largest font, TalkBack and "Remove animations": everything can be read and reached.
