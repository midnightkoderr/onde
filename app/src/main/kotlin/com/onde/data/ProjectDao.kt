package com.onde.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query(
        "SELECT projects.*, " +
            "(SELECT COUNT(*) FROM survey_points WHERE survey_points.projectId = projects.id) AS pinCount " +
            "FROM projects ORDER BY createdAt DESC",
    )
    fun observeSummaries(): Flow<List<ProjectSummary>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observe(id: Long): Flow<Project?>

    @Insert
    suspend fun insert(project: Project): Long

    @Query("UPDATE projects SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE projects SET metersPerPixel = :metersPerPixel WHERE id = :id")
    suspend fun setScale(id: Long, metersPerPixel: Float)

    /** Also deletes the project's survey points. */
    @Delete
    suspend fun delete(project: Project)
}
