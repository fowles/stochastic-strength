package io.github.fowles.stochastic_strength.ui.history

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.fowles.stochastic_strength.StochasticStrengthApp
import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Round-trips a logged session through [HistoryViewModel.exportJson] / [HistoryViewModel.importJson]
 * — the byte-level halves of the FileKit-backed export/import flow, split out so this doesn't need
 * a real [io.github.fowles.filekit.PlatformFile] or system dialog to exercise.
 *
 * Mirrors [SavedWorkoutsViewModelsTest]'s in-memory-database setup and
 * `core`'s `BackupManagerTest.seed()` for the logged session.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: WorkoutRepository
    private lateinit var backupManager: BackupManager
    private lateinit var viewModel: HistoryViewModel

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as StochasticStrengthApp
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = WorkoutRepository(db)
        backupManager = BackupManager(db, repository)
        viewModel = HistoryViewModel(app.container, repository, backupManager)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun logSession() {
        db.exerciseDao().insert(
            Exercise(id = 0, name = "Bench Press", primaryMuscle = MuscleGroup.CHEST, equipment = Equipment.BARBELL)
        )
        val sid = db.workoutSessionDao().insert(WorkoutSession(startTime = 1000, endTime = 2000))
        db.workoutSetDao().insert(
            WorkoutSet(
                sessionId = sid, exerciseId = 1, setNumber = 1,
                targetWeight = 60f, targetReps = 5, actualReps = 5, feedback = SetFeedback.RIR_2_4,
                completedAt = 1500,
            )
        )
    }

    @Test
    fun destructiveImport_replacesHistory_additiveImport_skipsTheExistingSession() = runBlocking {
        logSession()
        val sessionCountBefore = db.workoutSessionDao().getAll().size

        val json = viewModel.exportJson()

        val destructiveMessage = viewModel.importJson(json, ImportMode.DESTRUCTIVE)
        assertEquals("History replaced.", destructiveMessage)
        assertEquals(sessionCountBefore, db.workoutSessionDao().getAll().size)

        val additiveMessage = viewModel.importJson(json, ImportMode.ADDITIVE)
        assertTrue(additiveMessage.startsWith("Imported 0 sessions"))
    }
}
