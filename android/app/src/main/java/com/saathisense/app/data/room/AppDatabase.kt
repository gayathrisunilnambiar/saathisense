package com.saathisense.app.data.room

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [CheckIn::class, DailySignal::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checkInDao(): CheckInDao
    abstract fun dailySignalDao(): DailySignalDao
}
