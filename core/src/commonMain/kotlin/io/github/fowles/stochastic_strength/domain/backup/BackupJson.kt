package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.data.model.BaselineChangeReason
import io.github.fowles.stochastic_strength.data.model.BaselineOverride
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.ExerciseHurtState
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.data.model.LocationExcludedExercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SavedWorkout
import io.github.fowles.stochastic_strength.data.model.SavedWorkoutExercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.Sex
import io.github.fowles.stochastic_strength.data.model.StrengthLevel
import io.github.fowles.stochastic_strength.data.model.UserProfile
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.long

// --- shared helpers ---

/** A required value was missing or the wrong JSON type; surfaces as a [BackupFormatException]. */
private class MalformedBackup(message: String) : Exception(message)

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

private fun toJson(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    else -> error("Unsupported backup value ${v::class}")
}

private fun obj(vararg pairs: Pair<String, Any?>): JsonObject =
    JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

private fun <T> List<T>.toJsonArray(transform: (T) -> JsonElement) = JsonArray(map(transform))

private fun JsonObject.isNull(key: String): Boolean = this[key] == null || this[key] is JsonNull
private fun JsonObject.req(key: String): JsonPrimitive =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull } ?: throw MalformedBackup("missing \"$key\"")
private fun JsonObject.getLong(key: String): Long = req(key).long
private fun JsonObject.getInt(key: String): Int = req(key).int
private fun JsonObject.getDouble(key: String): Double = req(key).double
private fun JsonObject.getBoolean(key: String): Boolean = req(key).boolean
private fun JsonObject.getString(key: String): String = req(key).content
private fun JsonObject.getJSONObject(key: String): JsonObject =
    this[key] as? JsonObject ?: throw MalformedBackup("\"$key\" is not an object")
private fun JsonObject.getJSONArray(key: String): JsonArray =
    this[key] as? JsonArray ?: throw MalformedBackup("\"$key\" is not an array")
private fun JsonObject.optJSONArray(key: String): JsonArray? = this[key] as? JsonArray
private fun JsonObject.optInt(key: String, default: Int): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: default
private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean =
    (this[key] as? JsonPrimitive)?.booleanOrNull ?: default
private fun JsonObject.optString(key: String): String =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content ?: ""

private fun JsonObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JsonObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
private fun JsonObject.floatOrNull(key: String): Float? = if (isNull(key)) null else getDouble(key).toFloat()
private fun JsonObject.floatVal(key: String): Float = getDouble(key).toFloat()

// Shadows Iterable.map for JsonArray so the parse code keeps reading `getJSONArray(k).map { exercise(it) }`.
// The bodies below go through `elements()` (statically a List) so they reach the stdlib map, not this one.
private fun JsonArray.elements(): List<JsonElement> = this
private fun <T> JsonArray.map(transform: (JsonObject) -> T): List<T> =
    elements().map { transform(it as? JsonObject ?: throw MalformedBackup("array element is not an object")) }

private fun List<MuscleGroup>.toJsonArray(): JsonArray = JsonArray(map { JsonPrimitive(it.name) })

private fun JsonArray.toMuscleGroups(): List<MuscleGroup> =
    elements().map { MuscleGroup.valueOf((it as? JsonPrimitive)?.content ?: throw MalformedBackup("bad muscle group")) }

object BackupJsonBuilder {
    fun build(backup: WorkoutBackup): String {
        val tables = obj(
            "exercises" to backup.exercises.toJsonArray(::exerciseObj),
            "knownLocations" to backup.knownLocations.toJsonArray(::locationObj),
            "locationExcludedExercises" to backup.locationExcludedExercises.toJsonArray(::exclusionObj),
            "workoutSessions" to backup.workoutSessions.toJsonArray(::sessionObj),
            "workoutSets" to backup.workoutSets.toJsonArray(::setObj),
            "userProfile" to backup.userProfile.toJsonArray(::profileObj),
            "baselineOverrides" to backup.baselineOverrides.toJsonArray(::baselineObj),
            "exerciseHurtState" to backup.exerciseHurtState.toJsonArray(::hurtObj),
            "savedWorkouts" to backup.savedWorkouts.toJsonArray(::savedWorkoutObj),
            "savedWorkoutExercises" to backup.savedWorkoutExercises.toJsonArray(::savedWorkoutExerciseObj),
        )
        return prettyJson.encodeToString(
            JsonObject.serializer(),
            obj(
                "format" to WorkoutBackup.FORMAT,
                "formatVersion" to backup.formatVersion,
                "dbVersion" to backup.dbVersion,
                "exportedAt" to backup.exportedAt,
                "tables" to tables,
            ),
        )
    }

