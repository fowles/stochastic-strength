package io.github.fowles.stochastic_strength.ios

import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredTokensDecodingTest {

    @Test
    fun validObjectDecodesToTokens() {
        val json = """{"accessToken":"access","refreshToken":"refresh","expiresAt":1700000000}"""
        assertEquals(StoredTokens("access", "refresh", 1_700_000_000L), decodeStoredTokens(json))
    }

    @Test
    fun missingExpiresAtDefaultsToZero() {
        val json = """{"accessToken":"access","refreshToken":"refresh"}"""
        assertEquals(StoredTokens("access", "refresh", 0L), decodeStoredTokens(json))
    }

    @Test
    fun notJsonReadsAsLoggedOut() {
        assertEquals(StoredTokens(null, null, 0L), decodeStoredTokens("not json"))
    }

    @Test
    fun fieldThatIsAnObjectReadsAsLoggedOut() {
        val json = """{"accessToken":{"nested":"value"},"refreshToken":"refresh","expiresAt":1}"""
        assertEquals(StoredTokens(null, null, 0L), decodeStoredTokens(json))
    }

    @Test
    fun fieldThatIsAnArrayReadsAsLoggedOut() {
        val json = """{"accessToken":["a","b"],"refreshToken":"refresh","expiresAt":1}"""
        assertEquals(StoredTokens(null, null, 0L), decodeStoredTokens(json))
    }
}
