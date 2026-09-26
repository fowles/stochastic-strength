package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.data.transaction
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * History's export/import minus the file dialogs: [BackupManager] and the backup JSON over the
 * iOS database (a file DB on `BundledSQLiteDriver`, whose `transaction {}` is
 * `useWriterConnection { immediateTransaction { … } }`). On Android the same path is covered by
 * `BackupManagerTest` and `BackupRoundTripTest`, which run only on a device.
 */
class IosBackupRoundTripTest {
    @OptIn(ExperimentalForeignApi::class)
    private val path = NSTemporaryDirectory() + "ios-backup-test-${nowMs()}.db"
    private val db: AppDatabase = buildAppDatabase(path)
    private val repository = WorkoutRepository(db)
    private val backupManager = BackupManager(db, repository)

    @OptIn(ExperimentalForeignApi::class)
    @AfterTest
    fun cleanUp() {
        db.close()
        listOf("", "-wal", "-shm").forEach { NSFileManager.defaultManager.removeItemAtPath(path + it, null) }
    }

    /** One finished session with one Bench Press set, starting at [startTime]. */
    private suspend fun logSession(startTime: Long): Long {
        val exerciseId = db.exerciseDao().getAll().firstOrNull { it.name == "Bench Press" }?.id
            ?: db.exerciseDao().insert(
                Exercise(id = 0, name = "Bench Press", primaryMuscle = MuscleGroup.CHEST, equipment = Equipment.BARBELL)
            )
        val sessionId = db.workoutSessionDao().insert(WorkoutSession(startTime = startTime, endTime = startTime + 1_000))
        db.workoutSetDao().insert(
            WorkoutSet(
                sessionId = sessionId, exerciseId = exerciseId, setNumber = 1,
                targetWeight = 60f, targetReps = 5, actualReps = 5, feedback = SetFeedback.RIR_2_4,
                completedAt = startTime + 500,
            )
        )
        return sessionId
    }

    private suspend fun exportJson(): String = BackupJsonBuilder.build(backupManager.export())

    @Test
    fun destructiveImportRestoresExactlyTheExportedHistory() = runBlocking {
        logSession(startTime = 1_000)
        val exercisesBefore = db.exerciseDao().getAll().map { it.id to it.name }
        val json = exportJson()
        logSession(startTime = 5_000) // logged after the export: Replace all must drop it

        backupManager.importDestructive(BackupJsonParser.parse(json))

        assertEquals(listOf(1_000L), db.workoutSessionDao().getAll().map { it.startTime })
        assertEquals(1, db.workoutSetDao().getAll().size)
        // A destructive import that dropped or re-numbered exercises must not pass: sets above
        // reference exerciseId by the ids restored here.
        assertEquals(exercisesBefore, db.exerciseDao().getAll().map { it.id to it.name })
    }

    @Test
    fun additiveImportBringsBackADeletedSessionAndIsIdempotent() = runBlocking {
        logSession(startTime = 1_000)
        val deleted = logSession(startTime = 2_000)
        val backup = BackupJsonParser.parse(exportJson())
        repository.deleteSession(deleted)

        val first = backupManager.importAdditive(backup)
        assertEquals(1, first.sessionsAdded)
        assertEquals(0, first.exercisesCreated)
        assertEquals(setOf(1_000L, 2_000L), db.workoutSessionDao().getAll().map { it.startTime }.toSet())
        assertEquals(2, db.workoutSetDao().getAll().size)

        assertEquals(0, backupManager.importAdditive(backup).sessionsAdded, "re-importing adds nothing")
    }

    /** A second, empty database proves additive import creates rows it has never seen. */
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun additiveImportCreatesExercisesMissingFromTheTargetDatabase() = runBlocking {
        logSession(startTime = 1_000)
        val backup = BackupJsonParser.parse(exportJson())

        val otherPath = NSTemporaryDirectory() + "ios-backup-test-other-${nowMs()}.db"
        val otherDb = buildAppDatabase(otherPath)
        try {
            val otherRepository = WorkoutRepository(otherDb)
            val otherBackupManager = BackupManager(otherDb, otherRepository)

            val result = otherBackupManager.importAdditive(backup)

            assertEquals(1, result.sessionsAdded)
            assertEquals(1, result.exercisesCreated)
            assertEquals(listOf("Bench Press"), otherDb.exerciseDao().getAll().map { it.name })
            assertEquals(listOf(1_000L), otherDb.workoutSessionDao().getAll().map { it.startTime })
        } finally {
            otherDb.close()
            listOf("", "-wal", "-shm").forEach { NSFileManager.defaultManager.removeItemAtPath(otherPath + it, null) }
        }
    }

    @Test
    fun transactionRollsBackOnException() = runBlocking {
        val before = db.workoutSessionDao().getAll()

        assertFailsWith<IllegalStateException> {
            db.transaction {
                db.workoutSessionDao().insert(WorkoutSession(startTime = 9_000, endTime = 9_500))
                error("boom")
            }
        }

        // The iOS `transaction {}` actual (useWriterConnection { immediateTransaction { ... } })
        // must roll the insert back along with the exception, exactly as importDestructive
        // relies on when it clears every table before reinserting.
        assertEquals(before, db.workoutSessionDao().getAll())
        assertTrue(db.workoutSessionDao().getAll().none { it.startTime == 9_000L })
    }
}
