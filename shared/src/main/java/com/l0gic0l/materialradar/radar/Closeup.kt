package com.l0gic0l.materialradar.radar

import com.l0gic0l.materialradar.data.Web
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * The mosaic of all radars with the scans of a station nearby laid into it, which tell apart what is a quarter of a
 * kilometer away from each other instead of a whole one. The loop goes by the times of the scans, since between two of
 * them a storm moves too far for one to sharpen a picture of another time.
 */
class Closeup(private val mosaic: Mosaic, val site: Site) : RadarSource {
    private val station = Station(site.id, velocity = false)
    override val name get() = site.id
    override val credit get() = "${mosaic.credit} ${site.id}"
    override val scale get() = mosaic.scale
    override val levels get() = mosaic.levels.last..10
    override val subject get() = mosaic

    override suspend fun moments(web: Web): List<Moment> = coroutineScope {
        // A station that does not answer is one that has nothing; without the mosaic there is no use in asking another.
        val scans = async { orNull { station.moments(web) }.orEmpty() }
        val wide = mosaic.moments(web)
        line(scans.await(), wide)
    }

    override suspend fun load(web: Web, moment: Moment, window: MapWindow): Frame? = coroutineScope {
        val (scan, picture) = moment.key.split('|')
        val times = 1 shl window.zoom - mosaic.levels.last
        val near = async { if (scan.isEmpty()) null else twice { station.load(web, Moment(moment.time, scan), window) } }
        mosaic.load(web, picture, window, times) { Inlay.lay(near.await()?.data, it, window.width, window.height, times) }
    }

    override fun equals(other: Any?) = other is Closeup && other.mosaic == mosaic && other.site == site
    override fun hashCode() = mosaic.hashCode() * 31 + site.id.hashCode()

    companion object {
        /** The zoom from which on the map shows more than the mosaic has: where its finest level begins. */
        const val FROM = 6.5

        /** Seconds it takes until the mosaic has a scan in it: over 84 scans of 14 stations, the one of that much later matched best. */
        private const val LATER = 90L

        /** Seconds by which it may be off that. There is a new one every 120, but the newest scan has to do with the newest there is until its own is out. */
        private const val APART = 180L

        /** Seconds to the nearest scan at which the mosaic has to do by itself; most stations need five minutes for one, in clear air ten. */
        private const val OVERDUE = 420L

        /** Seconds after which a station counts as switched off. */
        private const val SILENT = 1800L

        /** Each scan with the mosaic that fits it best, and the mosaic alone where one is overdue: what is shown last is always what is going on now. */
        internal fun line(scans: List<Moment>, wide: List<Moment>): List<Moment> {
            val pairs = scans.mapNotNull { s -> Loop.nearest(wide, s.time + LATER, APART)?.let { Moment(s.time, "${s.key}|${it.key}") } }
            if (pairs.none { it.time > wide.last().time - SILENT }) return emptyList()
            return (pairs + wide.filter { w -> pairs.none { abs(it.time - w.time) <= OVERDUE } }.map { Moment(it.time, "|${it.key}") }).sortedBy { it.time }
        }
    }
}
