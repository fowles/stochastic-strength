package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.domain.backup.BackupJsonBuilder
import io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilder
import java.io.File
import java.util.TimeZone
import org.junit.Test

/** One-shot recorder of the pre-KMP serializers' output. Deleted in Task 5. */
class GoldenCaptureTest {
    @Test
    fun capture() {
        // Strava's utc_offset depends on the zone; pin one with DST so the offset is non-trivial.
        val previousDefault = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val dir = File("src/test/resources/golden").apply { mkdirs() }
            File(dir, "backup.json").writeText(BackupJsonBuilder.build(GoldenFixtures.backup()))
            File(dir, "strava.json").writeText(
                StravaJsonBuilder().build(GoldenFixtures.stravaSession(), GoldenFixtures.stravaSets(), GoldenFixtures.stravaNames())
            )
        } finally {
            TimeZone.setDefault(previousDefault)
        }
    }
}
