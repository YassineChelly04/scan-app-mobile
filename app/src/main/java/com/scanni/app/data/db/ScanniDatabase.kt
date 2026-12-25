package com.scanni.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        PageEntity::class,
        PageFtsEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class ScanniDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun pageDao(): PageDao
    abstract fun folderDao(): FolderDao
    abstract fun pageFtsDao(): PageFtsDao

    companion object {
        /** Folder colours. Existing folders get one each, in the order they were made. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE folders ADD COLUMN color INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE folders SET color = " +
                        "(SELECT COUNT(*) FROM folders f WHERE f.createdAt < folders.createdAt) % 6",
                )
            }
        }

        fun create(context: Context): ScanniDatabase =
            Room.databaseBuilder(context, ScanniDatabase::class.java, "scanni.db")
                .addMigrations(MIGRATION_1_2)
                // Forward migrations are MANDATORY: a missing migration must fail
                // loudly, never silently drop a user's saved documents. Only a true
                // downgrade (an older build opening a newer DB) falls back to a wipe.
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
