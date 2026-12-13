package com.razmera.locator.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "names")
data class PersonName(
    @PrimaryKey val id: String,
    val name: String,
    val container: Int,
    val done: Boolean = false,
    val note: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val kind: String = "normal"
)

@Entity(tableName = "log")
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val name: String = "",
    val container: Int? = null,
    val target: Int? = null,
    val device: String = "",
    val at: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class Settings(
    @PrimaryKey val id: Int = 1,
    val storeCode: String = "",
    val deviceName: String = "",
    val containerCount: Int = 13,
    val limitPerContainer: Int = 0,
    val staleDays: Int = 0,
    val theme: String = "auto",
    val lastSync: Long = 0,
    val rev: Int = 0,
    val updatedAt: Long = 0,
    val dirty: Boolean = false
)

@Dao
interface NameDao {
    @Query("SELECT * FROM names WHERE name LIKE '%' || :q || '%' OR (note IS NOT NULL AND note LIKE '%' || :q || '%') OR (:q != '' AND CAST(container AS TEXT) = :q) ORDER BY name COLLATE NOCASE")
    fun search(q: String): Flow<List<PersonName>>

    @Query("SELECT * FROM names WHERE container = :container ORDER BY name COLLATE NOCASE")
    fun inContainer(container: Int): Flow<List<PersonName>>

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

    @Insert
    suspend fun add(entry: LogEntry)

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

@Database(entities = [PersonName::class, LogEntry::class, Settings::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun names(): NameDao
    abstract fun log(): LogDao
    abstract fun settings(): SettingsDao

    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "locator.db")
                .fallbackToDestructiveMigration()
                .build().also { instance = it }
        }
    }
}
