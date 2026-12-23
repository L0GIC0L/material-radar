package com.l0gic0l.materialradar.data

import com.l0gic0l.materialradar.core.LatLon
import java.time.OffsetDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** From the worst to the least. */
enum class Severity { EXTREME, SEVERE, MODERATE, MINOR, UNKNOWN }

/** An official warning, as issued. */
@Serializable
data class Alert(
    val id: String,
    val event: String,
    val severity: Severity,
    val headline: String,
    val text: String,
    val instruction: String,
    val area: String,
    val sender: String,
    val from: Long,
    val until: Long,
    /** Seen or likely, rather than possible; a watch is not urgent, a warning is. */
    val urgent: Boolean = false,
) {
    fun activeAt(t: java.time.Instant) = t.epochSecond <= until

    companion object {
        val WORST_FIRST: Comparator<Alert> = compareBy<Alert> { it.severity }.thenBy { !it.urgent }.thenBy { it.until }
    }
}

/** Warnings and place names from the US National Weather Service. */
object Nws {
    fun alertsUrl(at: LatLon) = at.coarse().let { "https://api.weather.gov/alerts/active?point=${it.lat},${it.lon}" }
    fun pointUrl(at: LatLon) = at.coarse().let { "https://api.weather.gov/points/${it.lat},${it.lon}" }

    /** Whether the service may have anything for the place: the US and what belongs to it. */
    fun covers(at: LatLon) = at.lat in 24.0..50.0 && at.lon in -125.5..-66.5 || at.lat in 50.0..72.0 && (at.lon < -129.5 || at.lon > 172) || at.lat in 17.0..23.0 && at.lon in -161.5..-154.0 ||
        at.lat in 17.0..19.0 && at.lon in -68.0..-64.0 || at.lat in 12.0..21.0 && at.lon in 143.5..147.0 || at.lat in -15.5..-10.5 && at.lon in -172.0..-168.0

    fun parseAlerts(text: String): List<Alert> = (StateJson.parseToJsonElement(text).jsonObject["features"] as? JsonArray).orEmpty().mapNotNull { f ->
        val p = (f as? JsonObject)?.get("properties") as? JsonObject ?: return@mapNotNull null
        fun word(key: String) = (p[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun time(key: String) = runCatching { OffsetDateTime.parse(word(key)).toEpochSecond() }.getOrNull()
        if (word("status") != "Actual" || word("messageType") == "Cancel") return@mapNotNull null
        Alert(
            id = word("id"), event = word("event").ifEmpty { return@mapNotNull null }, severity = Severity.entries.firstOrNull { it.name.equals(word("severity"), ignoreCase = true) } ?: Severity.UNKNOWN,
            headline = word("headline"), text = reflow(word("description")), instruction = reflow(word("instruction")), area = word("areaDesc"), sender = word("senderName"),
            from = time("onset") ?: time("effective") ?: 0, until = time("ends") ?: time("expires") ?: Long.MAX_VALUE, urgent = word("urgency") == "Immediate",
        )
    }

    /** Bulletins come in lines of at most 69 letters; this joins them into paragraphs. */
    fun reflow(text: String): String = text.trim().split(Regex("\n\\s*\n")).joinToString("\n\n") { it.trim().replace(Regex("\\s*\n\\s*(?!\\* )"), " ") }

    /** City and state nearest to a point, or null outside the US. */
    fun parsePointName(text: String): Pair<String, String>? {
        val p = (((StateJson.parseToJsonElement(text).jsonObject["properties"] as? JsonObject)?.get("relativeLocation") as? JsonObject)?.get("properties") as? JsonObject) ?: return null
        val city = (p["city"] as? JsonPrimitive)?.contentOrNull ?: return null
        return city to (p["state"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
