package com.l0gic0l.materialradar.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.l0gic0l.materialradar.MainActivity
import com.l0gic0l.materialradar.R
import com.l0gic0l.materialradar.data.IconStyle
import com.l0gic0l.materialradar.data.UiPrefs
import com.l0gic0l.materialradar.ui.theme.ThemeMode
import com.l0gic0l.materialradar.ui.theme.schemeOf
import com.l0gic0l.materialradar.ui.weather.GlyphColors
import com.l0gic0l.materialradar.ui.weather.weatherPicture
import java.time.Instant

/** Hands notices to the phone. */
class Notifier(private val context: Context) {
    private val phone = NotificationManagerCompat.from(context)

    private val Channel.id get() = name.lowercase()

    private val permitted get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val allowed get() = permitted && phone.areNotificationsEnabled()

    /** Tells the phone what kinds there are, so that each can be given its own sound there, or none. */
    fun introduce() = phone.createNotificationChannelsCompat(
        Channel.entries.map {
            val weight = if (it == Channel.EXTREME || it == Channel.WARNING) NotificationManagerCompat.IMPORTANCE_HIGH else NotificationManagerCompat.IMPORTANCE_DEFAULT
            NotificationChannelCompat.Builder(it.id, weight).setName(it.label).setDescription(it.about).build()
        },
    )

    @SuppressLint("MissingPermission") // Lint does not see that permitted looks.
    fun show(n: Notice, prefs: UiPrefs, now: Instant) {
        if (!permitted) return
        val warning = n.channel == Channel.EXTREME || n.channel == Channel.WARNING
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val icon = when (n.channel) { Channel.EXTREME, Channel.WARNING -> R.drawable.ic_warning; Channel.RAIN -> R.drawable.ic_drop; Channel.BRIEFING -> R.drawable.ic_day }
        // The notification follows the phone's theme, whatever the app's own is.
        val scheme = schemeOf(context, prefs.copy(theme = ThemeMode.SYSTEM), night)
        val b = NotificationCompat.Builder(context, n.channel.id)
            .setSmallIcon(icon).setColor((if (warning) scheme.error else scheme.primary).toArgb())
            .setContentTitle(n.title).setContentText(n.text).setStyle(NotificationCompat.BigTextStyle().bigText(if (warning) "${n.text}\n\n${n.more}" else n.more))
            .setContentIntent(open(n, if (n.channel == Channel.RAIN) "radar" else "weather"))
            .setSilent(n.quiet).setAutoCancel(true).setTimeoutAfter((n.until - now.epochSecond).coerceAtLeast(60) * 1000)
        if (n.channel != Channel.BRIEFING) b.addAction(R.drawable.ic_radar, "Radar", open(n, "radar"))
        if (n.code != null) b.setLargeIcon(weatherPicture(n.code, true, GlyphColors.of(IconStyle.COLORFUL, scheme, night), PICTURE).asAndroidBitmap())
        phone.notify(n.tag, ID, b.build())
    }

    fun remove(tag: String) = phone.cancel(tag, ID)

    private fun open(n: Notice, screen: String): PendingIntent =
        PendingIntent.getActivity(context, "$screen ${n.tag}".hashCode(), MainActivity.intent(context, screen, n.place), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private companion object {
        /** Notices are told apart by their tags. */
        const val ID = 1
        const val PICTURE = 192
    }
}
