package io.github.fowles.stochastic_strength.ui

import io.github.fowles.stochastic_strength.AppContainer
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import io.github.fowles.stochastic_strength.platform.LocationProvider

/**
 * An [AppContainer] over the test's own [database], with inert platform pieces. `:ui` has no
 * Application of its own to borrow a container from, and a ViewModel that reads the container's
 * database should see the same rows the test wrote.
 */
fun testAppContainer(database: AppDatabase): AppContainer = AppContainer(
    database = database,
    tokenVault = object : TokenVault {
        override fun save(accessToken: String, refreshToken: String, expiresAt: Long) = Unit
        override fun load() = StoredTokens(null, null, 0L)
        override fun clear() = Unit
    },
    stravaCredentials = StravaCredentials("", ""),
    stravaNotifier = object : StravaNotifier {
        override fun uploadResult(success: Boolean, error: String?) = Unit
        override fun exportCancelled() = Unit
        override fun exportError(details: String?) = Unit
    },
    logger = { _, _ -> },
    locationProvider = object : LocationProvider {
        override suspend fun currentCoords() = null
        override suspend fun reverseGeocode(lat: Double, lng: Double) = null
    },
)
