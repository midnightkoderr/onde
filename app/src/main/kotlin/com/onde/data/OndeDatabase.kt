package com.onde.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Project::class, SurveyPoint::class, NearbyAccessPoint::class],
    version = 1,
    exportSchema = false,
)
abstract class OndeDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    abstract fun surveyDao(): SurveyDao

    companion object {
        fun create(context: Context): OndeDatabase =
            Room.databaseBuilder(context, OndeDatabase::class.java, "onde.db").build()
    }
}
