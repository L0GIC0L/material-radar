package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.core.LatLon

/** A weather radar on the ground. */
data class Site(val id: String, val at: LatLon, val name: String)

/** The radar stations of the US network, as NOAA's server knows them. */
object Sites {
    val all: List<Site> by lazy {
        TABLE.trim().lines().map { line -> line.trim().split(' ', limit = 4).let { (id, lat, lon, name) -> Site(id, LatLon(lat.toDouble(), lon.toDouble()), name) } }
    }

    fun of(id: String): Site? = all.firstOrNull { it.id == id }

    /** The nearest one that can see the place at all. */
    fun near(at: LatLon): Site? = all.minBy { it.at.distanceTo(at) }.takeIf { it.at.distanceTo(at) < REACH }

    /** The two nearest of those that see the weather at [at] more finely than the mosaic of all does. The one in use [now] gives way only to one that is clearly nearer. */
    fun close(at: LatLon, now: Site? = null): List<Site> =
        all.filter { it.at.distanceTo(at) < CLOSE }.sortedBy { it.at.distanceTo(at) - if (it.id == now?.id) HOLD else 0 }.take(2)

    /** Meters; beyond that the beam is above the weather. */
    private const val REACH = 300_000

    /** Meters within which the beam is still narrow enough. */
    private const val CLOSE = 160_000
    private const val HOLD = 30_000

