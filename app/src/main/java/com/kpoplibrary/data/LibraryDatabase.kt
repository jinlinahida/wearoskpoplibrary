package com.kpoplibrary.data

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun fromType(value: GroupType) = value.name
    @TypeConverter fun toType(value: String) = GroupType.valueOf(value)
}

@Database(
    entities = [
        Artist::class,
        Group::class,
        Company::class,
        DatabaseInfo::class,
        Favorite::class,
        Tag::class,
        ArtistTag::class,
        ArtistAlias::class,
        TimelineEvent::class,
        LibrarySource::class,
        Album::class,
        AlbumGroup::class,
        AlbumArtist::class,
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile private var INSTANCE: LibraryDatabase? = null
        fun get(context: Context): LibraryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: open(context, "kpop_library.db").also { INSTANCE = it }
        }

        internal fun open(context: Context, name: String): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, name)
                .openHelperFactory(PreserveDatabaseOnCorruption)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .build()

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

        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE groups ADD COLUMN generationIntl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE groups ADD COLUMN careerStatus TEXT NOT NULL DEFAULT 'ACTIVE'")
                db.execSQL("ALTER TABLE groups ADD COLUMN statusDate TEXT")
                db.execSQL("ALTER TABLE groups ADD COLUMN statusNote TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN memberStatus TEXT NOT NULL DEFAULT 'CURRENT'")
                db.execSQL("ALTER TABLE artists ADD COLUMN lifeStatus TEXT NOT NULL DEFAULT 'ALIVE'")
                db.execSQL("ALTER TABLE artists ADD COLUMN statusDate TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN statusNote TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN sourceUrl TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS artist_aliases (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        artistId INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        language TEXT NOT NULL,
                        isPrimary INTEGER NOT NULL,
                        verified INTEGER NOT NULL,
                        confidence TEXT NOT NULL,
                        source TEXT,
                        FOREIGN KEY(artistId) REFERENCES artists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_artist_aliases_artistId ON artist_aliases(artistId)")

                // 旧库按出道年份回填国际口径，随后种子数据会覆盖为人工核对值。
                db.execSQL(
                    """
                    UPDATE groups SET generationIntl = CASE
                        WHEN CAST(SUBSTR(debutDate, 1, 4) AS INTEGER) <= 2002 THEN '1'
                        WHEN CAST(SUBSTR(debutDate, 1, 4) AS INTEGER) <= 2011 THEN '2'
                        WHEN CAST(SUBSTR(debutDate, 1, 4) AS INTEGER) <= 2017 THEN '3'
                        WHEN CAST(SUBSTR(debutDate, 1, 4) AS INTEGER) <= 2022 THEN '4'
                        ELSE '5'
                    END
                    WHERE length(debutDate) = 10 AND SUBSTR(debutDate, 1, 4) GLOB '[0-9][0-9][0-9][0-9]'
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS library_source (id INTEGER NOT NULL PRIMARY KEY, custom INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 早期专辑测试包也使用版本 6，但没有 library_source。此建表操作可重复执行。
                MIGRATION_5_6.migrate(db)
                db.execSQL("ALTER TABLE favorites ADD COLUMN isBias INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE groups ADD COLUMN fandomName1 TEXT")
                db.execSQL("ALTER TABLE groups ADD COLUMN fandomName2 TEXT")
                db.execSQL("ALTER TABLE groups ADD COLUMN fandomName3 TEXT")
                db.execSQL("ALTER TABLE groups ADD COLUMN fandomName4 TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN fandomName1 TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN fandomName2 TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN fandomName3 TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN fandomName4 TEXT")
            }
        }

        private val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE artists ADD COLUMN birthName TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN zodiac TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN chineseZodiac TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN height TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN weight TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN bloodType TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN favoriteFruit TEXT")
                db.execSQL("ALTER TABLE artists ADD COLUMN favoriteSnack TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS timeline_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        ownerType TEXT NOT NULL,
                        ownerId INTEGER NOT NULL,
                        dateText TEXT NOT NULL,
                        sortKey INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        category TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_timeline_events_ownerType_ownerId ON timeline_events(ownerType, ownerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_timeline_events_ownerType_ownerId_sortKey ON timeline_events(ownerType, ownerId, sortKey)")
            }
        }

        private val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS albums (
                        id INTEGER NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        releaseDate TEXT NOT NULL,
                        type TEXT NOT NULL,
                        tracks TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                for (owner in listOf("group", "artist")) {
                    val table = "album_${owner}s"
                    val column = "${owner}Id"
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS $table (
                            $column INTEGER NOT NULL,
                            albumId INTEGER NOT NULL,
                            PRIMARY KEY ($column, albumId),
                            FOREIGN KEY ($column) REFERENCES ${owner}s(id) ON DELETE CASCADE,
                            FOREIGN KEY (albumId) REFERENCES albums(id) ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_albumId ON $table(albumId)")
                }
            }
        }
    }
}

private object PreserveDatabaseOnCorruption : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val delegate = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(delegate.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = delegate.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = delegate.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                delegate.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                delegate.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = delegate.onOpen(db)

            override fun onCorruption(db: SupportSQLiteDatabase) {
                // The default callback deletes the database. Report the failure and preserve it.
                throw SQLiteDatabaseCorruptException("资料库文件损坏")
            }
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name)
                .callback(callback)
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(false)
                .build()
        )
    }
}
