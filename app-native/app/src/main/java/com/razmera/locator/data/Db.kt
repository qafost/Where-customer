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
    val area: String = ""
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

@Dao
interface NameDao {
    @Query("SELECT * FROM names WHERE name LIKE '%' || :q || '%' OR (note IS NOT NULL AND note LIKE '%' || :q || '%') OR (:q != '' AND CAST(container AS TEXT) = :q) ORDER BY name COLLATE NOCASE")
    fun search(q: String): Flow<List<PersonName>>

    @Query("SELECT container, COUNT(*) AS total, SUM(CASE WHEN done THEN 1 ELSE 0 END) AS doneCount FROM names GROUP BY container")
    fun rackStats(): Flow<List<RackStat>>


    @Query("SELECT * FROM names WHERE container = :container ORDER BY name COLLATE NOCASE")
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

@Database(entities = [PersonName::class, LogEntry::class, Settings::class], version = 6, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun names(): NameDao
    abstract fun log(): LogDao
    abstract fun settings(): SettingsDao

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

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE names ADD COLUMN status TEXT NOT NULL DEFAULT ''")
            }
        }

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "locator.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { instance = it }
        }
    }
}
