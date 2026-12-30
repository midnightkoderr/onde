package com.onde.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.onde.wifi.AccessPoint
import kotlinx.coroutines.flow.Flow

@Dao
interface SurveyDao {
    @Transaction
    @Query("SELECT * FROM survey_points WHERE projectId = :projectId ORDER BY recordedAt")
    fun observePoints(projectId: Long): Flow<List<SurveyPointWithNearby>>

    /** A deleted point can be inserted again. It keeps its id. */
    @Transaction
    suspend fun insert(point: SurveyPoint, nearby: List<AccessPoint>): Long {
        val pointId = insertPoint(point)
        insertNearby(nearby.map { NearbyAccessPoint(pointId = pointId, accessPoint = it) })
        return pointId
    }

    @Insert
    suspend fun insertPoint(point: SurveyPoint): Long

    @Insert
    suspend fun insertNearby(nearby: List<NearbyAccessPoint>)

    @Query("UPDATE survey_points SET x = :x, y = :y WHERE id = :id")
    suspend fun move(id: Long, x: Float, y: Float)

    @Query("DELETE FROM survey_points WHERE id = :id")
    suspend fun delete(id: Long)
}
