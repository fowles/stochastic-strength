package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.platform.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.content.PartData
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull

class StravaAuthException(message: String) : IOException(message)

data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

class StravaApiClient(
    private val http: HttpClient,
    private val logger: Logger,
) {
    suspend fun exchangeCode(clientId: String, clientSecret: String, code: String): TokenResponse =
        postForToken(parameters {
            append("client_id", clientId)
            append("client_secret", clientSecret)
            append("code", code)
            append("grant_type", "authorization_code")
        })

    suspend fun refreshToken(clientId: String, clientSecret: String, refreshToken: String): TokenResponse =
        postForToken(parameters {
            append("client_id", clientId)
            append("client_secret", clientSecret)
            append("refresh_token", refreshToken)
            append("grant_type", "refresh_token")
        })

    suspend fun uploadJson(
        accessToken: String,
        jsonBody: String,
        name: String,
        description: String,
        externalId: String,
    ): String {
        logger.info(TAG, "JSON upload (external_id=$externalId) body: ${jsonBody.take(1000)}")
        val response = http.submitFormWithBinaryData(UPLOAD_URL, buildUploadParts(jsonBody, name, description, externalId)) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        logger.info(TAG, "Upload response $code: $bodyStr")
        if (code == 401) throw StravaAuthException("Upload unauthorized: $bodyStr")
        if (!response.status.isSuccess()) throw IOException("Upload failed $code: $bodyStr")

        val json = Json.parseToJsonElement(bodyStr).jsonObject
        return json["id_str"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null }
            ?: json.getValue("id").jsonPrimitive.long.toString()
    }

    suspend fun pollUpload(accessToken: String, uploadId: String): Long? {
        val response = http.get("$UPLOAD_URL/$uploadId") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        logger.info(TAG, "Poll response $code: $bodyStr")
        if (code == 401) throw StravaAuthException("Poll unauthorized: $bodyStr")
        if (!response.status.isSuccess()) throw IOException("Poll failed $code: $bodyStr")

        val json = Json.parseToJsonElement(bodyStr).jsonObject
        val error = json["error"]?.jsonPrimitive?.contentOrNull
        if (!error.isNullOrEmpty()) {
            val isDuplicate = error.contains("duplicate", ignoreCase = true)
            val activityId = json.longOrNull("activity_id")
            if (isDuplicate && activityId != null) return activityId
            throw IOException(if (isDuplicate) "Already uploaded to Strava" else "Strava upload error: $error")
        }
        return json.longOrNull("activity_id")
    }

    private suspend fun postForToken(form: Parameters): TokenResponse {
        val response = http.submitForm(TOKEN_URL, form)
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        if (!response.status.isSuccess()) {
            val msg = "Token exchange failed $code: $bodyStr"
            if (code == 400 || code == 401) throw StravaAuthException(msg)
            throw IOException(msg)
        }
        val json = Json.parseToJsonElement(bodyStr).jsonObject
        return TokenResponse(
            accessToken = json.getValue("access_token").jsonPrimitive.content,
            refreshToken = json.getValue("refresh_token").jsonPrimitive.content,
            expiresAt = json.getValue("expires_at").jsonPrimitive.long,
        )
    }

    private fun JsonObject.longOrNull(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull

    companion object {
        private const val TAG = "StravaApiClient"
        private const val REDIRECT_URI = "https://io.github.fowles.stochastic_strength/strava/callback"
        private const val AUTH_BASE = "https://www.strava.com/oauth/authorize"
        private const val TOKEN_URL = "https://www.strava.com/oauth/token"
        private const val UPLOAD_URL = "https://www.strava.com/api/v3/uploads"

        /** OkHttp's old 30 s connect/read/write limits; no overall cap, as before. */
        fun defaultHttpClient(): HttpClient = HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = 30_000
            }
        }

        fun buildAuthUrl(clientId: String): String = URLBuilder(AUTH_BASE).apply {
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", REDIRECT_URI)
            parameters.append("response_type", "code")
            parameters.append("scope", "activity:write")
            parameters.append("approval_prompt", "auto")
        }.buildString()

        /**
         * A stable per-session key handed to Strava as the upload's `external_id`. Distinct
         * sessions get distinct ids so Strava does not collapse two different workouts onto one
         * activity (its manual/JSON-upload dedup is not keyed on start time); re-uploading the
         * SAME session reuses the key, which is exactly the case where a duplicate is correct.
         */
        fun uploadExternalId(sessionId: Long): String = "stochastic-strength-session-$sessionId"

        internal fun buildUploadParts(
            jsonBody: String,
            name: String,
            description: String,
            externalId: String,
        ): List<PartData> = formData {
            append("data_type", "json")
            append("sport_type", "WeightTraining")
            append("name", name)
            append("description", description)
            append("external_id", externalId)
            append("file", jsonBody.encodeToByteArray(), Headers.build {
                append(HttpHeaders.ContentType, "application/octet-stream")
                append(HttpHeaders.ContentDisposition, "filename=\"strava_export.json\"")
            })
        }
    }
}