    private fun exerciseObj(e: Exercise) = obj(
        "id" to e.id, "name" to e.name, "primaryMuscle" to e.primaryMuscle.name,
        "secondaryMuscles" to e.secondaryMuscles.toJsonArray(), "equipment" to e.equipment.name,
        "isDisliked" to e.isDisliked, "isUnilateral" to e.isUnilateral, "isTimed" to e.isTimed,
        "isAsymmetric" to e.isAsymmetric,
    )

    private fun locationObj(l: KnownLocation) = obj(
        "id" to l.id, "name" to l.name, "latitude" to l.latitude, "longitude" to l.longitude,
    )

    private fun exclusionObj(x: LocationExcludedExercise) = obj(
        "locationId" to x.locationId, "exerciseId" to x.exerciseId,
    )

    private fun sessionObj(s: WorkoutSession) = obj(
        "id" to s.id, "locationId" to s.locationId, "startTime" to s.startTime,
        "endTime" to s.endTime, "stravaActivityId" to s.stravaActivityId,
    )

    private fun setObj(s: WorkoutSet) = obj(
        "id" to s.id, "sessionId" to s.sessionId, "exerciseId" to s.exerciseId,
        "setNumber" to s.setNumber, "targetWeight" to s.targetWeight.toDouble(),
        "targetReps" to s.targetReps, "actualReps" to s.actualReps,
        "feedback" to s.feedback?.name, "completedAt" to s.completedAt,
        "durationSeconds" to s.durationSeconds, "circuitId" to s.circuitId,
    )

    private fun profileObj(p: UserProfile) = obj(
        "id" to p.id, "sex" to p.sex.name, "strengthLevel" to p.strengthLevel.name,
        "weightUnit" to p.weightUnit.name, "preferredExerciseCount" to p.preferredExerciseCount,
        "preferredRepMin" to p.preferredRepMin, "preferredRepMax" to p.preferredRepMax,
    )

    private fun baselineObj(b: BaselineOverride) = obj(
        "id" to b.id, "sessionId" to b.sessionId, "muscleGroup" to b.muscleGroup.name,
        "baselineWeight" to b.baselineWeight.toDouble(), "asOf" to b.asOf, "reason" to b.reason.name,
    )

    private fun hurtObj(h: ExerciseHurtState) = obj(
        "exerciseId" to h.exerciseId, "isHurt" to h.isHurt, "asOf" to h.asOf,
    )

    private fun savedWorkoutObj(w: SavedWorkout) = obj("id" to w.id, "name" to w.name, "createdAt" to w.createdAt)

    private fun savedWorkoutExerciseObj(r: SavedWorkoutExercise) = obj(
        "id" to r.id, "workoutId" to r.workoutId, "exerciseId" to r.exerciseId,
        "position" to r.position, "reps" to r.reps,
        "sets" to r.sets, "circuitId" to r.circuitId, "weight" to r.weight,
    )
}

object BackupJsonParser {
    fun parse(json: String): WorkoutBackup {
        val root = try {
            Json.parseToJsonElement(json) as? JsonObject
                ?: throw BackupFormatException("Not a valid backup file: not a JSON object")
        } catch (e: SerializationException) {
            throw BackupFormatException("Not a valid backup file: ${e.message}")
        }
        val format = root.optString("format")
        if (format != WorkoutBackup.FORMAT) {
            throw BackupFormatException("Unrecognized file (format=\"$format\").")
        }
        val dbVersion = root.optInt("dbVersion", -1)
        if (dbVersion !in WorkoutBackup.MIN_DB_VERSION..WorkoutBackup.DB_VERSION) {
            throw BackupFormatException(
                "This export is from DB v$dbVersion but the app is on v${WorkoutBackup.DB_VERSION}. " +
                    "Update the app, or re-export."
            )
        }
        return try {
            val tables = root.getJSONObject("tables")
            WorkoutBackup(
                formatVersion = root.getInt("formatVersion"),
                dbVersion = dbVersion,
                exportedAt = root.getLong("exportedAt"),
                exercises = tables.getJSONArray("exercises").map { exercise(it) },
                knownLocations = tables.getJSONArray("knownLocations").map { location(it) },
                locationExcludedExercises = tables.getJSONArray("locationExcludedExercises").map { exclusion(it) },
                workoutSessions = tables.getJSONArray("workoutSessions").map { session(it) },
                workoutSets = tables.getJSONArray("workoutSets").map { set(it) },
                userProfile = tables.getJSONArray("userProfile").map { profile(it) },
                baselineOverrides = tables.getJSONArray("baselineOverrides").map { baseline(it) },
                exerciseHurtState = tables.getJSONArray("exerciseHurtState").map { hurt(it) },
                savedWorkouts = tables.optJSONArray("savedWorkouts")?.map { savedWorkout(it) } ?: emptyList(),
                savedWorkoutExercises = tables.optJSONArray("savedWorkoutExercises")?.map { savedWorkoutExercise(it) } ?: emptyList(),
            )
        } catch (e: MalformedBackup) {
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        } catch (e: IllegalArgumentException) {
            // An enum name this build doesn't know (valueOf), or a number that isn't one.
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        } catch (e: IllegalStateException) {
            // kotlinx's JsonPrimitive.boolean on a non-boolean.
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        }
    }

