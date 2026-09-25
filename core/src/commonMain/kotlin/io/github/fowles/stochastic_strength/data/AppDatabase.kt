package io.github.fowles.stochastic_strength.data

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import io.github.fowles.stochastic_strength.data.dao.BaselineOverrideDao
import io.github.fowles.stochastic_strength.data.dao.ExerciseDao
import io.github.fowles.stochastic_strength.data.dao.ExerciseHurtStateDao
import io.github.fowles.stochastic_strength.data.dao.KnownLocationDao
import io.github.fowles.stochastic_strength.data.dao.LocationExcludedExerciseDao
import io.github.fowles.stochastic_strength.data.dao.SavedWorkoutDao
import io.github.fowles.stochastic_strength.data.dao.SessionPlanDao
import io.github.fowles.stochastic_strength.data.dao.UserProfileDao
import io.github.fowles.stochastic_strength.data.dao.WorkoutSessionDao
import io.github.fowles.stochastic_strength.data.dao.WorkoutSetDao
import io.github.fowles.stochastic_strength.data.model.BaselineOverride
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.ExerciseHurtState
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.data.model.LocationExcludedExercise
import io.github.fowles.stochastic_strength.data.model.SavedWorkout
import io.github.fowles.stochastic_strength.data.model.SavedWorkoutExercise
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow
import io.github.fowles.stochastic_strength.data.model.UserProfile
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet

