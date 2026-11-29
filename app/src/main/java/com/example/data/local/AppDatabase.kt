package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ProjectEntity::class, SceneEntity::class, ChatMessageEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun storyDao(): StoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN persistenceMode TEXT NOT NULL DEFAULT 'LOCAL_ONLY'")
                db.execSQL("ALTER TABLE projects ADD COLUMN cloudOwnerUid TEXT")
                db.execSQL("ALTER TABLE projects ADD COLUMN googlePhotosAlbumTag TEXT")
                db.execSQL("ALTER TABLE scenes ADD COLUMN mediaProvider TEXT NOT NULL DEFAULT 'DEVICE_GALLERY'")
                db.execSQL("ALTER TABLE scenes ADD COLUMN googlePhotosMediaId TEXT")
                db.execSQL("ALTER TABLE scenes ADD COLUMN googlePhotosAlbumName TEXT")
                db.execSQL("ALTER TABLE scenes ADD COLUMN reportLayout TEXT NOT NULL DEFAULT 'SINGLE'")
                db.execSQL("ALTER TABLE scenes ADD COLUMN extraMediaPathsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "compressos_studio.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
