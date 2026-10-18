package com.kpoplibrary.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun fromType(value: GroupType) = value.name
    @TypeConverter fun toType(value: String) = GroupType.valueOf(value)
}

@Database(entities = [Artist::class, Group::class, Company::class, DatabaseInfo::class, Favorite::class, Tag::class, ArtistTag::class], version = 4, exportSchema = true)
@TypeConverters(Converters::class)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile private var INSTANCE: LibraryDatabase? = null
        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context, LibraryDatabase::class.java, "kpop_library.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigration()
                .build().also { INSTANCE = it }
        }

        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS favorites (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, targetId INTEGER NOT NULL, targetType TEXT NOT NULL, createdTime INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_favorites_targetId_targetType ON favorites(targetId, targetType)")
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_groups_companyId ON groups(companyId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_groups_companyId_type ON groups(companyId, type)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artists_groupId ON artists(groupId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artists_companyId ON artists(companyId)")
            }
        }

        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE artists ADD COLUMN chineseName TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN nationality TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN mbti TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN emoji TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN position TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN favoriteFood TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN favoriteColor TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN animalSymbol TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN funFacts TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS tags (id INTEGER NOT NULL PRIMARY KEY, name TEXT NOT NULL, emoji TEXT, category TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS artist_tags (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, artistId INTEGER NOT NULL, tagId INTEGER NOT NULL, FOREIGN KEY(artistId) REFERENCES artists(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(tagId) REFERENCES tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artist_tags_artistId ON artist_tags(artistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artist_tags_tagId ON artist_tags(tagId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_artist_tags_artistId_tagId ON artist_tags(artistId, tagId)")
            }
        }

    }
}
