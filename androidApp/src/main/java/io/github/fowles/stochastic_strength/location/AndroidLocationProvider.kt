package io.github.fowles.stochastic_strength.location

import android.content.Context
import android.location.Geocoder
import com.google.android.gms.location.LocationServices
import io.github.fowles.stochastic_strength.platform.LocationProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class AndroidLocationProvider(private val context: Context) : LocationProvider {
    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    @Suppress("MissingPermission")
    override suspend fun currentCoords(): Pair<Double, Double>? = suspendCancellableCoroutine { cont ->
        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { loc -> cont.resume(loc?.let { it.latitude to it.longitude }) }
                .addOnFailureListener { cont.resume(null) }
        } catch (e: SecurityException) {
            // The workout starts whether or not the permission was granted; denied is just "unknown".
            cont.resume(null)
        }
    }

    override suspend fun reverseGeocode(lat: Double, lng: Double): String? {
        if (!Geocoder.isPresent()) return null
        return suspendCancellableCoroutine { cont ->
            try {
                Geocoder(context).getFromLocation(lat, lng, 1) { addresses ->
                    val addr = addresses.firstOrNull()
                    val name = when {
                        addr?.thoroughfare != null ->
                            listOfNotNull(addr.subThoroughfare, addr.thoroughfare, addr.locality)
                                .joinToString(" ")
                        addr?.locality != null ->
                            listOfNotNull(addr.locality, addr.adminArea).joinToString(", ")
                        else -> null
                    }
                    cont.resume(name)
                }
            } catch (_: Exception) {
                cont.resume(null)
            }
        }
    }
}
