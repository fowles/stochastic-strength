package io.github.fowles.stochastic_strength.domain.location

/**
 * The name a new location gets from its reverse-geocoded address — "12 High St Springfield", else
 * "Springfield, IL" — or null when the address has neither a street nor a town. Shared so Android's
 * Geocoder and iOS's CLGeocoder name places the same way.
 */
fun addressName(subThoroughfare: String?, thoroughfare: String?, locality: String?, adminArea: String?): String? =
    when {
        thoroughfare != null -> listOfNotNull(subThoroughfare, thoroughfare, locality).joinToString(" ")
        locality != null -> listOfNotNull(locality, adminArea).joinToString(", ")
        else -> null
    }
