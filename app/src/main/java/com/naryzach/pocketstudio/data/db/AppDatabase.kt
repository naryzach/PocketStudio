package com.naryzach.pocketstudio.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [IdeaEntity::class, TakeEntity::class, MarkerEntity::class, IdeaTagEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ideas(): IdeaDao
    abstract fun takes(): TakeDao
    abstract fun markers(): MarkerDao
    abstract fun tags(): TagDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "pocketstudio.db").build()
    }
}