    private const val TABLE = """
        KABR 45.46 -98.41 Aberdeen, SD
        KABX 35.15 -106.82 Albuquerque, NM
        KAKQ 36.98 -77.01 Wakefield, VA
        KAMA 35.23 -101.71 Amarillo, TX
        KAMX 25.61 -80.41 Miami, FL
        KAPX 44.91 -84.72 Gaylord, MI
        KARX 43.82 -91.19 La Crosse, WI
        KATX 48.2 -122.5 Seattle/Tacoma, WA
        KBBX 39.5 -121.63 Beale AFB, CA
        KBGM 42.2 -75.98 Binghamton, NY
        KBHX 40.5 -124.29 Eureka, CA
        KBIS 46.77 -100.76 Bismarck, ND
        KBLX 45.85 -108.61 Billings, MT
        KBMX 33.17 -86.77 Birmingham, AL
        KBOX 41.96 -71.14 Boston, MA
        KBRO 25.92 -97.42 Brownsville, TX
        KBUF 42.95 -78.74 Buffalo, NY
        KBYX 24.6 -81.7 Key West, FL
        KCAE 33.95 -81.12 Columbia, SC
        KCBW 46.04 -67.81 Caribou, ME
        KCBX 43.49 -116.24 Boise, ID
        KCCX 40.92 -78.0 State College, PA
        KCLE 41.41 -81.86 Cleveland, OH
        KCLX 32.66 -81.04 Charleston, SC
        KCRP 27.78 -97.51 Corpus Christi, TX
        KCXX 44.51 -73.17 Burlington, VT
        KCYS 41.15 -104.81 Cheyenne, WY
        KDAX 38.5 -121.68 Sacramento, CA
        KDDC 37.76 -99.97 Dodge City, KS
        KDFX 29.27 -100.28 Laughlin AFB, TX
        KDGX 32.28 -89.98 Jackson, MS
        KDIX 39.95 -74.41 Philadelphia, NJ
        KDLH 46.84 -92.21 Duluth, MN
        KDMX 41.73 -93.72 Des Moines, IA
        KDOX 38.83 -75.44 Dover AFB, DE
        KDTX 42.7 -83.47 Detroit, MI
        KDVN 41.61 -90.58 Quad Cities, IA
        KDYX 32.54 -99.25 Dyess AFB, TX
        KEAX 38.81 -94.26 Kansas City, MO
        KEMX 31.89 -110.63 Tucson, AZ
        KENX 42.59 -74.06 Albany, NY
        KEOX 31.46 -85.46 Fort Rucker, AL
        KEPZ 31.87 -106.7 El Paso, TX
        KESX 35.7 -114.89 Las Vegas, NV
        KEVX 30.57 -85.92 Eglin AFB, FL
        KEWX 29.7 -98.03 San Antonio, TX
        KEYX 35.1 -117.56 Edwards AFB, CA
        KFCX 37.02 -80.27 Blacksburg, VA
        KFDR 34.36 -98.98 Frederick, OK
        KFDX 34.63 -103.62 Cannon AFB, NM
        KFFC 33.36 -84.57 Atlanta, GA
        KFSD 43.59 -96.73 Sioux Falls, SD
        KFSX 34.57 -111.2 Flagstaff, AZ
        KFTG 39.79 -104.55 Denver/Boulder, CO
        KFWS 32.57 -97.3 Dallas/Fort Worth, TX
        KGGW 48.21 -106.62 Glasgow, MT
        KGJX 39.06 -108.21 Grand Junction, CO
        KGLD 39.37 -101.7 Goodland, KS
        KGRB 44.5 -88.11 Green Bay, WI
        KGRK 30.72 -97.38 Central Texas, TX
        KGRR 42.89 -85.55 Grand Rapids, MI
        KGSP 34.88 -82.22 Greer, SC
        KGWX 33.9 -88.33 Columbus AFB, MS
        KGYX 43.89 -70.26 Portland, ME
        KHDC 30.52 -90.41 Hammond, LA
        KHDX 33.08 -106.12 Holloman AFB, NM
        KHGX 29.47 -95.08 Houston, TX
        KHNX 36.31 -119.63 San Joaquin Valley, CA
        KHPX 36.74 -87.28 Fort Campbell, KY
        KHTX 34.93 -86.08 Huntsville, AL
        KICT 37.65 -97.44 Wichita, KS
        KICX 37.59 -112.86 Cedar City, UT
        KILN 39.42 -83.82 Wilmington, OH
        KILX 40.15 -89.34 Lincoln, IL
        KIND 39.71 -86.28 Indianapolis, IN
        KINX 36.17 -95.56 Tulsa, OK
        KIWA 33.29 -111.67 Phoenix, AZ
        KIWX 41.36 -85.7 Fort Wayne, IN
        KJAX 30.48 -81.7 Jacksonville, FL
        KJGX 32.67 -83.35 Robins AFB, GA
        KJKL 37.59 -83.31 Jackson, KY
        KLBB 33.65 -101.81 Lubbock, TX
        KLCH 30.12 -93.22 Lake Charles, LA
        KLGX 47.12 -124.11 Langley Hill, WA
        KLNX 41.96 -100.58 North Platte, NE
        KLOT 41.6 -88.08 Chicago, IL
        KLRX 40.74 -116.8 Elko, NV
        KLSX 38.7 -90.68 St. Louis, MO
        KLTX 33.99 -78.43 Wilmington, NC
        KLVX 37.98 -85.94 Louisville, KY
        KLWX 38.98 -77.49 Sterling, MD
        KLZK 34.84 -92.26 Little Rock, AR
        KMAF 31.94 -102.19 Midland/Odessa, TX
        KMAX 42.08 -122.72 Medford, OR
        KMBX 48.39 -100.86 Minot AFB, ND
        KMHX 34.78 -76.88 Morehead City, NC
        KMKX 42.97 -88.55 Milwaukee/Sullivan, WI
        KMLB 28.11 -80.65 Melbourne, FL
        KMOB 30.68 -88.24 Mobile, AL
        KMPX 44.85 -93.56 Minneapolis, MN
        KMQT 46.53 -87.55 Marquette, MI
        KMRX 36.17 -83.4 Knoxville, TN
        KMSX 47.04 -113.99 Missoula, MT
        KMTX 41.26 -112.45 Salt Lake City, UT
        KMUX 37.16 -121.9 San Francisco, CA
        KMVX 47.53 -97.33 Grand Forks, ND
        KMXX 32.54 -85.79 Maxwell AFB, AL
        KNKX 32.92 -117.04 San Diego, CA
        KNQA 35.34 -89.87 Memphis, TN
        KOAX 41.32 -96.37 Omaha, NE
        KOHX 36.25 -86.56 Nashville, TN
        KOKX 40.87 -72.86 Upton, NY
        KOTX 47.68 -117.63 Spokane, WA
        KPAH 37.07 -88.77 Paducah, KY
        KPBZ 40.53 -80.22 Pittsburgh, PA
        KPDT 45.69 -118.85 Pendleton, OR
        KPOE 31.16 -92.98 Fort Polk, LA
        KPUX 38.46 -104.18 Pueblo, CO
        KRAX 35.66 -78.49 Raleigh/Durham, NC
        KRGX 39.75 -119.46 Reno, NV
        KRIW 43.07 -108.48 Riverton, WY
        KRLX 38.31 -81.72 Charleston, WV
        KRTX 45.72 -122.97 Portland, OR
        KSFX 43.11 -112.69 Pocatello, ID
        KSGF 37.23 -93.4 Springfield, MO
        KSHV 32.45 -93.84 Shreveport, LA
        KSJT 31.37 -100.49 San Angelo, TX
        KSOX 33.82 -117.64 Santa Ana Mountains, CA
        KSRX 35.29 -94.36 Fort Smith, AR
        KTBW 27.7 -82.4 Tampa, FL
        KTFX 47.46 -111.39 Great Falls, MT
        KTLH 30.4 -84.33 Tallahassee, FL
        KTLX 35.33 -97.28 Oklahoma City, OK
        KTWX 39.0 -96.23 Topeka, KS
        KTYX 43.76 -75.68 Montague, NY
        KUDX 44.12 -102.83 Rapid City, SD
        KUEX 40.32 -98.44 Hastings, NE
        KVAX 30.89 -83.0 Moody AFB, GA
        KVBX 34.84 -120.4 Vandenberg AFB, CA
        KVNX 36.74 -98.13 Vance AFB, OK
        KVTX 34.41 -119.18 Los Angeles, CA
        KVWX 38.26 -87.72 Evansville, IN
        KYUX 32.49 -114.66 Yuma, AZ
        PABC 60.78 -161.87 Bethel, AK
        PACG 56.85 -135.52 Biorka Island, AK
        PAEC 64.5 -165.28 Nome, AK
        PAHG 60.72 -151.35 Kenai, AK
        PAIH 59.45 -146.3 Middleton Island, AK
        PAKC 58.67 -156.62 King Salmon, AK
        PAPD 65.03 -147.5 Pedro Dome, AK
        PGUA 13.45 144.8 Andersen AFB, GU
        PHKI 21.88 -159.55 Kauai, HI
        PHKM 20.12 -155.77 Kohala, HI
        PHMO 21.12 -157.17 Molokai, HI
        PHWA 19.08 -155.57 South Shore, HI
        TJUA 18.1 -66.07 Puerto Rico, PR
    """
}
