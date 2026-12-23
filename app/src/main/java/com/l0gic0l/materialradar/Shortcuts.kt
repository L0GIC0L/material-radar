package com.l0gic0l.materialradar

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.l0gic0l.materialradar.data.Place

/** What a long press on the app's icon offers: the radar, the search and the first places. */
object Shortcuts {
    fun publish(context: Context, places: List<Place>) {
        fun shortcut(id: String, label: String, icon: Int, screen: String, place: String? = null) = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(label).setIcon(IconCompat.createWithResource(context, icon)).setIntent(MainActivity.intent(context, screen, place)).build()

        val all = listOf(shortcut("radar", "Radar", R.drawable.shortcut_radar, "radar"), shortcut("search", "Search", R.drawable.shortcut_search, "search")) +
            places.take(2).map { shortcut("place ${it.id}", it.name, R.drawable.shortcut_place, "weather", it.id) }
        // Launchers may allow fewer, and a phone that was never unlocked allows none.
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, all.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(context))) }
    }
}
