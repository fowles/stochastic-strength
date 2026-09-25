package io.github.fowles.stochastic_strength.domain.strava

import io.ktor.http.content.PartData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StravaUploadBodyTest {
    @Test
    fun externalIdIsKeyedOnSession() {
        // Distinct sessions must produce distinct external ids so Strava does not
        // collapse two different workouts onto one activity.
        assertEquals(
            "stochastic-strength-session-11",
            StravaApiClient.uploadExternalId(11),
        )
        assertTrue(
            StravaApiClient.uploadExternalId(10) != StravaApiClient.uploadExternalId(11),
        )
    }

    @Test
    fun uploadBodyIncludesExternalIdPart() {
        val parts = StravaApiClient.buildUploadParts(
            jsonBody = """{"version":"1.0"}""",
            name = "Test Workout",
            description = "desc",
            externalId = "stochastic-strength-session-11",
        )
        val external = parts.filterIsInstance<PartData.FormItem>().single { it.name == "external_id" }
        assertEquals("stochastic-strength-session-11", external.value)
        val file = parts.single { it.name == "file" }
        assertTrue("the JSON travels as a file part", file is PartData.BinaryItem)
        assertEquals(
            listOf("data_type", "sport_type", "name", "description", "external_id", "file"),
            parts.map { it.name },
        )
    }
}
