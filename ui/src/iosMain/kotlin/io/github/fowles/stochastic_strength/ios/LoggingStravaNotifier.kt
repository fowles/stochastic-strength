package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.platform.Logger

/** Until 3c's local notifications: Strava outcomes go to the log only. */
class LoggingStravaNotifier(private val logger: Logger) : StravaNotifier {
    override fun uploadResult(success: Boolean, error: String?) =
        if (success) logger.info(TAG, "Exported to Strava") else logger.warn(TAG, "Strava export failed: ${error ?: "unknown error"}")

    override fun exportCancelled() = logger.info(TAG, "Strava export cancelled")

    override fun exportError(details: String?) = logger.warn(TAG, "Strava export error: ${details ?: "unknown"}")

    private companion object { const val TAG = "StravaExport" }
}
