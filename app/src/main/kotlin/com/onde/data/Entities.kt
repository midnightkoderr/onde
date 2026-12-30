package com.onde.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiConnection

@Entity(tableName = "projects")
data class Project(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    /** Name of the floor plan image or sketch in the app's internal storage. */
    val planFile: String?,
    val planWidthPx: Int,
    val planHeightPx: Int,
    /** Null until the scale is calibrated. */
    val metersPerPixel: Float?,
)

data class ProjectSummary(@Embedded val project: Project, val pinCount: Int)

/** One survey pin. [x] and [y] go from 0 to 1 across the floor plan. */
@Entity(
    tableName = "survey_points",
    foreignKeys = [
        ForeignKey(
            entity = Project::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("projectId")],
)
data class SurveyPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val x: Float,
    val y: Float,
    val recordedAt: Long,
    @Embedded val connection: WifiConnection,
)

/** An access point that was in range at a survey point. */
@Entity(
    tableName = "nearby_access_points",
    foreignKeys = [
        ForeignKey(
            entity = SurveyPoint::class,
            parentColumns = ["id"],
            childColumns = ["pointId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pointId")],
)
data class NearbyAccessPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pointId: Long,
    @Embedded val accessPoint: AccessPoint,
)

data class SurveyPointWithNearby(
    @Embedded val point: SurveyPoint,
    @Relation(parentColumn = "id", entityColumn = "pointId") val nearby: List<NearbyAccessPoint>,
)
