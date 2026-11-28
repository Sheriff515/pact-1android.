package com.pact.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ScheduleEntity::class, CustomDomainEntity::class, EventEntity::class, AccessRequestEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PactDatabase : RoomDatabase() {
    abstract fun schedules(): ScheduleDao
    abstract fun domains(): DomainDao
    abstract fun events(): EventDao
    abstract fun requests(): RequestDao

    companion object {
        @Volatile private var instance: PactDatabase? = null
        fun get(context: Context): PactDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, PactDatabase::class.java, "pact.db")
                .build().also { instance = it }
        }
    }
}
