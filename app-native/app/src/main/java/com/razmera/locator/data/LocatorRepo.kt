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
    suspend fun updateCustomer(person: PersonName, name: String, rack: Int, done: Boolean, area: String = "", phone: String = "")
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
    /** راك المستلمين: اللي استلموا وخرجوا من راكاتهم. */
    fun received(): Flow<List<PersonName>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun receivedCount(): Flow<Int> = kotlinx.coroutines.flow.flowOf(0)
    /** «استلم»: بتتحول مستلمة وتتنقل لراك المستلمين. */
    suspend fun receive(person: PersonName) {}
    /** «رجّع للراك»: بترجع لراكها الأصلي وما استلمتش. */
    suspend fun unreceive(people: List<PersonName>) {}
    suspend fun restoreNow(): Int
    suspend fun autoBackupIfStale(): Boolean
    suspend fun saveAll()
    suspend fun addName(name: String, container: Int)
    suspend fun addMany(text: String, container: Int, area: String = ""): Int
    suspend fun setArea(person: PersonName, area: String) {}
    /** Puts rows back exactly as they were (used by the rack reset undo). */
    suspend fun restorePeople(people: List<PersonName>) {}
    /** Saves reviewed drafts (name + rack + area) in one go. */
    suspend fun addDrafts(drafts: List<Draft>): Int = 0
    fun closes(): Flow<List<Close>> = kotlinx.coroutines.flow.flowOf(emptyList())
    /** Today's numbers, read-only. */
    suspend fun todayClose(): Close? = null
    /** Stores the snapshot for today; replacing an existing close of the same day. */
    suspend fun saveClose(close: Close) {}
    suspend fun closeOf(day: String): Close? = null
    /** Folds [drop] into [keep]; returns the log entry so the merge can be undone. */
    suspend fun merge(keep: PersonName, drop: PersonName): LogEntry? = null
    /** Names marked delivered today, from the log. */
    fun doneToday(): Flow<Int> = kotlinx.coroutines.flow.flowOf(0)
    /** Writes the whole list as UTF-8 CSV (with BOM) and returns the file. */
    suspend fun exportCsv(): java.io.File? = null
    /** Fills empty areas from the name/note where a place is clearly there. Returns how many. */
    suspend fun applySuggestedAreas(): Int = 0
    suspend fun delete(id: String)
    suspend fun join(code: String): Result<Int>
    suspend fun previewSync(): Result<SyncPreview>
    suspend fun unlinkCode(): Result<Int>
    suspend fun sync(): Result<SyncReport>
    /** تصدير: اللي على التليفون بيستبدل اللي على السحابة. */
    suspend fun exportAll(): Result<Int> = Result.success(0)
    /** جلب: اللي على السحابة بيستبدل اللي على التليفون، بعد نسخة محلية. */
    suspend fun importAll(): Result<Int> = Result.success(0)
    /** عدد الأسماء في كل كود، بقراءة مباشرة لكل واحد (من غير قايمة). */
    suspend fun codeInfo(codes: List<String>): List<CodeInfo> = emptyList()
    /** تقفيل اليوم: بيمسح المستلمين من التليفون ومن السحابة، وبيرجّع اللي حصل. */
    suspend fun closeReceived(): Result<CloseResult> = Result.success(CloseResult(0, -1, false))
    suspend fun undo(entry: LogEntry): Boolean
    suspend fun clearLog()
}
