package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.util.nowMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StravaTokenStoreLogicTest {
    private class MemoryVault : TokenVault {
        var tokens = StoredTokens(null, null, 0L)
        override fun save(accessToken: String, refreshToken: String, expiresAt: Long) {
            tokens = StoredTokens(accessToken, refreshToken, expiresAt)
        }
        override fun load() = tokens
        override fun clear() { tokens = StoredTokens(null, null, 0L) }
    }

    @Test
    fun validToken_requiresMoreThanAMinuteLeft() {
        val store = StravaTokenStore(MemoryVault())
        val nowSec = nowMs() / 1000
        store.saveTokens("a", "r", nowSec + 3600)
        assertEquals("a", store.getValidAccessToken())
        store.saveTokens("a", "r", nowSec + 30)
        assertNull(store.getValidAccessToken())
        assertTrue(store.isAuthenticated())
    }

    @Test
    fun undecryptableRefreshToken_meansLoggedOut() {
        val vault = MemoryVault().apply { tokens = StoredTokens("a", null, Long.MAX_VALUE) }
        assertFalse(StravaTokenStore(vault).isAuthenticated())
    }
}
