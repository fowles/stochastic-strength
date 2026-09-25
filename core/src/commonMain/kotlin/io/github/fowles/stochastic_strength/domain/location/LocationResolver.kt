package io.github.fowles.stochastic_strength.domain.location

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.platform.LocationProvider
import io.github.fowles.stochastic_strength.platform.Logger
import io.github.fowles.stochastic_strength.util.Decimal
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where the user is standing, as a [KnownLocation] id: the nearest known location within
 * [MATCH_RADIUS_M] of the fix, or a new row for an unknown spot. Location only ever narrows equipment,
 * so it must never block a workout: every platform call is bounded, and a missing fix is "unavailable".
 */
class LocationResolver(
    private val db: AppDatabase,
    private val provider: LocationProvider,
    private val logger: Logger,
) {
    data class Resolved(val locationId: Long?, val locationName: String?, val pendingGeocode: PendingGeocode?)
    data class PendingGeocode(val locationId: Long, val lat: Double, val lng: Double, val placeholder: String)

    suspend fun resolve(): Resolved {
        // The platform's fix can hang indefinitely (no cached fix on some emulators/devices).
        val coords = withTimeoutOrNull(LOCATION_TIMEOUT_MS) { provider.currentCoords() }
        if (coords == null) {
            logger.info(TAG, "Location unavailable (null or timed out after ${LOCATION_TIMEOUT_MS}ms)")
            return Resolved(null, null, null)
        }
        val (lat, lng) = coords
        val match = db.knownLocationDao().getAll()
            .map { it to haversineMeters(lat, lng, it.latitude, it.longitude) }
            .filter { (_, meters) -> meters <= MATCH_RADIUS_M }
            .minByOrNull { (_, meters) -> meters }?.first
        if (match != null) return Resolved(match.id, match.name, null)
        // Insert straight away under a coordinate placeholder, so the locationId (and thus equipment
        // filtering) exists without waiting on the network geocoder; the name follows later.
        val placeholder = coordinateName(lat, lng)
        val id = db.knownLocationDao().insert(KnownLocation(name = placeholder, latitude = lat, longitude = lng))
        return Resolved(id, placeholder, PendingGeocode(id, lat, lng, placeholder))
    }

    suspend fun nameFromGeocode(pending: PendingGeocode): String? {
        val name = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { provider.reverseGeocode(pending.lat, pending.lng) }
        if (name == null) logger.info(TAG, "reverseGeocode gave nothing within ${GEOCODE_TIMEOUT_MS}ms; keeping coordinates")
        if (name == null || name == pending.placeholder) return null
        db.knownLocationDao().updateName(pending.locationId, name)
        return name
    }

    private fun coordinateName(lat: Double, lng: Double) = "${Decimal.format(lat, 4)}, ${Decimal.format(lng, 4)}"

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = (lat2 - lat1).toRadians()
        val dLon = (lon2 - lon1).toRadians()
        val a = sin(dLat / 2).pow(2) +
            cos(lat1.toRadians()) * cos(lat2.toRadians()) * sin(dLon / 2).pow(2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun Double.toRadians() = this * PI / 180

    companion object {
        private const val TAG = "LocationResolver"
        const val LOCATION_TIMEOUT_MS = 5_000L
        // Runs off the workout-start path, so it can wait longer; the bound only stops a stalled
        // request leaking forever.
        const val GEOCODE_TIMEOUT_MS = 15_000L
        const val MATCH_RADIUS_M = 100.0
    }
}
