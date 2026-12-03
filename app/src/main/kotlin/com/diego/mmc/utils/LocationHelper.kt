/**
 * M Music v1.10 (#106–#107 lugares): ubicación actual del teléfono.
 *
 * Devuelve la ubicación con el GPS del sistema, sin internet y sin
 * servicios de Google: primero la última conocida si es reciente, si no
 * pide una nueva con un tiempo límite.
 */
package com.diego.mmc.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object LocationHelper {
    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    suspend fun currentLocation(context: Context): Location? {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = locationManager.getProviders(true)
        for (provider in providers) {
            val last = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            if (last != null && System.currentTimeMillis() - last.time < 10 * 60 * 1000) {
                return last
            }
        }
        return withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val listener =
                    object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            locationManager.removeUpdates(this)
                            if (cont.isActive) cont.resume(location)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    }
                val provider =
                    if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                        LocationManager.GPS_PROVIDER
                    } else {
                        LocationManager.NETWORK_PROVIDER
                    }
                runCatching {
                    locationManager.requestSingleUpdate(provider, listener, null)
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
                cont.invokeOnCancellation {
                    runCatching { locationManager.removeUpdates(listener) }
                }
            }
        }
    }
}
