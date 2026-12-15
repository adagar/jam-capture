package io.github.adagar.jamcapture.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Session::class, SliceRow::class, Song::class, Take::class],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun sliceDao(): SliceDao
    abstract fun songDao(): SongDao
    abstract fun takeDao(): TakeDao

    companion object {
        /** Version 2 keeps why analysis failed. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN analysisError TEXT")
                db.execSQL("ALTER TABLE sessions ADD COLUMN analysisErrorDetail TEXT")
            }
        }

        /** Version 3 adds the slice editor's slices, and songs and their takes. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN editedByHand INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS slices (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "sessionId INTEGER NOT NULL, startMs INTEGER NOT NULL, endMs INTEGER NOT NULL, " +
                        "kind TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_slices_sessionId ON slices (sessionId)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS songs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL COLLATE NOCASE)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_songs_name ON songs (name)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS takes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "songId INTEGER NOT NULL, sessionId INTEGER, sessionStartedAt INTEGER NOT NULL, " +
                        "startMs INTEGER NOT NULL, endMs INTEGER NOT NULL, clipPath TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_takes_songId ON takes (songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_takes_sessionId ON takes (sessionId)")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "jam-capture.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
    }
}
