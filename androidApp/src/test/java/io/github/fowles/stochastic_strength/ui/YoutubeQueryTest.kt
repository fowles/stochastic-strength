// Temporary: this test reaches `internal` :ui code from :androidApp until Task 14 moves it into :ui.
@file:Suppress("INVISIBLE_REFERENCE")

package io.github.fowles.stochastic_strength.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** [encodeQuery] reimplements what `android.net.Uri.encode` did for the YouTube search query. */
class YoutubeQueryTest {
    @Test
    fun encodeQuery_spacesAndWords_areEncoded() {
        assertEquals(
            "bench%20press%20proper%20form%20tutorial",
            encodeQuery("bench press proper form tutorial"),
        )
    }

    @Test
    fun encodeQuery_nonAsciiAndAmpersand_arePercentEncoded() {
        assertEquals("t%C3%A9st%26x", encodeQuery("tést&x"))
    }

    @Test
    fun encodeQuery_parensPassThrough() {
        assertEquals("Row%20(cable)", encodeQuery("Row (cable)"))
    }
}
