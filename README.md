# Material Radar

Weather and live radar for Android in Material You, written in Kotlin with Jetpack Compose and Material 3
Expressive. A forecast for the next 14 days, as many places as you like, and a full radar map with storm
warnings, lightning, wind and a loop you can wind back to any day since 2010. It lays itself out for phones,
foldables and tablets, and there is an app for watches with Wear OS. No ads, no accounts, no tracking, no keys.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="32%" alt="A drizzly night in Baton Rouge: 69 degrees under a dark sky, a tornado watch and the rain of the next hours">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="32%" alt="The radar of a single station in Louisiana with storms, warnings and the timeline of its loop">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="32%" alt="The forecast for two weeks with the chance of rain, the lows and the highs of each day">
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="32%" alt="The Moore tornado of May 20, 2013 on the radar, with the warnings of the time">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="32%" alt="The layers of the map: warnings, storm tracks, lightning, wind and more">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="32%" alt="The forecast as a widget on the home screen">
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/sevenInchScreenshots/1.jpg" width="53%" alt="An unfolded phone with the forecast on the left and the radar on the right">
  <img src="fastlane/metadata/android/en-US/images/sevenInchScreenshots/2.jpg" width="36.8%" alt="A half-folded phone standing like a laptop, with the map above the hinge and its tools below it">
</p>

