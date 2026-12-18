package com.razmera.locator.data

import kotlinx.coroutines.flow.Flow

/**
 * Everything the UI needs from storage. [Repo] is the real one; the screenshot tests
 * use an in-memory fake so the screens can be rendered without Room or a device.
 */
interface LocatorRepo {
    fun search(query: String): Flow<List<PersonName>>
    fun inContainer(number: Int): Flow<List<PersonName>>
    fun count(): Flow<Int>
    fun allNamesFlow(): Flow<List<PersonName>>
    fun settings(): Flow<Settings?>
    fun log(): Flow<List<LogEntry>>
    suspend fun ensureSettings(): Settings
    fun labels(settings: Settings?): Map<Int, String>
    suspend fun setStatus(person: PersonName, status: String)
    suspend fun setShippingRack(rack: Int)
    suspend fun toggleShipping(rack: Int)
    suspend fun setLabel(rack: Int, label: String)
    suspend fun restoreFromBackupIfEmpty(): Int
    fun backupExists(): Boolean
    suspend fun addRack(number: Int): Int
    suspend fun firstFreeRack(): Int
    suspend fun deleteRack(number: Int): Int
    suspend fun updateCustomer(person: PersonName, name: String, rack: Int, done: Boolean)
    suspend fun removeMany(people: List<PersonName>)
    suspend fun moveMany(people: List<PersonName>, rack: Int)
    suspend fun deleteDelivered(rack: Int?): Int
    suspend fun setStaleDays(days: Int)
    suspend fun countStale(days: Int): Int
    suspend fun allNames(): List<PersonName>
    suspend fun rackCounts(): Map<Int, Int>
    /** One query for every rack's totals instead of one query per rack. */
    fun rackStats(): Flow<List<RackStat>>
    suspend fun rename(person: PersonName, name: String)
    suspend fun remove(person: PersonName)
    suspend fun move(person: PersonName, rack: Int)
    suspend fun setDone(person: PersonName, done: Boolean)
    suspend fun restoreNow(): Int
    suspend fun autoBackupIfStale(): Boolean
    suspend fun saveAll()
    suspend fun addName(name: String, container: Int)
    suspend fun addMany(text: String, container: Int): Int
    suspend fun delete(id: String)
    suspend fun join(code: String): Result<Int>
    suspend fun previewSync(): Result<SyncPreview>
    suspend fun unlinkCode(): Result<Int>
    suspend fun sync(): Result<SyncReport>
    suspend fun undo(entry: LogEntry): Boolean
    suspend fun clearLog()
}
