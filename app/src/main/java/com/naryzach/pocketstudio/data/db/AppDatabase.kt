package com.naryzach.pocketstudio.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [IdeaEntity::class, TakeEntity::class, MarkerEntity::class, IdeaTagEntity::class, CustomChordEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ideas(): IdeaDao
    abstract fun takes(): TakeDao
    abstract fun markers(): MarkerDao
    abstract fun tags(): TagDao
    abstract fun chords(): ChordDao

    companion object {
        /** v2: tab, capo and reverb on ideas; the mixer controls on takes. Existing rows get neutral defaults. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ideas ADD COLUMN capo INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ideas ADD COLUMN tabJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ideas ADD COLUMN reverb INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE takes ADD COLUMN volume REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE takes ADD COLUMN pan REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE takes ADD COLUMN inMix INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE takes ADD COLUMN offsetMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v3: the session's chord set and the piano score on ideas, and a table for the person's own chord diagrams. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ideas ADD COLUMN chordSet TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ideas ADD COLUMN scoreJson TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `custom_chords` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `frets` TEXT NOT NULL, " +
                        "`baseFret` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_chords_name` ON `custom_chords` (`name`)")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "pocketstudio.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