**[Download the APKs](https://github.com/L0GIC0L/material-radar/releases/latest)**: `material-radar-(version).apk` for Android
8.0 or later, `material-radar-wear-(version).apk` for watches with Wear OS 3 or later

> Material Radar is no replacement for the emergency alerts of your phone. Its warnings can come late, or not at all.

## Weather

- The sky above the forecast is the one outside: sun or moon where they stand, clouds, rain, snow, fog, stars and lightning.
- The next hours of rain, hour by hour for 24 to 72 hours, and 7, 10 or 14 days, each of which opens up.
- Wind, humidity, dew point, pressure, visibility and UV; air quality; sunrise, sunset and the moon; what the day is good for.
- Five forecast models to follow, and a chart of how far they agree.
- Warnings of the National Weather Service, with what to do.
- Hide the cards you do not need and put the others in the order you like.

## Radar

| | |
| --- | --- |
| **Pictures** | NOAA's MRMS mosaic every two minutes for the US with Alaska, Hawaii, Puerto Rico and Guam; RainViewer for the rest of the world. Rain and snow, reflectivity, composite or storm tops. |
| **Up close** | Zoomed in, the nearest NEXRAD station adds what it sees, at 250 meters instead of a kilometer. The mosaic fills in whatever the station misses. |
| **Loop** | 30 minutes to 2 hours back, and up to 18 hours ahead from NOAA's HRRR model. Drag along the timeline to any moment. |
| **Movement** | The storms glide instead of jumping: from one picture to the next the app works out where every part of them is going, and draws what lies in between, 30 times a second. Stopped, it always shows a real picture. |
| **One station** | Every NEXRAD station up close, with the wind inside the storm. |
| **Past storms** | Two hours of radar from any day since November 2010, with the warnings of the time, and a list of storms to remember. |
| **On the map** | Warnings and watches, all alerts, storm tracks with arrival times, lightning, wind as moving particles, storm reports, the severe weather outlook, fronts, hurricanes, wildfires, earthquakes, airport temperatures, areas for pilots, radar stations, day and night. |
| **Looks** | Five map styles, satellite pictures of the clouds, six color scales (one of them safe for color blindness). |
| **Tap** | Anywhere on the map for the echo, the forecast and everything in force there. |

## In the background

- Updates every 15 minutes to 6 hours, on any connection or on Wi-Fi only.
- Notifications for weather warnings, for rain about to start and with the day in two sentences, each switched on by itself. Quiet hours let only extreme warnings ring.
- Two widgets for the home screen in any size: the forecast under its sky, and the radar playing the last hour.

## On your watch

The app for Wear OS works by itself: it needs neither the phone nor Google's services.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/wearScreenshots/1.png" width="24%" alt="A round watch with the weather of Baton Rouge: 63 degrees and mostly sunny under a blue sky">
  <img src="fastlane/metadata/android/en-US/images/wearScreenshots/2.png" width="24%" alt="The radar over Pittsburgh out to the edge of the watch, with rain moving in from the west and the timeline along the rim">
  <img src="fastlane/metadata/android/en-US/images/wearScreenshots/3.png" width="24%" alt="A tile with the next five days: chance of rain, low and high">
  <img src="fastlane/metadata/android/en-US/images/wearScreenshots/4.png" width="24%" alt="A watch face with temperature, chance of rain, wind and UV index">
</p>

- The weather under the same living sky, a page for each place: the rain of the next two hours, 48 hours, two weeks, warnings and details.
- The radar out to the round edge, gliding like the one on the phone, with its loop along the rim. A finger moves the map, the crown zooms, and holding a point asks what is there.
- Three tiles: the weather, the next days, and the radar.
- Four complications for the watch face: temperature, rain, UV index and wind.

There is no store for it yet, so it goes onto the watch [through adb](https://developer.android.com/training/wearables/get-started/debug-wifi):
`adb install` and the name of its file.

Other watches and bands get the weather from the phone app through [Gadgetbridge](https://gadgetbridge.org/): now, 72 hours and two
weeks for all your places, after every update.

## Look and feel

Colors from the wallpaper or an accent of your own, ready-made looks, light, dark and black, several shapes, corners,
number and icon styles, springy or calm motion with its own speed, vibration, units, and a backup file. Every
setting is found with the search. "Reduce motion" and the settings of Android are respected.

On a foldable the forecast and the radar stand side by side. Half open like a laptop, the map stands above the
hinge and its tools lie below it; held like a book, each half has a page of its own. Folding never loses your place.

## Privacy

Both apps ask the services below for weather and map pictures, and nobody else for anything. The services see the place,
rounded to about a kilometer, and the part of the map on the screen. Everything else stays where it is, unless you have
the phone send the weather to Gadgetbridge.

## Where the weather comes from

| | |
| --- | --- |
| [Open-Meteo](https://open-meteo.com/) | Forecasts, air quality and the search for places (CC BY 4.0) |
| [National Weather Service](https://www.weather.gov/), [SPC](https://www.spc.noaa.gov/), [WPC](https://www.wpc.ncep.noaa.gov/), [NHC](https://www.nhc.noaa.gov/), [AWC](https://aviationweather.gov/) | Warnings, outlook, fronts, hurricanes, airports |
| [NOAA MRMS and NEXRAD](https://opengeo.ncep.noaa.gov/), [nowCOAST](https://nowcoast.noaa.gov/) | Radar, satellite pictures and lightning |
| [Iowa Environmental Mesonet](https://mesonet.agron.iastate.edu/) | Radar archive, HRRR radar; the warnings on the map, storm tracks and reports |
| [RainViewer](https://www.rainviewer.com/) | Radar outside the US |
| [PacIOOS](https://www.pacioos.hawaii.edu/), [USGS](https://earthquake.usgs.gov/), [NIFC](https://data-nifc.opendata.arcgis.com/) | Wind, earthquakes, wildfires |
| [OpenStreetMap](https://www.openstreetmap.org/copyright), [OpenFreeMap](https://openfreemap.org/), [OpenMapTiles](https://openmaptiles.org/), [Sentinel-2 cloudless by EOX](https://s2maps.eu/), [Terrain Tiles](https://github.com/tilezen/joerd/blob/master/docs/attribution.md) | The maps |

Open-Meteo and RainViewer are free for personal, non-commercial use.

## Building

JDK 21 and the Android SDK (platform 37) are all it takes; there are no keys to set up.

```
./gradlew testDebugUnitTest lintDebug
./gradlew assembleRelease -PdebugSigned
```

The second line leaves APKs that can be installed right away in `app/build/outputs/apk/release/` and
`wear/build/outputs/apk/release/`. Without `-PdebugSigned` they are left unsigned, for whoever publishes them. What both
apps need is in `shared`.

To release, raise `versionCode` and `versionName` in `app` and `wear`, write what is new to
`fastlane/metadata/android/en-US/changelogs/(versionCode).txt`. Once that is merged into `main`, the workflow Release tests,
builds, signs and publishes it. Changes that leave the version alone release nothing. The secret `RELEASE_KEY` holds the
signing key in Base64; with any other key it stops, since phones would refuse the update.

Two workflows run on every pull request. One tests and builds. The other drives the apps on emulators (`scripts/qa`): a
phone, a foldable, an old phone with Android 8, and watches with Wear OS 3, 4, 5 and 6. It sends the weather to the real
Gadgetbridge, and keeps the screenshots.

## License

[GNU General Public License 3](LICENSE)
