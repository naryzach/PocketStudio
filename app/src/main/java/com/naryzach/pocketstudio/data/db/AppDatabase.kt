package com.naryzach.pocketstudio.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        IdeaEntity::class, TakeEntity::class, MarkerEntity::class, IdeaTagEntity::class, CustomChordEntity::class,
        SongTrackEntity::class, SongClipEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ideas(): IdeaDao
    abstract fun takes(): TakeDao
    abstract fun markers(): MarkerDao
    abstract fun tags(): TagDao
    abstract fun chords(): ChordDao
    abstract fun song(): SongDao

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

        /** v4: how loud the finished mix is and its bass and treble, per idea. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ideas ADD COLUMN mixMaster INTEGER NOT NULL DEFAULT 100")
                db.execSQL("ALTER TABLE ideas ADD COLUMN mixBass INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ideas ADD COLUMN mixTreble INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v5: each take's own bass, treble and reverb, and the song builder's layers and clips. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE takes ADD COLUMN bass INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE takes ADD COLUMN treble INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE takes ADD COLUMN reverb INTEGER NOT NULL DEFAULT 0")
                // the song builder: layers of a song and the clips placed on them (the SQL is what Room exported for version 5)
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `song_tracks` (`id` TEXT NOT NULL, `ideaId` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`colorIndex` INTEGER NOT NULL DEFAULT 0, `volume` REAL NOT NULL DEFAULT 1.0, `muted` INTEGER NOT NULL DEFAULT 0, " +
                        "`sortOrder` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`ideaId`) REFERENCES `ideas`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_tracks_ideaId` ON `song_tracks` (`ideaId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `song_clips` (`id` TEXT NOT NULL, `ideaId` TEXT NOT NULL, `trackId` TEXT NOT NULL, " +
                        "`takeId` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `srcStartMs` INTEGER NOT NULL DEFAULT 0, " +
                        "`srcEndMs` INTEGER NOT NULL DEFAULT 0, `volume` REAL NOT NULL DEFAULT 1.0, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`trackId`) REFERENCES `song_tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`takeId`) REFERENCES `takes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_clips_ideaId` ON `song_clips` (`ideaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_clips_trackId` ON `song_clips` (`trackId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_clips_takeId` ON `song_clips` (`takeId`)")
            }
        }

        /** v6: the notes played on the piano or drum kit, kept with the take they made, and the sound they were played in. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE takes ADD COLUMN notesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE takes ADD COLUMN noteSound TEXT NOT NULL DEFAULT ''")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "pocketstudio.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
    }
}
