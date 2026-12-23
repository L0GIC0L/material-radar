package com.l0gic0l.materialradar.radar

/**
 * Reads a grid of values as if it had [times] as many each way (a power of two), along smooth curves between them.
 * These cubic B-splines have no corners, so that no squares show, and never go beyond the values around.
 */
internal class Finer(private val width: Int, private val height: Int, private val times: Int) {
    private val shift = Integer.numberOfTrailingZeros(times)

    /** For each fine place within a coarse one: how far before that the four begin that count there, and how much each of them does. */
    private val first = IntArray(times) { if (it * 2 + 1 < times) -2 else -1 }
    private val weights = FloatArray(times * 4)

    /** One fine row that is still coarse along itself, with its ends repeated twice. */
    private val line = FloatArray(width + 4)

    init {
        for (k in 0 until times) {
            val t = ((k + 0.5f) / times - 0.5f).let { if (first[k] == -2) it + 1 else it }
            val u = 1 - t
            weights[k * 4] = u * u * u / 6
            weights[k * 4 + 1] = (3 * t * t * t - 6 * t * t + 4) / 6
            weights[k * 4 + 2] = (3 * u * u * u - 6 * u * u + 4) / 6
            weights[k * 4 + 3] = t * t * t / 6
        }
    }

    /** Fills [out] with row [y] of [grid] from column [x] on, both counted in fine places. */
    fun row(grid: FloatArray, y: Int, x: Int, out: FloatArray) {
        val top = (y shr shift) + first[y and times - 1]
        fun start(row: Int) = (top + row).coerceIn(0, height - 1) * width
        val a = start(0)
        val b = start(1)
        val c = start(2)
        val d = start(3)
        val v = (y and times - 1) * 4
        val from = maxOf(0, (x shr shift) - 2)
        val to = minOf(width - 1, (x + out.size - 1 shr shift) + 2)
        for (i in from..to) line[i + 2] = grid[a + i] * weights[v] + grid[b + i] * weights[v + 1] + grid[c + i] * weights[v + 2] + grid[d + i] * weights[v + 3]
        if (from == 0) { line[0] = line[2]; line[1] = line[2] }
        if (to == width - 1) { line[width + 2] = line[width + 1]; line[width + 3] = line[width + 1] }
        for (i in out.indices) {
            val k = x + i and times - 1
            val at = (x + i shr shift) + first[k] + 2
            out[i] = line[at] * weights[k * 4] + line[at + 1] * weights[k * 4 + 1] + line[at + 2] * weights[k * 4 + 2] + line[at + 3] * weights[k * 4 + 3]
        }
    }
}
