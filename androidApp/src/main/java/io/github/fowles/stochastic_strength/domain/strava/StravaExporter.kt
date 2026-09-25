package io.github.fowles.stochastic_strength.domain.strava

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import io.github.fowles.stochastic_strength.BuildConfig
import io.github.fowles.stochastic_strength.R
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.domain.CircuitStructure
import io.github.fowles.stochastic_strength.domain.WeightFormatter
import io.github.fowles.stochastic_strength.domain.WeightFormatter.formatQuantity
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlin.random.Random

class StravaExporter(
    private val db: AppDatabase,
    private val tokenStore: StravaTokenStore,
    private val jsonBuilder: StravaJsonBuilder,
    private val workoutRepository: WorkoutRepository,
    private val context: Context,
    private val apiClient: StravaApiClient,
) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    // Set by StravaCallbackActivity when the token exchange throws; read (and cleared)
    // by the controller on resume to tell a real auth failure from a plain user cancel.
    @Volatile
    private var lastAuthError: String? = null

    fun recordAuthError(message: String?) { lastAuthError = message }
    fun consumeAuthError(): String? = lastAuthError.also { lastAuthError = null }

    init {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Strava Export", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Notifications for Strava workout exports" }
        )
    }

    fun notifyUploadResult(success: Boolean, error: String? = null) {
        val (title, text) = if (success)
            "Exported to Strava!" to "Your workout has been uploaded."
        else
            "Strava export failed" to (error ?: "Unknown error")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, title, Toast.LENGTH_SHORT).show()
        }
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(5_000)
            .build()
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
    fun notifyExportCancelled() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, "Strava Export Cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    fun notifyExportError(details: String?) {
        val text = if (details.isNullOrBlank()) "Strava Export Error"
            else "Strava Export Error: $details"
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    fun getAuthUrl(): String = StravaApiClient.buildAuthUrl(BuildConfig.STRAVA_CLIENT_ID)

    fun isAuthenticated(): Boolean = tokenStore.isAuthenticated()

    fun clearTokens() = tokenStore.clearTokens()

    suspend fun handleAuthCallback(code: String) {
        val tokens = apiClient.exchangeCode(
            BuildConfig.STRAVA_CLIENT_ID,
            BuildConfig.STRAVA_CLIENT_SECRET,
            code,
        )
        tokenStore.saveTokens(tokens.accessToken, tokens.refreshToken, tokens.expiresAt)
    }

    /**
     * A 401 mid-export means the user revoked the app on Strava while our token still looked
     * valid: drop the tokens so the caller's auth path reconnects instead of failing until expiry.
     */
    suspend fun exportSession(sessionId: Long, weightUnit: WeightUnit): Long = try {
        uploadSession(sessionId, weightUnit)
    } catch (e: StravaAuthException) {
        tokenStore.clearTokens()
        throw e
    }

    private suspend fun uploadSession(sessionId: Long, weightUnit: WeightUnit): Long {
        val accessToken = ensureValidToken()

        val session = db.workoutSessionDao().getById(sessionId)
            ?: throw IOException("Session $sessionId not found")
        val sets = db.workoutSetDao().getSetsForSession(sessionId)
        val exerciseIds = sets.map { it.exerciseId }.distinct()
        val exerciseById = db.exerciseDao().getByIds(exerciseIds).associateBy { it.id }
        val nameById = exerciseById.mapValues { (_, ex) -> ex.name }

        val durationMs = (session.endTime ?: session.startTime) - session.startTime
        val name = buildWorkoutName()
        val highlight = workoutRepository.buildSessionHighlight(
            sessionId = sessionId,
            weightUnit = weightUnit,
            nowMs = nowMs(),
            random = Random(sessionId),
        )
        val description = buildDescription(highlight, sets, exerciseById, durationMs, weightUnit)
        val jsonBody = jsonBuilder.build(session, sets, nameById)
        val uploadId = apiClient.uploadJson(
            accessToken, jsonBody, name, description,
            externalId = StravaApiClient.uploadExternalId(sessionId),
        )
        repeat(20) {
            val activityId = apiClient.pollUpload(accessToken, uploadId)
            if (activityId != null) return activityId
            delay(1500)
        }
        throw IOException("Timed out waiting for Strava to process the upload")
    }

    private suspend fun ensureValidToken(): String {
        tokenStore.getValidAccessToken()?.let { return it }
        val refreshToken = tokenStore.getRefreshToken()
            ?: throw IOException("Not authenticated with Strava")
        try {
            val tokens = apiClient.refreshToken(
                BuildConfig.STRAVA_CLIENT_ID,
                BuildConfig.STRAVA_CLIENT_SECRET,
                refreshToken,
            )
            tokenStore.saveTokens(tokens.accessToken, tokens.refreshToken, tokens.expiresAt)
            return tokens.accessToken
        } catch (e: StravaAuthException) {
            tokenStore.clearTokens()
            throw e
        }
    }

    private fun buildWorkoutName(): String =
        "${ADJECTIVES.random()} ${STRENGTHS.random()} ${WORKOUT_NOUNS.random()}"

    companion object {
        private const val CHANNEL_ID = "strava_export"
        private const val NOTIFICATION_ID = 1002

        /**
         * Pure builder for the Strava activity description: an optional inspirational
         * highlight at the top, then each exercise (in workout order — [sets] is grouped by
         * first appearance, circuit members under one "Circuit ×N: A + B" heading naming them),
         * then duration and footer.
         */
        internal fun buildDescription(
            highlight: String,
            sets: List<WorkoutSet>,
            exerciseById: Map<Long, Exercise>,
            durationMs: Long,
            weightUnit: WeightUnit,
        ): String {
            // groupBy preserves first-appearance order, so exercises list in workout order.
            val setsByExercise = sets.groupBy { it.exerciseId }.entries.toList()
            val sb = StringBuilder()

            if (highlight.isNotBlank()) {
                sb.append(highlight).append("\n\n")
            }

            val blocks = CircuitStructure.blocksBy(setsByExercise, { it.value.first().circuitId }, { it.value.size })
            for (block in blocks) {
                // A single member left (stopped mid-round, or the others ended early) is not a circuit.
                if (block.isCircuit) {
                    val names = block.indices.mapNotNull { exerciseById[setsByExercise[it].key]?.name }
                    sb.append("Circuit ×${block.rounds}: ${names.joinToString(" + ")}\n")
                }
                for (i in block.indices) {
                    val (id, exerciseSets) = setsByExercise[i]
                    val exercise = exerciseById[id] ?: continue
                    sb.append(exercise.name).append('\n')
                    for (set in exerciseSets) {
                        val quantity = if (set.durationSeconds != null) "${set.durationSeconds}s"
                            else formatQuantity(set.actualReps ?: set.targetReps, exercise.isTimed)
                        val weightSuffix = if (set.targetWeight > 0f)
                            " @ ${WeightFormatter.format(set.targetWeight, weightUnit)}"
                        else ""
                        sb.append("$quantity$weightSuffix - ${feedbackEmoji(set.feedback)}\n")
                    }
                    sb.append('\n')
                }
            }

            val totalSec = durationMs / 1000
            val mins = totalSec / 60
            val secs = totalSec % 60
            sb.append("Duration: $mins:${secs.toString().padStart(2, '0')}")
            sb.append("\n\nUploaded from Stochastic Strength")

            return sb.toString()
        }

        private fun feedbackEmoji(feedback: SetFeedback?): String = when (feedback) {
            SetFeedback.TOO_HARD -> "🔴"
            SetFeedback.HURT -> "🤕"
            SetFeedback.RIR_0_1 -> "✅"
            SetFeedback.RIR_2_4 -> "💪"
            SetFeedback.RIR_5_PLUS -> "😌"
            null -> "—"
        }

        private val ADJECTIVES = listOf(
            "Stochastic", "Capricious", "Serendipitous", "Haphazard", "Aleatory",
            "Mercurial", "Erratic", "Fortuitous", "Whimsical", "Impromptu",
            "Spontaneous", "Arbitrary", "Incidental", "Unpredictable", "Chaotic",
            "Probabilistic", "Nondeterministic", "Random", "Entropic", "Brownian",
            "Quantum", "Unforeseen", "Improvised", "Freewheeling", "Extemporaneous",
            "Wayward", "Untamed", "Emergent", "Turbulent", "Kaleidoscopic",
            "Roving", "Vagrant", "Dicey", "Monte-Carlo", "Unscripted",
            "Bayesian", "Markovian", "Ergodic", "Annealed", "Heuristic",
            "Volatile", "Scattershot", "Slapdash", "Peripatetic", "Rambunctious",
            "Untrammeled", "Feral", "Anarchic", "Herculean", "Promethean",
        )
        private val STRENGTHS = listOf(
            "Power", "Might", "Brawn", "Vigor", "Grit", "Strength",
            "Mettle", "Fortitude", "Prowess", "Sinew", "Tenacity",
            "Muscle", "Thew", "Potency", "Puissance", "Iron",
            "Steel", "Moxie", "Gumption", "Hustle", "Ferocity",
            "Wrath", "Gains", "Swole", "Heft", "Oomph",
            "Vim", "Verve", "Torque", "Payload", "Clout",
            "Hypertrophy", "Wallop", "Beef", "Bulk", "Pep",
            "Zeal", "Chutzpah", "Horsepower", "Wattage", "Voltage",
            "Thunder", "Fury", "Valor", "Dynamism", "Momentum",
            "Leverage", "Traction", "Stoutness", "Gusto",
        )
        private val WORKOUT_NOUNS = listOf(
            "Gauntlet", "Odyssey", "Quest", "Ritual", "Grind", "Workout",
            "Endeavor", "Foray", "Sortie", "Romp", "Reckoning", "Session",
            "Escapade", "Expedition", "Pilgrimage", "Crusade", "Campaign",
            "Excursion", "Caper", "Undertaking", "Saga", "Voyage",
            "Jaunt", "Symposium", "Ordeal", "Bacchanal", "Communion",
            "Séance", "Summit", "Tribunal", "Recital", "Pageant",
            "Rite", "Vigil", "Jubilee", "Jamboree", "Hootenanny",
            "Rumpus", "Shindig", "Kerfuffle", "Melee", "Skirmish",
            "Siege", "Conclave", "Audit", "Inquest", "Referendum",
            "Filibuster", "Safari", "Walkabout",
        )
    }
}
