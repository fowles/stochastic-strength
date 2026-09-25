package io.github.fowles.stochastic_strength.domain.strava

/** The app's Strava API client id/secret — build-time values each platform supplies. */
data class StravaCredentials(val clientId: String, val clientSecret: String)
