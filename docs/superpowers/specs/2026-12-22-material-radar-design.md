# Material Radar: design

A Material You weather app for phones and foldables with a full weather radar, in the look of
Classy Calc: expressive shapes, tonal stacks, springs, and settings that change all of it.

Asked for: Material You, foldable support, radar akin to MyRadar, colors, animations and settings akin to
Classy Calc, a full two-week forecast, several places, background updates, and any further features at the
author's discretion. No approval gates; this file records the decisions.

## Rules

- No account, key, ads or tracking. Every source is free and needs no sign-up; the app talks to them directly.
- The phone's position is used only after the person taps "Use my location". Coordinates sent to weather
  services are rounded to about 1 km.
- Every screen says how old its data is, and the last forecast can be read offline.
- Weather alerts can be late. The app says so and never presents itself as a replacement for the phone's
  own emergency alerts.
- Color never carries meaning alone: alerts have an icon and a name, the radar has a legend, a tap reads the value.
- minSdk 26, targetSdk 36. English. GPL-3.0.

## Sources

| What | From | Notes |
|---|---|---|
| Forecast (16 days, hourly, 15-minute rain), air quality, place search | Open-Meteo | non-commercial, under 10,000 calls a day, CC BY 4.0 |
| US warnings for a place | api.weather.gov | full text |
| US radar mosaic and precipitation type | NOAA MRMS over WMS | about every 2 minutes, 2 hours |
| Single stations: reflectivity, velocity, hydrometeors, rain totals | NOAA NEXRAD over WMS | lowest tilt only |
| Radar ahead, rain/snow/ice, 18 hours | HRRR through Iowa Environmental Mesonet (IEM) | 15-minute steps |
| Past radar back to 2011 | IEM composite archive | 5-minute steps |
| Radar elsewhere | RainViewer | personal use, 10-minute steps, up to zoom 7 |
| Satellite, lightning | NOAA nowCOAST | US |
| Warning areas, storm cells, storm reports | IEM | US |
| Severe weather outlook | NOAA SPC | US |
| Fronts | NOAA WPC coded bulletin | North America |
| Hurricanes | NOAA NHC | Atlantic, East and Central Pacific |
| Earthquakes / wildfires | USGS / NIFC | world / US |
| Wind field | NCEP GFS through PacIOOS ERDDAP | world |
| Airport observations, SIGMETs | aviationweather.gov | world / US |
| Map | OpenFreeMap (OpenStreetMap), USGS imagery and topo | |

## Structure

One Gradle module, `com.l0gic0l.materialradar`, layered by package:

- `core` – plain Kotlin: units, sun and moon, weather codes, map projection.
- `data` – models, one client per source, places, preferences, the state file and the forecast cache.
- `radar` – color tables, value grids, palettes, frame sources, timeline and player.
- `map` – the MapLibre style made from the theme, and overlay parsing.
- `ui` – theme, motion, expressive parts, weather, radar, places, settings.
- `work`, `widget` – background refresh, notifications, home-screen widgets.

`Weather` (one per process, held by the Application) owns places, preferences and forecasts as flows. The
screens and the background worker use the same one, so they cannot disagree.

### Radar engine

The map library's own animated raster layers would keep each frame's tiles on the GPU, far too much for 60
frames. Instead each frame is fetched once for the area in view plus a margin, turned back from the
picture's colors into numbers (one byte a pixel), and kept in memory. The frame on show is painted with the
chosen palette and handed to the map as one picture under the labels. That gives any palette, a value under
the finger, rain and snow in different colors, and a loop of 60 frames in about 50 MB.

Resolution follows the data: nothing finer than what a service has is asked for, so a close-up of the mosaic
needs few pixels and the pictures are reused while panning. Since 1.1.0 the nearest station adds its detail to a
close-up, see [Sharper radar](2026-12-23-sharper-radar-design.md).

A picture is kept on disk for six hours, so what an address shows must never change. That is why the forecast is asked
for by the hour its model run started, and not as the latest one, which is another every hour. A run comes in within
about a minute and a half, from the first hour to the last; the file of the last one says which is the newest that is
whole.

The radar waits for no other service. Its own pictures come first; the forecast, the clouds and the lightning join in
as soon as their services answer, and what is known of them holds while a service is silent. Whatever failed is asked
for again after 10 seconds, then less and less, up to once a minute.

What only goes along with an overlay can fail alone: warnings are there without the watches, a hurricane without its
track. It is asked for again just as soon, and until then what was said of it within the last hour holds. The service of
the warnings can take seconds to accept a connection, so the watches come after them over the same one. Looking back, the
warnings of all two hours are fetched at once, a quarter of an hour at a time; the loop would be past them before they came.

### Layouts

| Window | Layout |
|---|---|
| under 600 dp wide | bottom bar; weather, radar and places are full screens |
| from 600 dp | rail; weather cards in two columns |
| from 840 dp | rail; forecast beside the radar |
| book posture | forecast and radar on either side of the hinge |
| tabletop posture | map above the hinge, timeline and controls below it |

One map stays alive while the layout changes around it. Beside the forecast it is as wide as on its own page, and the
pane shows its middle. With a new size a map is its last picture, stretched, until it has drawn itself anew, and it has
to load the loop for another section: a jerk at every change between the two pages. Turning the phone still has that, under
the turn that Android shows.

## Screens

- **Weather**: pages for the places; a sky that shows the real weather, sun height and moon; warnings; rain in
  the next two hours; hourly chart by metric; 14 days with range bars that open into details; radar card; wind,
  humidity, pressure, UV, air quality, visibility, sun, moon; a sentence against yesterday; what the day is good for.
  Cards can be hidden and reordered.
- **Radar**: play, scrub, past and ahead on one timeline; products, palettes, map styles; overlays; storm cells
  with their tracks; station mode; wind particles; tap to read; time machine; share a picture.
- **Places**: search, current location, reorder, delete with undo.
- **Settings**: look, motion, weather page, radar, units, alerts and updates, backup, about; searchable, with live previews.

## Background

WorkManager refreshes every 30 minutes by default (15 minutes to 6 hours, or off), updates widgets, and sends
the notifications the person switched on: severe weather, rain soon, morning briefing; quiet hours apply to
all but extreme warnings.

## Checks

Unit tests on real recorded responses; screenshots in every layout under Robolectric; the map itself on an
emulator in CI, where the release build is driven with adb.
