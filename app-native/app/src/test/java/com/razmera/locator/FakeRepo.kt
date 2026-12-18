package com.razmera.locator

import com.razmera.locator.data.LocatorRepo
import com.razmera.locator.data.LogEntry
import com.razmera.locator.data.PersonName
import com.razmera.locator.data.Settings
import com.razmera.locator.data.SyncPreview
import com.razmera.locator.data.SyncReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory stand-in for Repo so screens can be rendered off-device. */
class FakeRepo(
    names: List<PersonName> = sampleNames(),
    private val state: Settings = sampleSettings()
) : LocatorRepo {
    private val all = MutableStateFlow(names)
    private val settingsFlow = MutableStateFlow(state)
    private val logFlow = MutableStateFlow(
        listOf(
            LogEntry(
                id = 1, action = "done", name = "نورا مجدي", container = 2, device = "KD6PX7FB",
                before = "{\"id\":\"n:نورا مجدي#2\",\"name\":\"نورا مجدي\",\"container\":2,\"done\":false,\"note\":\"\",\"addedAt\":1797000000000,\"kind\":\"normal\",\"status\":\"\"}",
                after = "{\"id\":\"n:نورا مجدي#2\",\"name\":\"نورا مجدي\",\"container\":2,\"done\":true,\"note\":\"\",\"addedAt\":1797000000000,\"kind\":\"normal\",\"status\":\"\"}"
            ),
            LogEntry(id = 2, action = "sync", name = "109 اسم", at = System.currentTimeMillis() - 3_600_000),
            LogEntry(
                id = 3, action = "delete", name = "سارة فتحي", container = 6,
                before = "{\"id\":\"n:سارة فتحي#6\",\"name\":\"سارة فتحي\",\"container\":6,\"done\":false,\"note\":\"\",\"addedAt\":1797000000000,\"kind\":\"normal\",\"status\":\"\"}"
            )
        )
    )

    override fun search(query: String): Flow<List<PersonName>> = MutableStateFlow(
        if (query.isBlank()) all.value
        else all.value.filter { com.razmera.locator.data.Arabic.matches(it, com.razmera.locator.data.Arabic.fold(query.trim())) }
    )

    override fun inContainer(number: Int): Flow<List<PersonName>> = MutableStateFlow(all.value.filter { it.container == number })
    override fun count(): Flow<Int> = MutableStateFlow(all.value.size)
    override fun settings(): Flow<Settings?> = settingsFlow
    override fun log(): Flow<List<LogEntry>> = logFlow
    override suspend fun ensureSettings(): Settings = state
    override fun labels(settings: Settings?): Map<Int, String> = mapOf(7 to "الشحن والمرتجعات")
    override suspend fun setStatus(person: PersonName, status: String) {}
    override suspend fun setShippingRack(rack: Int) {}
    override suspend fun toggleShipping(rack: Int) {}
    override suspend fun setLabel(rack: Int, label: String) {}
    override suspend fun restoreFromBackupIfEmpty(): Int = 0
    override fun backupExists(): Boolean = true
    override suspend fun addRack(number: Int): Int = number
    override suspend fun firstFreeRack(): Int = 14
    override suspend fun deleteRack(number: Int): Int = 0
    override suspend fun updateCustomer(person: PersonName, name: String, rack: Int, done: Boolean, area: String, phone: String) {}
    override suspend fun removeMany(people: List<PersonName>) {}
    override suspend fun moveMany(people: List<PersonName>, rack: Int) {}
    override suspend fun deleteDelivered(rack: Int?): Int = 0
    override suspend fun setStaleDays(days: Int) {}
    override suspend fun countStale(days: Int): Int = 3
    override fun allNamesFlow(): kotlinx.coroutines.flow.Flow<List<PersonName>> = kotlinx.coroutines.flow.flowOf(sampleNames())
    override suspend fun undo(entry: LogEntry): Boolean = true
    override suspend fun previewSync(): Result<SyncPreview> = Result.success(SyncPreview(109, 98, 11, 3, 0, 426, 0L))
    override suspend fun unlinkCode(): Result<Int> = Result.success(109)
    override fun rackStats(): kotlinx.coroutines.flow.Flow<List<com.razmera.locator.data.RackStat>> =
        kotlinx.coroutines.flow.flowOf(
            sampleNames().groupBy { it.container }.map { (rack, rows) ->
                com.razmera.locator.data.RackStat(rack, rows.size, rows.count { it.done })
            }
        )
    override suspend fun rackCounts(): Map<Int, Int> = sampleNames().groupingBy { it.container }.eachCount()
    override suspend fun allNames(): List<PersonName> = all.value
    override suspend fun rename(person: PersonName, name: String) {}
    override suspend fun remove(person: PersonName) {}
    override suspend fun move(person: PersonName, rack: Int) {}
    override suspend fun setDone(person: PersonName, done: Boolean) {}
    override suspend fun restoreNow(): Int = 0
    override suspend fun autoBackupIfStale(): Boolean = false
    override suspend fun saveAll() {}
    override suspend fun addName(name: String, container: Int) {}
    override suspend fun addMany(text: String, container: Int, area: String): Int = 0
    override suspend fun delete(id: String) {}
    override suspend fun join(code: String): Result<Int> = Result.success(0)
    override suspend fun sync(): Result<SyncReport> = Result.success(SyncReport(sampleNames().size, false, 0, 0))
    override suspend fun clearLog() {}
}

fun sampleSettings() = Settings(
    storeCode = "X7K2M9",
    deviceName = "KD6PX7FB",
    containerCount = 13,
    staleDays = 7,
    shippingRack = 7,
    lastSync = System.currentTimeMillis() - 1_800_000,
    labels = """{"7":"الشحن والمرتجعات"}"""
)

fun sampleNames(): List<PersonName> {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val rows = listOf(
        Triple("حبيبة طارق", 4, 2), Triple("حبيبة سيد", 8, 5), Triple("نورا مجدي", 2, 1),
        Triple("سارة فتحي", 6, 9), Triple("منة الله أحمد", 1, 3), Triple("آية مجدي الجيزة", 1, 12),
        Triple("جنة عين شمس", 3, 4), Triple("أم مالك بولاق", 7, 20), Triple("شيماء محمود الوراق", 7, 6),
        Triple("إيمان فضالي طنطا", 1, 15), Triple("اسراء خالد القاهرة", 2, 1), Triple("أم عمر محل دودو", 2, 8),
        Triple("أم عبد الرحمن السيدة زينب القاهرة", 2, 4)
    )
    return rows.mapIndexed { index, (name, rack, age) ->
        PersonName(
            id = "n:$name#$rack",
            name = name,
            container = rack,
            done = index % 3 == 0,
            addedAt = now - age * day,
            status = when {
                rack != 7 -> ""
                index % 3 == 0 -> "delivered"
                index % 3 == 1 -> "shipped"
                else -> "ready"
            }
        )
    }
}
