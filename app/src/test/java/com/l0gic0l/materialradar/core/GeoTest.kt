package com.l0gic0l.materialradar.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    private val pittsburgh = LatLon(40.4406, -79.9959)
    private val newYork = LatLon(40.7128, -74.0060)

    @Test fun mercatorRoundTrip() {
        for (p in listOf(pittsburgh, LatLon(-33.87, 151.21), LatLon(0.0, 0.0), LatLon(84.0, 179.0))) {
            assertEquals(p.lat, Mercator.lat(Mercator.y(p.lat)), 1e-9)
            assertEquals(p.lon, Mercator.lon(Mercator.x(p.lon)), 1e-9)
        }
        // The map is square: its edges are at about 85 degrees.
        assertEquals(0.0, Mercator.y(90.0), 1e-9)
        assertEquals(1.0, Mercator.y(-90.0), 1e-9)
        assertEquals(0.5, Mercator.y(0.0), 1e-9)
    }

    @Test fun distanceAndBearing() {
        assertEquals(507_000.0, pittsburgh.distanceTo(newYork), 3_000.0)
        assertEquals(85.0, pittsburgh.bearingTo(newYork), 2.0)
    }

    @Test fun travelIsTheOppositeOfDistance() {
        val there = pittsburgh.travel(bearing = 45.0, meters = 100_000.0)
        assertEquals(100_000.0, pittsburgh.distanceTo(there), 1.0)
        assertEquals(45.0, pittsburgh.bearingTo(there), 0.01)
    }

    @Test fun compassPoints() {
        assertEquals(listOf("N", "NNE", "NE", "E", "S", "W", "NNW", "N"), listOf(0.0, 22.5, 45.0, 90.0, 180.0, 270.0, 337.5, 359.0).map(::compass))
        assertEquals("northwest", compassWord(315.0))
    }

    @Test fun coordinatesAsPeopleWriteThem() {
        for (text in listOf("40.44, -79.99", " 40.44 -79.99 ", "40.44° N, 79.99° W", "40.44N 79.99W", "n40.44 w79.99")) assertEquals(text, LatLon(40.44, -79.99), LatLon.parse(text))
        assertEquals(LatLon(-33.0, 151.0), LatLon.parse("33 S, 151 E"))
        // Neither a ZIP code, nor a name with numbers in it, nor somewhere off the globe.
        for (text in listOf("15222", "15222-1234", "", "40.44", "Route 66, 12", "95.0, 10.0", "40, 181", "40.44, -79.99, 3")) assertEquals(text, null, LatLon.parse(text))
    }

    /** Weather services need no more than about a kilometer. */
    @Test fun coarseHidesTheHouse() = assertEquals(LatLon(40.44, -80.0), pittsburgh.coarse())
}
