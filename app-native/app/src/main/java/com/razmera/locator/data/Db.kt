package com.razmera.locator.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "names")
data class PersonName(
    @PrimaryKey val id: String,
    val name: String,
    val container: Int,
    val done: Boolean = false,
    val note: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val kind: String = "normal",
    val status: String = "",
    /** المنطقة، خانة مستقلة عن الاسم. فاضية لو مش معروفة. */
    val area: String = "",
    /** رقم الموبايل بصيغة محلية 01xxxxxxxxx، فاضي لو مش معروف. */
    val phone: String = "",
    /**
     * اتنقلت لراك المستلمين. الراك الأصلي بيفضل في [container] عشان «رجّع» ترجّعها
     * لمكانها بالظبط، من غير ما نمسح حاجة.
     */
    val received: Boolean = false,
    /**
     * آخر مرة الصف ده اتغيّر على أي تليفون (millis). المزامنة بتاخد الأحدث لكل صف،
     * فجهاز قديم مش عارف الحقل ميقدرش يرجّع زبونة لحالتها القديمة.
     */
    val updatedAt: Long = 0L
)

@Entity(tableName = "log")
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val name: String = "",
    val container: Int? = null,
    val target: Int? = null,
    val device: String = "",
    val at: Long = System.currentTimeMillis(),
    /** Snapshot of the row before the move, as JSON; empty when the row did not exist. */
    val before: String = "",
    /** Snapshot after the move; empty when the row was removed. */
    val after: String = "",
    val undone: Boolean = false
)

@Entity(tableName = "settings")
data class Settings(
    @PrimaryKey val id: Int = 1,
    val storeCode: String = "",
    val deviceName: String = "",
    val containerCount: Int = 13,
    val limitPerContainer: Int = 0,
    val staleDays: Int = 7,
    val theme: String = "auto",
    val lastSync: Long = 0,
    val rev: Int = 0,
    val updatedAt: Long = 0,
    val dirty: Boolean = false,
    val labels: String = "",
    val shippingRack: Int = 7
)

data class RackStat(val container: Int, val total: Int, val doneCount: Int)

/** A read-only snapshot of one day. Saving a close never touches the names. */
@Entity(tableName = "closes")
data class Close(
    @PrimaryKey val day: String,
    val at: Long = System.currentTimeMillis(),
    val added: Int = 0,
    val delivered: Int = 0,
    val waiting: Int = 0,
    val busiestRack: Int = 0,
    val busiestCount: Int = 0,
    val total: Int = 0
)

@Dao
interface NameDao {
    @Query("SELECT * FROM names WHERE received = 0 AND (name LIKE '%' || :q || '%' OR (note IS NOT NULL AND note LIKE '%' || :q || '%') OR (:q != '' AND CAST(container AS TEXT) = :q)) ORDER BY name COLLATE NOCASE")
    fun search(q: String): Flow<List<PersonName>>

    @Query("SELECT container, COUNT(*) AS total, SUM(CASE WHEN done THEN 1 ELSE 0 END) AS doneCount FROM names WHERE received = 0 GROUP BY container")
    fun rackStats(): Flow<List<RackStat>>

    /** راك المستلمين: الناس اللي استلمت وخرجت من راكاتها. */
    @Query("SELECT * FROM names WHERE received = 1 ORDER BY addedAt DESC")
    fun receivedFlow(): Flow<List<PersonName>>

    @Query("SELECT COUNT(*) FROM names WHERE received = 1")
    fun receivedCount(): Flow<Int>


    @Query("SELECT * FROM names WHERE container = :container AND received = 0 ORDER BY name COLLATE NOCASE")
    fun inContainer(container: Int): Flow<List<PersonName>>

    @Query("SELECT * FROM names ORDER BY container, name COLLATE NOCASE")
    fun allFlow(): Flow<List<PersonName>>

    @Query("SELECT * FROM names ORDER BY container, name COLLATE NOCASE")
    suspend fun all(): List<PersonName>

    @Query("SELECT COUNT(*) FROM names")
    fun count(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<PersonName>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(one: PersonName)

    @Query("DELETE FROM names")
    suspend fun clear()

    @Query("DELETE FROM names WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface LogDao {
    @Query("SELECT * FROM log ORDER BY at DESC LIMIT 200")
    fun recent(): Flow<List<LogEntry>>

    @Query("SELECT COUNT(*) FROM log WHERE action = 'done' AND at >= :since")
    fun doneSince(since: Long): Flow<Int>

    @Insert
    suspend fun add(entry: LogEntry)

    @Update
    suspend fun update(entry: LogEntry)

    @Query("DELETE FROM log")
    suspend fun clear()
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    fun flow(): Flow<Settings?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun get(): Settings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(settings: Settings)
}

@Dao
interface CloseDao {
    @Query("SELECT * FROM closes ORDER BY day DESC LIMIT 30")
    fun recent(): Flow<List<Close>>

    @Query("SELECT * FROM closes WHERE day = :day")
    suspend fun one(day: String): Close?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(close: Close)

    @Query("SELECT COUNT(*) FROM names WHERE addedAt >= :since")
    fun addedSince(since: Long): Flow<Int>
}

@Database(entities = [PersonName::class, LogEntry::class, Settings::class, Close::class], version = 10, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun names(): NameDao
    abstract fun log(): LogDao
    abstract fun settings(): SettingsDao
    abstract fun closes(): CloseDao

    companion object {
        @Volatile private var instance: AppDb? = null

        /** v2 only adds the rack-label column, so the names never get wiped. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE settings ADD COLUMN labels TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE settings ADD COLUMN shippingRack INTEGER NOT NULL DEFAULT 7")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE log ADD COLUMN before TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE log ADD COLUMN after TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE log ADD COLUMN undone INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v6 adds the area column; existing rows stay exactly as they are with an empty area. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN area TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v7 only adds the closes table; names are untouched. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `closes` (" +
                        "`day` TEXT NOT NULL, `at` INTEGER NOT NULL, `added` INTEGER NOT NULL, " +
                        "`delivered` INTEGER NOT NULL, `waiting` INTEGER NOT NULL, " +
                        "`busiestRack` INTEGER NOT NULL, `busiestCount` INTEGER NOT NULL, " +
                        "`total` INTEGER NOT NULL, PRIMARY KEY(`day`))"
                )
            }
        }

        /** v8 adds the phone column; existing rows keep an empty phone. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v9 adds the received flag; every existing row stays where it is with received = 0. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN received INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v10 adds the per-row timestamp the sync needs; old rows read as 0 (oldest). */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN status TEXT NOT NULL DEFAULT ''")
            }
        }

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "locator.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                .build().also { instance = it }
        }
    }
}
