package io.github.fowles.stochastic_strength.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow

@Dao
interface SessionPlanDao {
    @Query("SELECT * FROM session_plan WHERE sessionId = :sessionId")
    suspend fun getPlan(sessionId: Long): SessionPlan?

    @Query("SELECT * FROM session_plan_row WHERE sessionId = :sessionId ORDER BY position")
    suspend fun getRows(sessionId: Long): List<SessionPlanRow>

    @Query("SELECT sessionId FROM session_plan")
    suspend fun sessionIdsWithPlan(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: SessionPlan)

    @Insert
    suspend fun insertRows(rows: List<SessionPlanRow>)

    @Query("DELETE FROM session_plan_row WHERE sessionId = :sessionId")
    suspend fun deleteRows(sessionId: Long)

    @Query("DELETE FROM session_plan WHERE sessionId = :sessionId")
    suspend fun deletePlan(sessionId: Long)

    @Query("DELETE FROM session_plan")
    suspend fun deleteAllPlans()

    @Query("DELETE FROM session_plan_row")
    suspend fun deleteAllRows()
}
