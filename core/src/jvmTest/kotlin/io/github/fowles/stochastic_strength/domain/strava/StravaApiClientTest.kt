package io.github.fowles.stochastic_strength.domain.strava

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StravaApiClientTest {
    private fun client(status: HttpStatusCode, body: String) = StravaApiClient(
        HttpClient(MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }),
        logger = { _, _ -> },
    )

    @Test
    fun authUrl_carriesTheSameParametersAsBefore() {
        val url = Url(StravaApiClient.buildAuthUrl("12345"))
        assertEquals("https://www.strava.com/oauth/authorize", "${url.protocol.name}://${url.host}${url.encodedPath}")
        assertEquals("12345", url.parameters["client_id"])
        assertEquals("https://io.github.fowles.stochastic_strength/strava/callback", url.parameters["redirect_uri"])
        assertEquals("code", url.parameters["response_type"])
        assertEquals("activity:write", url.parameters["scope"])
        assertEquals("auto", url.parameters["approval_prompt"])
    }

    @Test
    fun upload_prefersIdStr_elseId() = runBlocking {
        assertEquals("777", client(HttpStatusCode.Created, """{"id_str":"777","id":1}""").uploadJson("t", "{}", "n", "d", "e"))
        assertEquals("42", client(HttpStatusCode.Created, """{"id_str":null,"id":42}""").uploadJson("t", "{}", "n", "d", "e"))
    }

    @Test(expected = StravaAuthException::class)
    fun upload_401_isAnAuthFailure() = runBlocking<Unit> {
        client(HttpStatusCode.Unauthorized, """{"message":"Authorization Error"}""").uploadJson("t", "{}", "n", "d", "e")
    }

    @Test
    fun poll_pendingIsNull_duplicateReturnsActivity() = runBlocking {
        assertNull(client(HttpStatusCode.OK, """{"error":null,"activity_id":null}""").pollUpload("t", "1"))
        assertEquals(99L, client(HttpStatusCode.OK, """{"error":"duplicate of activity 99","activity_id":99}""").pollUpload("t", "1"))
    }

    @Test(expected = StravaAuthException::class)
    fun tokenExchange_400_isAnAuthFailure() = runBlocking<Unit> {
        client(HttpStatusCode.BadRequest, """{"message":"Bad Request"}""").exchangeCode("id", "secret", "code")
    }

    @Test
    fun tokenExchange_parsesTokens() = runBlocking {
        val t = client(HttpStatusCode.OK, """{"access_token":"a","refresh_token":"r","expires_at":1700000000}""")
            .exchangeCode("id", "secret", "code")
        assertEquals(TokenResponse("a", "r", 1_700_000_000L), t)
    }
}