@Database(
    entities = [
        Exercise::class,
        KnownLocation::class,
        LocationExcludedExercise::class,
        WorkoutSession::class,
        WorkoutSet::class,
        UserProfile::class,
        BaselineOverride::class,
        ExerciseHurtState::class,
        SavedWorkout::class,
        SavedWorkoutExercise::class,
        SessionPlan::class,
        SessionPlanRow::class,
    ],
    version = 22,
    exportSchema = true,
)
@TypeConverters(Converters::class)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun knownLocationDao(): KnownLocationDao
    abstract fun locationExcludedExerciseDao(): LocationExcludedExerciseDao
    abstract fun workoutSessionDao(): WorkoutSessionDao
    abstract fun workoutSetDao(): WorkoutSetDao
    abstract fun userProfileDao(): UserProfileDao
    abstract fun baselineOverrideDao(): BaselineOverrideDao
    abstract fun exerciseHurtStateDao(): ExerciseHurtStateDao
    abstract fun savedWorkoutDao(): SavedWorkoutDao
    abstract fun sessionPlanDao(): SessionPlanDao

    companion object {
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("UPDATE exercises SET equipment = 'BARBELL' WHERE name = 'Stiff-Leg Deadlift'")
                connection.execSQL("UPDATE exercises SET isUnilateral = 1 WHERE name IN ('Lunge', 'Pallof Press', 'Kettlebell Clean and Press')")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE exercises ADD COLUMN isTimed INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("UPDATE exercises SET isTimed = 1 WHERE name IN ('Plank', 'Mountain Climber')")
                connection.execSQL("ALTER TABLE workout_sets ADD COLUMN durationSeconds INTEGER")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE workout_sessions ADD COLUMN stravaActivityId INTEGER")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("UPDATE exercises SET primaryMuscle = 'HAMSTRINGS', secondaryMuscles = 'BACK,GLUTES' WHERE name = 'Deadlift'")
                connection.execSQL("UPDATE exercises SET primaryMuscle = 'HAMSTRINGS', secondaryMuscles = 'BACK' WHERE name = 'Good Morning'")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                // Convert baselineWeight from 10RM to 1RM: 1RM = 10RM * (1 + 10/30) = 10RM * 4/3
                // Rounded to nearest 0.5 kg increment to match internal storage convention.
                connection.execSQL("""
                    UPDATE muscle_group_strength
                    SET baselineWeight = ROUND(baselineWeight * 4.0 / 3.0 / 0.5) * 0.5
                """)
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS `baseline_change_log` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `muscleGroup` TEXT NOT NULL,
                        `previousBaseline` REAL NOT NULL,
                        `newBaseline` REAL NOT NULL,
                        `changeReason` TEXT NOT NULL,
                        `feedbacks` TEXT,
                        `sessionReps` INTEGER,
                        `minReductionFraction` REAL,
                        `timestamp` INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS `coefficient_change_log` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `exerciseId` INTEGER NOT NULL,
                        `previousCoefficient` REAL,
                        `coefficient` REAL NOT NULL,
                        `heuristicName` TEXT NOT NULL,
                        `heuristicMetadata` TEXT,
                        `computedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_coefficient_change_log_exerciseId` ON `coefficient_change_log` (`exerciseId`)")
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE workout_sets ADD COLUMN actualReps INTEGER")
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN actualRepsBackfilled INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Reshapes v11 → v12:
        //   - user_profile: drop actualRepsBackfilled (and prior derivedStateVersion column that was
        //     added in an old v12 migration); replace with the clean 5-column schema.
        //   - baseline_override: new input table (user-authored initial baselines + manual overrides).
        //   - exercise_hurt_state: new input table (hurt flag lifted out of exercises).
        //   - exercises: drop hurtFlag (recreate-table, since SQLite 3.32 lacks DROP COLUMN).
        //   - baseline_change_log → baseline_history: rename derived-state table.
        //   - coefficient_change_log → coefficient_history: rename derived-state table.
        //   - Migrate MANUAL_OVERRIDE rows from baseline_change_log to baseline_override.
        //   - Synthesize initial baseline rows per muscle into baseline_override.
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(connection: SQLiteConnection) {
                // 1. user_profile: drop actualRepsBackfilled, recreate-table.
                connection.execSQL("""
                    CREATE TABLE `user_profile_new` (
                        `id` INTEGER NOT NULL,
                        `sex` TEXT NOT NULL,
                        `strengthLevel` TEXT NOT NULL,
                        `weightUnit` TEXT NOT NULL,
                        `preferredExerciseCount` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                connection.execSQL("""
                    INSERT INTO user_profile_new (id, sex, strengthLevel, weightUnit, preferredExerciseCount)
                        SELECT id, sex, strengthLevel, weightUnit, preferredExerciseCount FROM user_profile
                """.trimIndent())
                connection.execSQL("DROP TABLE user_profile")
                connection.execSQL("ALTER TABLE user_profile_new RENAME TO user_profile")

                // 2. baseline_override (new input table).
                connection.execSQL("""
                    CREATE TABLE `baseline_override` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER,
                        `muscleGroup` TEXT NOT NULL,
                        `baselineWeight` REAL NOT NULL,
                        `asOf` INTEGER NOT NULL
                    )
                """.trimIndent())

                // 3. Move MANUAL_OVERRIDE rows from baseline_change_log to baseline_override.
                connection.execSQL("""
                    INSERT INTO baseline_override (sessionId, muscleGroup, baselineWeight, asOf)
                        SELECT sessionId, muscleGroup, newBaseline, timestamp
                        FROM baseline_change_log
                        WHERE changeReason = 'MANUAL_OVERRIDE'
                """.trimIndent())

                // 4. Synthesize initial baselines per muscle.
                connection.execSQL("""
                    INSERT INTO baseline_override (sessionId, muscleGroup, baselineWeight, asOf)
                        SELECT NULL, b1.muscleGroup, b1.previousBaseline, 0
                        FROM baseline_change_log b1
                        WHERE b1.id = (
                            SELECT MIN(b2.id) FROM baseline_change_log b2
                            WHERE b2.muscleGroup = b1.muscleGroup
                        )
                """.trimIndent())
                connection.execSQL("""
                    INSERT INTO baseline_override (sessionId, muscleGroup, baselineWeight, asOf)
                        SELECT NULL, muscleGroup, baselineWeight, 0
                        FROM muscle_group_strength
                        WHERE muscleGroup NOT IN (SELECT DISTINCT muscleGroup FROM baseline_change_log)
                """.trimIndent())

                // 5. exercise_hurt_state (new input table).
                connection.execSQL("""
                    CREATE TABLE `exercise_hurt_state` (
                        `exerciseId` INTEGER PRIMARY KEY NOT NULL,
                        `isHurt` INTEGER NOT NULL,
                        `asOf` INTEGER NOT NULL
                    )
                """.trimIndent())
                connection.execSQL("""
                    INSERT INTO exercise_hurt_state (exerciseId, isHurt, asOf)
                        SELECT id, hurtFlag, 0 FROM exercises WHERE hurtFlag = 1
                """.trimIndent())

                // 6. exercises: drop hurtFlag (recreate-table).
                // Column list from v11 11.json: id, name, primaryMuscle, secondaryMuscles, equipment,
                // isDisliked, hurtFlag, isUnilateral, isTimed
                connection.execSQL("""
                    CREATE TABLE `exercises_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `primaryMuscle` TEXT NOT NULL,
                        `secondaryMuscles` TEXT NOT NULL,
                        `equipment` TEXT NOT NULL,
                        `isDisliked` INTEGER NOT NULL,
                        `isUnilateral` INTEGER NOT NULL,
                        `isTimed` INTEGER NOT NULL
                    )
                """.trimIndent())
                connection.execSQL("""
                    INSERT INTO exercises_new (id, name, primaryMuscle, secondaryMuscles, equipment, isDisliked, isUnilateral, isTimed)
                        SELECT id, name, primaryMuscle, secondaryMuscles, equipment, isDisliked, isUnilateral, isTimed FROM exercises
                """.trimIndent())
                connection.execSQL("DROP TABLE exercises")
                connection.execSQL("ALTER TABLE exercises_new RENAME TO exercises")

                // 7. Remove migrated MANUAL_OVERRIDE rows from the history table.
                connection.execSQL("DELETE FROM baseline_change_log WHERE changeReason = 'MANUAL_OVERRIDE'")

                // 8. Recreate derived-state tables with correct schema.
                // baseline_change_log had sessionId NOT NULL; baseline_history needs it nullable.
                // A simple RENAME would preserve the NOT NULL constraint, so we must recreate.
                connection.execSQL("""
                    CREATE TABLE `baseline_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER,
                        `muscleGroup` TEXT NOT NULL,
                        `previousBaseline` REAL NOT NULL,
                        `newBaseline` REAL NOT NULL,
                        `changeReason` TEXT NOT NULL,
                        `feedbacks` TEXT,
                        `sessionReps` INTEGER,
                        `minReductionFraction` REAL,
                        `timestamp` INTEGER NOT NULL
                    )
                """.trimIndent())
                connection.execSQL("""
                    INSERT INTO baseline_history (id, sessionId, muscleGroup, previousBaseline, newBaseline, changeReason, feedbacks, sessionReps, minReductionFraction, timestamp)
                        SELECT id, sessionId, muscleGroup, previousBaseline, newBaseline, changeReason, feedbacks, sessionReps, minReductionFraction, timestamp
                        FROM baseline_change_log
                """.trimIndent())
                connection.execSQL("DROP TABLE baseline_change_log")

                // coefficient_change_log → coefficient_history: RENAME would leave the old index
                // name (index_coefficient_change_log_exerciseId); Room v12 expects
                // index_coefficient_history_exerciseId. Recreate to get the right index name.
                connection.execSQL("""
                    CREATE TABLE `coefficient_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `exerciseId` INTEGER NOT NULL,
                        `previousCoefficient` REAL,
                        `coefficient` REAL NOT NULL,
                        `heuristicName` TEXT NOT NULL,
                        `heuristicMetadata` TEXT,
                        `computedAt` INTEGER NOT NULL
                    )
                """.trimIndent())
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_coefficient_history_exerciseId` ON `coefficient_history` (`exerciseId`)")
                connection.execSQL("""
                    INSERT INTO coefficient_history (id, exerciseId, previousCoefficient, coefficient, heuristicName, heuristicMetadata, computedAt)
                        SELECT id, exerciseId, previousCoefficient, coefficient, heuristicName, heuristicMetadata, computedAt
                        FROM coefficient_change_log
                """.trimIndent())
                connection.execSQL("DROP TABLE coefficient_change_log")
            }
        }

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE baseline_history ADD COLUMN heuristicName TEXT")
                connection.execSQL("ALTER TABLE baseline_history ADD COLUMN heuristicMetadata TEXT")
            }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE IF EXISTS muscle_group_strength")
                connection.execSQL("DROP TABLE IF EXISTS baseline_history")
                connection.execSQL("DROP TABLE IF EXISTS coefficient_history")
            }
        }

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN preferredRepMin INTEGER")
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN preferredRepMax INTEGER")
            }
        }

        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE baseline_override ADD COLUMN reason TEXT NOT NULL DEFAULT 'OVERRIDE'"
                )
            }
        }

        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exercise_strength_override` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER, `exerciseId` INTEGER NOT NULL, " +
                        "`e1rm` REAL NOT NULL, `asOf` INTEGER NOT NULL, `reason` TEXT NOT NULL)"
                )
                connection.execSQL(
                    "ALTER TABLE `user_profile` ADD COLUMN `perExerciseSeedsBackfilled` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `exercises` ADD COLUMN `isAsymmetric` INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("UPDATE `exercises` SET `isAsymmetric` = 1 WHERE `name` = 'T-Bar Row'")
            }
        }

        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE IF EXISTS `exercise_strength_override`")
                connection.execSQL(
                    "CREATE TABLE `user_profile_new` (" +
                        "`id` INTEGER NOT NULL, `sex` TEXT NOT NULL, `strengthLevel` TEXT NOT NULL, " +
                        "`weightUnit` TEXT NOT NULL, `preferredExerciseCount` INTEGER, " +
                        "`preferredRepMin` INTEGER, `preferredRepMax` INTEGER, PRIMARY KEY(`id`))"
                )
                connection.execSQL(
                    "INSERT INTO `user_profile_new` " +
                        "(`id`, `sex`, `strengthLevel`, `weightUnit`, `preferredExerciseCount`, `preferredRepMin`, `preferredRepMax`) " +
                        "SELECT `id`, `sex`, `strengthLevel`, `weightUnit`, `preferredExerciseCount`, `preferredRepMin`, `preferredRepMax` FROM `user_profile`"
                )
                connection.execSQL("DROP TABLE `user_profile`")
                connection.execSQL("ALTER TABLE `user_profile_new` RENAME TO `user_profile`")
            }
        }

        internal val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_workout` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_workout_exercise` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`workoutId` INTEGER NOT NULL, `exerciseId` INTEGER NOT NULL, " +
                        "`position` INTEGER NOT NULL, `reps` INTEGER)"
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_workout_exercise_workoutId` " +
                        "ON `saved_workout_exercise` (`workoutId`)"
                )
            }
        }

        internal val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `saved_workout_exercise` ADD COLUMN `sets` INTEGER NOT NULL DEFAULT 3")
                connection.execSQL("ALTER TABLE `saved_workout_exercise` ADD COLUMN `circuitId` INTEGER")
                connection.execSQL("ALTER TABLE `workout_sets` ADD COLUMN `circuitId` INTEGER")
                connection.execSQL("ALTER TABLE `saved_workout_exercise` ADD COLUMN `weight` REAL")
            }
        }

        internal val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `session_plan` (`sessionId` INTEGER NOT NULL, " +
                        "`sessionReps` INTEGER NOT NULL, `rejectedIds` TEXT NOT NULL, PRIMARY KEY(`sessionId`))"
                )
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `session_plan_row` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `exerciseId` INTEGER NOT NULL, " +
                        "`sets` INTEGER NOT NULL, `circuitId` INTEGER, `sessionReps` INTEGER NOT NULL, " +
                        "`sessionWeight` REAL NOT NULL, `repsPinned` INTEGER NOT NULL, `weightPinned` INTEGER NOT NULL, " +
                        "`explicit` INTEGER NOT NULL, `ended` INTEGER NOT NULL)"
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_session_plan_row_sessionId` ON `session_plan_row` (`sessionId`)"
                )
            }
        }

        const val NAME = "stochastic_strength.db"

        /** Every migration, in order. The one list both the app's builder and the migration tests use. */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
            MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
            MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22,
        )
    }
}

// Room's KSP generates the actual for each target; iOS cannot find the implementation reflectively.
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
