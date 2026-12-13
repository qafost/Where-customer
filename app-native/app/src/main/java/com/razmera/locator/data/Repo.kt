package com.razmera.locator.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.random.Random

class Repo(private val context: Context) {
    private val db = AppDb.get(context)
    private val sync = SyncClient()

    fun search(query: String): Flow<List<PersonName>> = db.names().search(query.trim())
    fun inContainer(number: Int): Flow<List<PersonName>> = db.names().inContainer(number)
    fun count(): Flow<Int> = db.names().count()
    fun settings(): Flow<Settings?> = db.settings().flow()
    fun log(): Flow<List<LogEntry>> = db.log().recent()

    suspend fun ensureSettings(): Settings = withContext(Dispatchers.IO) {
        val existing = db.settings().get()
        if (existing == null) {
            val fresh = Settings(storeCode = randomCode(6), deviceName = randomCode(8), labels = withLabel("", 7, SHIPPING_LABEL))
            db.settings().save(fresh)
            fresh
        } else if (!hasLabel(existing.labels, 7)) {
            // Rack 7 is the shipping / returns rack unless someone names it otherwise.
            val merged = existing.copy(labels = withLabel(existing.labels, 7, SHIPPING_LABEL))
            db.settings().save(merged)
            merged
        } else {
            existing
        }
    }

    fun labels(settings: Settings?): Map<Int, String> {
        val raw = settings?.labels ?: return emptyMap()
        val out = LinkedHashMap<Int, String>()
        runCatching { org.json.JSONObject(raw) }.getOrNull()?.let { obj ->
            obj.keys().forEach { key ->
                val rack = key.toIntOrNull() ?: return@forEach
                val value = obj.optString(key, "").trim()
                if (value.isNotEmpty()) out[rack] = value
            }
        }
        return out
    }

    /** Shipping status for the shipping rack: ready / shipped / returned / delivered. */
    suspend fun setStatus(person: PersonName, status: String) = withContext(Dispatchers.IO) {
        db.names().upsert(person.copy(status = status, done = status == "delivered"))
        db.log().add(LogEntry(action = status.ifEmpty { "status" }, name = person.name, container = person.container))
        markDirty()
        saveAll()
    }

