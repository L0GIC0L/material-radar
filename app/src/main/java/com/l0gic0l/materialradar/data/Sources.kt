package com.l0gic0l.materialradar.data

/** A service or a work the app is built on, with what it gives and where to read more. */
data class Source(val name: String, val gives: String, val url: String)

/** Everyone the weather, the radar and the maps come from. The licenses ask for these names, and they have earned them. */
val SOURCES: List<Source> = listOf(
    Source("Open-Meteo", "Forecasts, air quality and the search for places. CC BY 4.0", "https://open-meteo.com/en/license"),
    Source("National Weather Service", "Warnings for the United States", "https://www.weather.gov/"),
    Source("NOAA MRMS and NEXRAD", "Radar pictures of the United States, all of it and station by station", "https://opengeo.ncep.noaa.gov/"),
    Source("Iowa Environmental Mesonet", "The radar archive, the HRRR forecast radar, storm tracks, storm reports and bulletins. Iowa State University", "https://mesonet.agron.iastate.edu/"),
    Source("RainViewer", "Radar pictures of the rest of the world", "https://www.rainviewer.com/"),
    Source("NOAA nowCOAST", "Satellite pictures and lightning", "https://nowcoast.noaa.gov/"),
    Source("Storm Prediction Center", "The storm outlook", "https://www.spc.noaa.gov/"),
    Source("Weather Prediction Center", "Fronts, highs and lows", "https://www.wpc.ncep.noaa.gov/"),
    Source("National Hurricane Center", "Hurricanes, their tracks and forecast cones", "https://www.nhc.noaa.gov/"),
    Source("Aviation Weather Center", "Temperatures at airports and warnings for pilots", "https://aviationweather.gov/"),
    Source("PacIOOS", "The wind over the whole world, from NOAA's GFS model. University of Hawaiʻi", "https://www.pacioos.hawaii.edu/"),
    Source("US Geological Survey", "Earthquakes", "https://earthquake.usgs.gov/"),
    Source("National Interagency Fire Center", "Wildfires, from the WFIGS incident list", "https://data-nifc.opendata.arcgis.com/"),
    Source("OpenStreetMap", "Roads, places and borders of the map. © OpenStreetMap contributors, ODbL", "https://www.openstreetmap.org/copyright"),
    Source("OpenFreeMap and OpenMapTiles", "The map tiles. © OpenMapTiles", "https://openfreemap.org/"),
    Source("Sentinel-2 cloudless", "The satellite map. By EOX IT Services GmbH, contains modified Copernicus Sentinel data 2016 and 2017. CC BY 4.0", "https://s2maps.eu/"),
    Source("Terrain Tiles", "The hills of the terrain map. Mapzen, on Amazon Web Services, from USGS, NOAA and others", "https://github.com/tilezen/joerd/blob/master/docs/attribution.md"),
)

/** The programs of others inside the app. */
val LIBRARIES: List<Source> = listOf(
    Source("MapLibre Native", "Draws the map. BSD 2-Clause License", "https://github.com/maplibre/maplibre-native"),
    Source("Jetpack Compose and AndroidX", "The screens, widgets and background updates. Apache License 2.0", "https://developer.android.com/jetpack"),
    Source("OkHttp", "Talks to the network. Apache License 2.0", "https://square.github.io/okhttp/"),
    Source("Kotlin", "The language, its coroutines and its serialization. Apache License 2.0", "https://kotlinlang.org/"),
)
