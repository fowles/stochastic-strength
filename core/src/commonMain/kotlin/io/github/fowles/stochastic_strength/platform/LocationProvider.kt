package io.github.fowles.stochastic_strength.platform

/** The device's position and a human name for it: fused location + Geocoder on Android, CoreLocation on iOS. */
interface LocationProvider {
    /** The current fix, or null when unavailable or denied. May be slow or never return: callers bound it. */
    suspend fun currentCoords(): Pair<Double, Double>?

    /** A street-or-town name for a point, or null when there's no geocoder or no answer. Callers bound it. */
    suspend fun reverseGeocode(lat: Double, lng: Double): String?
}