    suspend fun setShippingRack(rack: Int) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        db.settings().save(settings.copy(shippingRack = rack))
    }

    suspend fun setLabel(rack: Int, label: String) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        db.settings().save(settings.copy(labels = withLabel(settings.labels, rack, label.trim()), dirty = true))
        saveAll()
    }

    private fun hasLabel(raw: String, rack: Int): Boolean =
        runCatching { org.json.JSONObject(raw).has(rack.toString()) }.getOrDefault(false)

    private fun withLabel(raw: String, rack: Int, label: String): String {
        val obj = runCatching { org.json.JSONObject(raw) }.getOrElse { org.json.JSONObject() }
        obj.put(rack.toString(), label)
        return obj.toString()
    }

    private fun mergeLabels(local: String, remote: Map<Int, String>): String {
        if (remote.isEmpty()) return local
        var out = local
        remote.forEach { (rack, label) -> out = withLabel(out, rack, label) }
        return out
    }

    /** First run on a fresh install: bring the names back from the copy in public storage. */
    suspend fun restoreFromBackupIfEmpty(): Int = withContext(Dispatchers.IO) {
        if (db.names().all().isNotEmpty()) return@withContext 0
        val raw = Backup.load(context) ?: return@withContext 0
        val parsed = Payload.parse(raw)
        if (parsed.isEmpty()) return@withContext 0
        db.names().upsert(parsed)
        parsed.size
    }

    fun backupExists(): Boolean = Backup.exists(context)

    /** "+ راك جديد": one more rack, kept in settings and in the synced payload. */
    suspend fun addRack(): Int = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        val next = settings.containerCount + 1
        db.settings().save(settings.copy(containerCount = next, dirty = true))
        saveAll()
        next
    }

    /** One save for the customer sheet: name, rack and status together. */
    suspend fun updateCustomer(person: PersonName, name: String, rack: Int, done: Boolean) = withContext(Dispatchers.IO) {
        val clean = name.trim().ifEmpty { person.name }
        db.names().delete(person.id)
        db.names().upsert(
            PersonName(
                id = "n:" + clean + "#" + rack,
                name = clean,
                container = rack,
                done = done,
                note = person.note,
                addedAt = person.addedAt,
                kind = person.kind
            )
        )
        db.log().add(LogEntry(action = "edit", name = clean, container = person.container, target = rack))
        markDirty()
        saveAll()
    }

    suspend fun removeMany(people: List<PersonName>) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        people.forEach { db.names().delete(it.id) }
        db.log().add(LogEntry(action = "delete", name = "${people.size} أسماء"))
        markDirty()
        saveAll()
    }

    suspend fun moveMany(people: List<PersonName>, rack: Int) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        people.forEach { person ->
            if (person.container != rack) {
                db.names().delete(person.id)
                db.names().upsert(person.copy(id = "n:" + person.name + "#" + rack, container = rack))
            }
        }
        db.log().add(LogEntry(action = "move", name = "${people.size} أسماء", target = rack))
        markDirty()
        saveAll()
    }

    /** "حذف كل اللي اتسلم": inside one rack, or everywhere when rack is null. */
    suspend fun deleteDelivered(rack: Int?): Int = withContext(Dispatchers.IO) {
        val victims = db.names().all().filter { it.done && (rack == null || it.container == rack) }
        victims.forEach { db.names().delete(it.id) }
        if (victims.isNotEmpty()) {
            db.log().add(LogEntry(action = "delete", name = "${victims.size} اتسلموا", container = rack))
            markDirty()
            saveAll()
        }
        victims.size
    }

    suspend fun setStaleDays(days: Int) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        db.settings().save(settings.copy(staleDays = days))
    }

    /** Names added more than [days] days ago that nobody has marked as delivered. */
    suspend fun countStale(days: Int): Int = withContext(Dispatchers.IO) {
        if (days <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        db.names().all().count { !it.done && it.addedAt < cutoff }
    }

    suspend fun allNames(): List<PersonName> = withContext(Dispatchers.IO) { db.names().all() }

    suspend fun rename(person: PersonName, name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty() || clean == person.name) return@withContext
        db.names().delete(person.id)
        db.names().upsert(person.copy(id = "n:" + clean + "#" + person.container, name = clean))
        db.log().add(LogEntry(action = "rename", name = clean, container = person.container, target = person.container))
        markDirty()
        saveAll()
    }

    suspend fun remove(person: PersonName) = withContext(Dispatchers.IO) {
        db.names().delete(person.id)
        db.log().add(LogEntry(action = "delete", name = person.name, container = person.container))
        markDirty()
        saveAll()
    }

    suspend fun move(person: PersonName, rack: Int) = withContext(Dispatchers.IO) {
        if (rack == person.container) return@withContext
        db.names().delete(person.id)
        db.names().upsert(person.copy(id = "n:" + person.name + "#" + rack, container = rack))
        db.log().add(LogEntry(action = "move", name = person.name, container = person.container, target = rack))
        markDirty()
        saveAll()
    }

    /** استلم / ما استلم, stored locally and pushed on the next sync. */
    suspend fun setDone(person: PersonName, done: Boolean) = withContext(Dispatchers.IO) {
        db.names().upsert(person.copy(done = done))
        db.log().add(LogEntry(action = if (done) "done" else "undone", name = person.name, container = person.container))
        markDirty()
        saveAll()
    }

    /** Restore the copy in public storage even when the database already has names. */
    suspend fun restoreNow(): Int = withContext(Dispatchers.IO) {
        val raw = Backup.load(context) ?: return@withContext -1
        val parsed = Payload.parse(raw)
        if (parsed.isEmpty()) return@withContext -1
        db.names().upsert(parsed)
        db.log().add(LogEntry(action = "import", name = "${parsed.size} أسماء", container = null))
        saveAll()
        parsed.size
    }

    suspend fun saveAll() = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        Backup.save(context, Payload.build(db.names().all(), settings))
    }

    suspend fun addName(name: String, container: Int) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext
        db.names().upsert(PersonName(id = "n:" + clean + "#" + container, name = clean, container = container))
        db.log().add(LogEntry(action = "add", name = clean, container = container))
        markDirty()
        saveAll()
    }

    suspend fun addMany(text: String, container: Int): Int = withContext(Dispatchers.IO) {
        val rows = text.split("\n", ",").map { it.trim() }.filter { it.isNotEmpty() }
        val items = rows.map { PersonName(id = "n:" + it + "#" + container, name = it, container = container) }
        if (items.isNotEmpty()) {
            db.names().upsert(items)
            db.log().add(LogEntry(action = "add", name = "${items.size} أسماء", container = container))
            markDirty()
            saveAll()
        }
        items.size
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        db.names().delete(id)
        markDirty()
        saveAll()
    }

    private suspend fun markDirty() {
        val settings = ensureSettings()
        db.settings().save(settings.copy(dirty = true, updatedAt = System.currentTimeMillis()))
    }

    suspend fun join(code: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val clean = code.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6)
            if (clean.length != 6) return@withContext Result.failure(IllegalArgumentException("الكود 6 حروف"))
            val remote = sync.pull(clean) ?: return@withContext Result.failure(IllegalStateException("مفيش بيانات بالكود ده"))
            val names = Payload.parse(remote.payload ?: "")
            if (names.isEmpty()) return@withContext Result.failure(IllegalStateException("المستند ده فاضي"))
            db.names().clear()
            db.names().upsert(names)
            val settings = ensureSettings()
            val remoteLabels = Payload.parseLabels(remote.payload ?: "")
            db.settings().save(
                settings.copy(
                    storeCode = clean,
                    rev = remote.rev,
                    updatedAt = remote.updatedAt,
                    dirty = false,
                    lastSync = System.currentTimeMillis(),
                    labels = mergeLabels(settings.labels, remoteLabels)
                )
            )
            saveAll()
            Result.success(names.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sync(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            if (settings.storeCode.isBlank()) return@withContext Result.failure(IllegalStateException("مفيش كود متجر"))
            val remote = sync.pull(settings.storeCode)
            val localNames = db.names().all()
            if (remote == null) {
                sync.push(settings.storeCode, Payload.build(localNames, settings), 1, settings.deviceName)
            } else {
                val remoteNames = Payload.parse(remote.payload ?: "")
                val remoteIsNewer = remote.updatedAt > settings.updatedAt
                val remoteEmpty = remoteNames.isEmpty()
                if (remoteIsNewer && !(remoteEmpty && localNames.isNotEmpty())) {
                    db.names().clear()
                    db.names().upsert(remoteNames)
                } else if (settings.dirty || remoteEmpty || settings.updatedAt >= remote.updatedAt) {
                    val payload = Payload.build(db.names().all(), settings)
                    sync.push(settings.storeCode, payload, maxOf(remote.rev, settings.rev) + 1, settings.deviceName)
                }
                db.settings().save(
                    ensureSettings().copy(
                        labels = mergeLabels(settings.labels, Payload.parseLabels(remote.payload ?: "")),
                        rev = maxOf(remote.rev, settings.rev),
                        updatedAt = System.currentTimeMillis(),
                        dirty = false,
                        lastSync = System.currentTimeMillis()
                    )
                )
            }
            db.settings().save(ensureSettings().copy(lastSync = System.currentTimeMillis(), dirty = false))
            saveAll()
            Result.success(db.names().all().size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearLog() = withContext(Dispatchers.IO) { db.log().clear() }

    companion object {
        const val SHIPPING_LABEL = "الشحن والمرتجعات"
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun randomCode(length: Int): String = buildString {
            repeat(length) { append(ALPHABET[Random.nextInt(ALPHABET.length)]) }
        }
    }
}
