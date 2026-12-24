package com.l0gic0l.materialradar.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.l0gic0l.materialradar.core.LatLon
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Finds the phone. */
interface Locator {
    val allowed: Boolean

    /** Whether it may also do so while the app is not open. */
    val allowedInBackground: Boolean

    /** Where the phone is, or null when that cannot be found out. */
    suspend fun find(): LatLon?

    /** Town and country at a point, if the phone knows; the phone's maker decides who answers. */
    suspend fun name(at: LatLon): Pair<String, String>?
}

/** Asks Android itself, so it works without Google's services. A position within a kilometer or two will do. */
class PhoneLocator(private val context: Context) : Locator {
    private val manager = context.getSystemService(LocationManager::class.java)

    private fun has(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    override val allowed: Boolean get() = has(Manifest.permission.ACCESS_COARSE_LOCATION) || has(Manifest.permission.ACCESS_FINE_LOCATION)
    override val allowedInBackground: Boolean get() = allowed && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    @SuppressLint("MissingPermission") // Checked in [allowed].
    override suspend fun find(): LatLon? {
        if (!allowed || !LocationManagerCompat.isLocationEnabled(manager)) return null
        val providers = manager.getProviders(true)
        val known = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < FRESH) return known.at
        val order = listOf(FUSED, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { it in providers }
        for (provider in order) withTimeoutOrNull(if (provider == LocationManager.GPS_PROVIDER) 30_000L else 8_000L) { ask(provider) }?.let { return it.at }
        return known?.at
    }

    @SuppressLint("MissingPermission")
    private suspend fun ask(provider: String): Location? = suspendCancellableCoroutine { c ->
        val signal = CancellationSignal()
        c.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { if (c.isActive) c.resume(it) }
        } catch (e: SecurityException) {
            // Only the coarse position was allowed, and this one is finer.
            if (c.isActive) c.resume(null)
        }
    }

    override suspend fun name(at: LatLon): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        val coarse = at.coarse()
        @Suppress("DEPRECATION") // The one with a listener is not there before Android 13.
        val found = runCatching { Geocoder(context).getFromLocation(coarse.lat, coarse.lon, 1)?.firstOrNull() }.getOrNull() ?: return@withContext null
        val town = found.locality ?: found.subAdminArea ?: found.adminArea ?: return@withContext null
        town to listOfNotNull(found.adminArea?.takeIf { it != town }, found.countryName).joinToString(", ")
    }

    private val Location.at get() = LatLon(latitude, longitude)

    private companion object {
        /** LocationManager.FUSED_PROVIDER, which only later versions of Android name. */
        const val FUSED = "fused"
        const val FRESH = 5 * 60 * 1000L
    }
}