    private fun exercise(o: JsonObject) = Exercise(
        id = o.getLong("id"), name = o.getString("name"),
        primaryMuscle = MuscleGroup.valueOf(o.getString("primaryMuscle")),
        secondaryMuscles = o.getJSONArray("secondaryMuscles").toMuscleGroups(),
        equipment = Equipment.valueOf(o.getString("equipment")),
        isDisliked = o.getBoolean("isDisliked"), isUnilateral = o.getBoolean("isUnilateral"),
        isTimed = o.getBoolean("isTimed"),
        isAsymmetric = o.optBoolean("isAsymmetric", false),
    )

    private fun location(o: JsonObject) = KnownLocation(
        id = o.getLong("id"), name = o.getString("name"),
        latitude = o.getDouble("latitude"), longitude = o.getDouble("longitude"),
    )

    private fun exclusion(o: JsonObject) = LocationExcludedExercise(
        locationId = o.getLong("locationId"), exerciseId = o.getLong("exerciseId"),
    )

    private fun session(o: JsonObject) = WorkoutSession(
        id = o.getLong("id"), locationId = o.longOrNull("locationId"),
        startTime = o.getLong("startTime"), endTime = o.longOrNull("endTime"),
        stravaActivityId = o.longOrNull("stravaActivityId"),
    )

    private fun set(o: JsonObject) = WorkoutSet(
        id = o.getLong("id"), sessionId = o.getLong("sessionId"), exerciseId = o.getLong("exerciseId"),
        setNumber = o.getInt("setNumber"), targetWeight = o.floatVal("targetWeight"),
        targetReps = o.getInt("targetReps"), actualReps = o.intOrNull("actualReps"),
        feedback = if (o.isNull("feedback")) null else SetFeedback.valueOf(o.getString("feedback")),
        completedAt = o.longOrNull("completedAt"), durationSeconds = o.intOrNull("durationSeconds"),
        circuitId = o.intOrNull("circuitId"),
    )

    private fun profile(o: JsonObject) = UserProfile(
        id = o.getLong("id"), sex = Sex.valueOf(o.getString("sex")),
        strengthLevel = StrengthLevel.valueOf(o.getString("strengthLevel")),
        weightUnit = WeightUnit.valueOf(o.getString("weightUnit")),
        preferredExerciseCount = o.intOrNull("preferredExerciseCount"),
        preferredRepMin = o.intOrNull("preferredRepMin"), preferredRepMax = o.intOrNull("preferredRepMax"),
    )

    private fun baseline(o: JsonObject) = BaselineOverride(
        id = o.getLong("id"), sessionId = o.longOrNull("sessionId"),
        muscleGroup = MuscleGroup.valueOf(o.getString("muscleGroup")),
        baselineWeight = o.floatVal("baselineWeight"), asOf = o.getLong("asOf"),
        reason = BaselineChangeReason.valueOf(o.getString("reason")),
    )

    private fun hurt(o: JsonObject) = ExerciseHurtState(
        exerciseId = o.getLong("exerciseId"), isHurt = o.getBoolean("isHurt"), asOf = o.getLong("asOf"),
    )

    private fun savedWorkout(o: JsonObject) = SavedWorkout(
        id = o.getLong("id"), name = o.getString("name"), createdAt = o.getLong("createdAt"),
    )

    private fun savedWorkoutExercise(o: JsonObject) = SavedWorkoutExercise(
        id = o.getLong("id"), workoutId = o.getLong("workoutId"), exerciseId = o.getLong("exerciseId"),
        position = o.getInt("position"), reps = o.intOrNull("reps"),
        sets = o.optInt("sets", 3), circuitId = o.intOrNull("circuitId"),
        weight = o.floatOrNull("weight"),
    )
}
