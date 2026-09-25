package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.domain.GoldenFixtures
import io.github.fowles.stochastic_strength.domain.assertJsonEquivalent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupGoldenTest {
    private val golden = File("src/jvmTest/resources/golden/backup.json").readText()

    @Test
    fun export_isEquivalentToPreKmpOutput() =
        assertJsonEquivalent(golden, BackupJsonBuilder.build(GoldenFixtures.backup()))

    @Test
    fun preKmpExport_importsToTheSameBackup() =
        assertEquals(GoldenFixtures.backup(), BackupJsonParser.parse(golden))
}
