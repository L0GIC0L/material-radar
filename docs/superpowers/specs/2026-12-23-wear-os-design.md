# Material Radar on the wrist

An app for Wear OS 3 and later with the weather, the radar, tiles and complications. It works without the phone and
without Google Play services, so that it can stand in F-Droid like the phone app.

## Parts

| Module | What is in it |
|---|---|
| `:shared` | Everything both apps need: astronomy and units (`core`), places, services and settings (`data`), the radar (`radar`), the map (`map`), and what the look is made of: theme, sky, symbols, wording. Same package names as before. |
| `:app` | The phone app |
| `:wear` | The watch app: `io.github.l0gic0l.materialradar.wear` |

The watch app has an id of its own: its file opened on a phone by mistake would otherwise replace the phone app, and
F-Droid lists apps by their id. Without Play services there is no channel between the two, so the watch keeps its own
places and settings. Gadgetbridge, the other road to a wrist, is for watches that do not run Wear OS.

## Pages

Swiping from the left goes back, as everywhere on Wear OS. The crown scrolls, and zooms the map.

- **Weather**: one page for each place, side by side. The sky of the place fills the screen behind the temperature.
  Below it follow warnings, the way to the radar, rain in the next two hours, the next hours, the next days, details,
  and the way to places and settings.
- **Hours** (48), **Days** (14, each opens), **Warning** (in full).
- **Radar**: the map fills the screen. Its loop runs along the edge as an arc in the colors of the rain over the place,
  and can be dragged. Below: play, layers, back to the place. A tap hides or shows them, a long press asks what is
  there. The map takes every drag except those that start at the left edge, which go back.
- **Layers**: what the radar shows, station detail, forecast, map style, colors, warnings, storm tracks, lightning.
- **Places**: where one is, search by keyboard or voice, move up, remove.
- **Settings**: units, look, sky, updates, about.

## Look

Black behind everything, as Wear OS asks for, with the colors of the watch face where the watch gives them (Wear OS 6),
else an accent as on the phone. The palette is the phone's, handed on to Wear's Material 3 components.

## Tiles and complications

- Tiles: **Weather** (now and the next hours, or the worst warning), **Next days**, **Radar** (the newest picture, about
  180 km across). They are about the first place in the list, and a tap opens it.
- Complications: temperature (with the day's range), chance of rain or snow in the next 12 hours, UV index, wind.

The system asks for them, and the answer always comes at once from what is known. It covers the next hours one by one
(six on the tile, twelve in a complication, three days on the tile of the days), so that they stay right without waking
the app; a forecast older than two hours says so. When what is known is older than the chosen interval, a job fetches the
weather and then has them drawn again; the radar tile does the same after ten minutes. Nothing is fetched while neither
is in use and the app is closed.

How many hours and days fit follows from the round edge and the size of the letters. The radar tile names all its
sources, on a small watch in two lines or three, and has dark letters on the light map. The pictures (the sky, the
symbols, the map with the rain) are drawn by the app and sent along: about 20 kB for the weather, 10 to 50 kB for the
radar.

## Left out

Notifications (those of the phone app show on the watch anyway), handing places over from the phone, and the overlays
that are too fine for a watch: they stay on the phone.
