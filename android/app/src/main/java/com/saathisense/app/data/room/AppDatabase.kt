package com.saathisense.app.data.room

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [CheckIn::class, DailySignal::class, GdsResponse::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checkInDao(): CheckInDao
    abstract fun dailySignalDao(): DailySignalDao
    abstract fun gdsResponseDao(): GdsResponseDao
}
