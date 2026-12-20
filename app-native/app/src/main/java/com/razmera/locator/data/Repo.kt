package com.razmera.locator.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.random.Random

class Repo(private val context: Context) : LocatorRepo {
    private val db = AppDb.get(context)

    private val sync = SyncClient()

    override fun search(query: String): Flow<List<PersonName>> {
        val needle = Arabic.fold(query.trim())
        val first = needle.split(' ').firstOrNull().orEmpty()
        return db.names().allFlow().map { all ->
            if (needle.isEmpty()) emptyList()
            else all
                // اللي استلموا خرجوا من الراكات، فمش بيظهروا في البحث.
                .filter { !it.received && Arabic.matchesAll(it, needle) }
                // Names that start with the first word come first.
                .sortedByDescending { Arabic.fold(it.name).startsWith(first) }
        }
    }
    override fun inContainer(number: Int): Flow<List<PersonName>> = db.names().inContainer(number)
    override fun received(): Flow<List<PersonName>> = db.names().receivedFlow()
    override fun receivedCount(): Flow<Int> = db.names().receivedCount()
    override fun count(): Flow<Int> = db.names().count()
    override fun allNamesFlow(): Flow<List<PersonName>> = db.names().allFlow()
    override fun settings(): Flow<Settings?> = db.settings().flow()
    override fun log(): Flow<List<LogEntry>> = db.log().recent()

    private suspend fun save(one: PersonName) = db.names().upsert(one)

    private suspend fun save(items: List<PersonName>) = db.names().upsert(items)

    override fun rackStats(): Flow<List<RackStat>> = db.names().rackStats()

    override suspend fun ensureSettings(): Settings = withContext(Dispatchers.IO) {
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

    override fun labels(settings: Settings?): Map<Int, String> {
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
    override suspend fun setStatus(person: PersonName, status: String) = withContext(Dispatchers.IO) {
        val updated = person.copy(status = status, done = status == "delivered").touch()
        save(updated)
        logChange(status.ifEmpty { "status" }, person, updated)
        markDirty()
        saveAll()
    }

    override suspend fun setShippingRack(rack: Int) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        db.settings().save(settings.copy(shippingRack = rack))
        markDirty()
    }

    override suspend fun setLabel(rack: Int, label: String) = withContext(Dispatchers.IO) {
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

    private fun labelOf(raw: String, rack: Int): String =
        runCatching { org.json.JSONObject(raw).optString(rack.toString(), "") }.getOrDefault("")

    private fun mergeLabels(local: String, remote: Map<Int, String>): String {
        if (remote.isEmpty()) return local
        var out = local
        remote.forEach { (rack, label) -> out = withLabel(out, rack, label) }
        return out
    }

    /** First run on a fresh install: bring the names back from the copy in public storage. */
    override suspend fun restoreFromBackupIfEmpty(): Int = withContext(Dispatchers.IO) {
        if (db.names().all().isNotEmpty()) return@withContext 0
        val raw = Backup.load(context) ?: return@withContext 0
        val parsed = Payload.parse(raw)
        if (parsed.isEmpty()) return@withContext 0
        save(parsed)
        parsed.size
    }

    override fun backupExists(): Boolean = Backup.exists(context)

    /** "+ راك جديد": one more rack, kept in settings and in the synced payload. */
    /** Adds a rack, growing the range when the number is past the end. */
    override suspend fun addRack(number: Int): Int = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        val target = number.coerceAtLeast(1)
        val next = maxOf(settings.containerCount, target)
        db.settings().save(settings.copy(containerCount = next, dirty = true))
        db.log().add(LogEntry(action = "add", name = "راك $target"))
        saveAll()
        target
    }

    /** First rack number with no names in it. */
    override suspend fun firstFreeRack(): Int = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        val used = db.names().all().map { it.container }.toSet()
        (1..settings.containerCount + 1).firstOrNull { it !in used } ?: (settings.containerCount + 1)
    }

    /** Deletes a rack: its names go, racks after it shift down so numbering stays tight. */
    override suspend fun deleteRack(number: Int): Int = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        val victims = db.names().all().filter { it.container == number }
        victims.forEach { db.names().delete(it.id) }
        db.names().all().filter { it.container > number }.forEach { person ->
            db.names().delete(person.id)
            save(person.copy(id = "n:" + person.name + "#" + (person.container - 1), container = person.container - 1))
        }
        val labels = runCatching { org.json.JSONObject(settings.labels) }.getOrNull()
        if (labels != null) {
            val rebuilt = org.json.JSONObject()
            labels.keys().forEach { key ->
                val rack = key.toIntOrNull() ?: return@forEach
                if (rack == number) return@forEach
                val shifted = if (rack > number) rack - 1 else rack
                rebuilt.put(shifted.toString(), labels.optString(key, ""))
            }
            db.settings().save(ensureSettings().copy(labels = rebuilt.toString()))
        }
        db.settings().save(
            ensureSettings().copy(
                containerCount = (settings.containerCount - 1).coerceAtLeast(1),
                shippingRack = if (settings.shippingRack >= number) (settings.shippingRack - 1).coerceAtLeast(1) else settings.shippingRack,
                dirty = true
            )
        )
        db.log().add(LogEntry(action = "delete", name = "راك $number"))
        markDirty()
        saveAll()
        victims.size
    }

    /** One save for the customer sheet: name, rack and status together. */
    override suspend fun updateCustomer(person: PersonName, name: String, rack: Int, done: Boolean, area: String, phone: String) = withContext(Dispatchers.IO) {
        val clean = name.trim().ifEmpty { person.name }
        db.names().delete(person.id)
        save(
            PersonName(
                id = "n:" + clean + "#" + rack,
                name = clean,
                container = rack,
                done = done,
                note = person.note,
                addedAt = person.addedAt,
                kind = person.kind,
                status = person.status,
                area = area.trim().ifEmpty { person.area },
                phone = Phones.clean(phone).ifEmpty { person.phone },
                received = person.received,
                updatedAt = System.currentTimeMillis()
            )
        )
        db.log().add(LogEntry(action = "edit", name = clean, container = person.container, target = rack))
        markDirty()
        saveAll()
    }

    override suspend fun removeMany(people: List<PersonName>) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        people.forEach { db.names().delete(it.id) }
        db.log().add(LogEntry(action = "delete", name = "${people.size} أسماء"))
        markDirty()
        saveAll()
    }

    override suspend fun moveMany(people: List<PersonName>, rack: Int) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        people.forEach { person ->
            if (person.container != rack) {
                db.names().delete(person.id)
                save(person.copy(id = "n:" + person.name + "#" + rack, container = rack).touch())
            }
        }
        db.log().add(LogEntry(action = "move", name = "${people.size} أسماء", target = rack))
        markDirty()
        saveAll()
    }

    /** "حذف كل اللي اتسلم": inside one rack, or everywhere when rack is null. */
    override suspend fun deleteDelivered(rack: Int?): Int = withContext(Dispatchers.IO) {
        val victims = db.names().all()
            .filter { it.done && !it.received && (rack == null || it.container == rack) }
        victims.forEach { db.names().delete(it.id) }
        if (victims.isNotEmpty()) {
            db.log().add(LogEntry(action = "delete", name = "${victims.size} اتسلموا", container = rack))
            markDirty()
            saveAll()
        }
        victims.size
    }

    override suspend fun setStaleDays(days: Int) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        db.settings().save(settings.copy(staleDays = days))
    }

    /** Names added more than [days] days ago that nobody has marked as delivered. */
    override suspend fun countStale(days: Int): Int = withContext(Dispatchers.IO) {
        if (days <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        db.names().all().count { !it.done && !it.received && it.addedAt < cutoff }
    }

    override suspend fun rackCounts(): Map<Int, Int> = withContext(Dispatchers.IO) {
        db.names().all().groupingBy { it.container }.eachCount()
    }

    override suspend fun allNames(): List<PersonName> = withContext(Dispatchers.IO) { db.names().all() }

    override suspend fun rename(person: PersonName, name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty() || clean == person.name) return@withContext
        db.names().delete(person.id)
        save(person.copy(id = "n:" + clean + "#" + person.container, name = clean).touch())
        db.log().add(LogEntry(action = "rename", name = clean, container = person.container, target = person.container))
        markDirty()
        saveAll()
    }

    override suspend fun remove(person: PersonName) = withContext(Dispatchers.IO) {
        db.names().delete(person.id)
        logChange("delete", person, null)
        markDirty()
        saveAll()
    }

    override suspend fun move(person: PersonName, rack: Int) = withContext(Dispatchers.IO) {
        if (rack == person.container) return@withContext
        db.names().delete(person.id)
        val moved = person.copy(id = "n:" + person.name + "#" + rack, container = rack).touch()
        save(moved)
        logChange("move", person, moved, target = rack)
        markDirty()
        saveAll()
    }

    /** استلم / ما استلم, stored locally and pushed on the next sync. */
    override suspend fun setDone(person: PersonName, done: Boolean) = withContext(Dispatchers.IO) {
        val updated = person.copy(done = done).touch()
        save(updated)
        logChange(if (done) "done" else "undone", person, updated)
        markDirty()
        saveAll()
    }

    /**
     * «استلم» = بتنزل من راكها وتتحفظ في راك المستلمين. الراك الأصلي بيفضل مخزّن
     * في [PersonName.container] عشان «رجّع» ترجّعها لمكانها بالظبط.
     */
    override suspend fun receive(person: PersonName) = withContext(Dispatchers.IO) {
        val updated = person.copy(received = true, done = true).touch()
        save(updated)
        logChange("done", person, updated)
        markDirty()
        saveAll()
    }

    /** «رجّع للراك»: بترجع لراكها الأصلي وحالتها «ما استلم». */
    override suspend fun unreceive(people: List<PersonName>) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        val back = people.map { it.copy(received = false, done = false).touch() }
        save(back)
        if (back.size == 1) logChange("undone", people.first(), back.first())
        else db.log().add(LogEntry(action = "undone", name = "${back.size} أسماء"))
        markDirty()
        saveAll()
    }

    /** Restore the copy in public storage even when the database already has names. */
    override suspend fun restoreNow(): Int = withContext(Dispatchers.IO) {
        val raw = Backup.load(context) ?: return@withContext -1
        val parsed = Payload.parse(raw)
        if (parsed.isEmpty()) return@withContext -1
        save(parsed)
        db.log().add(LogEntry(action = "import", name = "${parsed.size} أسماء", container = null))
        saveAll()
        parsed.size
    }

    /**
     * A dated copy of the data inside the app's own folder, once a day, keeping the newest three.
     * Cheap insurance: if a future schema change or a bad merge ever loses rows, the last good
     * copy is still on the phone.
     */
    override suspend fun autoBackupIfStale(): Boolean = withContext(Dispatchers.IO) {
        val dir = java.io.File(context.filesDir, "backups").apply { mkdirs() }
        val newest = dir.listFiles()?.maxByOrNull { it.lastModified() }
        val day = 24 * 60 * 60 * 1000L
        if (newest != null && System.currentTimeMillis() - newest.lastModified() < day) return@withContext false
        val json = Payload.build(db.names().all(), db.settings().get() ?: ensureSettings())
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
        val file = java.io.File(dir, "names-$stamp.json")
        file.writeText(json)
        // keep the newest three copies only
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
        true
    }

    override suspend fun saveAll() = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        Backup.save(context, Payload.build(db.names().all(), settings))
    }

    override suspend fun addName(name: String, container: Int) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext
        val fresh = PersonName(id = "n:" + clean + "#" + container, name = clean, container = container, updatedAt = System.currentTimeMillis())
        save(fresh)
        logChange("add", null, fresh)
        markDirty()
        saveAll()
    }

    override suspend fun addMany(text: String, container: Int, area: String): Int = withContext(Dispatchers.IO) {
        val rows = text.split("\n", ",").map { it.trim() }.filter { it.isNotEmpty() }
        val stamp = System.currentTimeMillis()
        val items = rows.map { PersonName(id = "n:" + it + "#" + container, name = it, container = container, area = area.trim(), updatedAt = stamp) }
        if (items.isNotEmpty()) {
            save(items)
            db.log().add(LogEntry(action = "add", name = "${items.size} أسماء", container = container))
            markDirty()
            saveAll()
        }
        items.size
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        db.names().delete(id)
        markDirty()
        saveAll()
    }

    override suspend fun restorePeople(people: List<PersonName>) = withContext(Dispatchers.IO) {
        if (people.isEmpty()) return@withContext
        // Undo لازم يكسب في المزامنة، فبيتختم بالوقت الحالي.
        save(people.map { it.touch() })
        db.log().add(LogEntry(action = "undo", name = "${people.size} أسماء", container = people.first().container))
        markDirty()
        saveAll()
    }

    override suspend fun setArea(person: PersonName, area: String) = withContext(Dispatchers.IO) {
        val clean = area.trim()
        if (clean == person.area) return@withContext
        save(person.copy(area = clean).touch())
        markDirty()
        saveAll()
    }

    override fun closes(): Flow<List<Close>> = db.closes().recent()

    private fun startOfToday(): Long = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    override suspend fun todayClose(): Close = withContext(Dispatchers.IO) {
        val start = startOfToday()
        val all = db.names().all()
        val added = all.count { it.addedAt >= start }
        val delivered = db.log().doneSince(start).first()
        val stats = all.groupBy { it.container }.mapValues { it.value.size }
        val busiest = stats.maxByOrNull { it.value }
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date(start))
        Close(
            day = day,
            added = added,
            delivered = delivered,
            waiting = all.count { !it.done && !it.received },
            busiestRack = busiest?.key ?: 0,
            busiestCount = busiest?.value ?: 0,
            total = all.size
        )
    }

    override suspend fun saveClose(close: Close) = withContext(Dispatchers.IO) {
        db.closes().save(close.copy(at = System.currentTimeMillis()))
    }

    override suspend fun closeOf(day: String): Close? = withContext(Dispatchers.IO) { db.closes().one(day) }

    override suspend fun addDrafts(drafts: List<Draft>): Int = withContext(Dispatchers.IO) {
        val items = drafts.map { draft ->
            PersonName(
                id = "n:" + draft.name.trim() + "#" + draft.rack,
                name = draft.name.trim(),
                container = draft.rack,
                area = draft.area.trim(),
                updatedAt = System.currentTimeMillis()
            )
        }.filter { it.name.length >= 2 }
        if (items.isEmpty()) return@withContext 0
        save(items)
        db.log().add(LogEntry(action = "add", name = "${items.size} أسماء", container = items.first().container))
        markDirty()
        saveAll()
        items.size
    }

    override suspend fun merge(keep: PersonName, drop: PersonName): LogEntry? = withContext(Dispatchers.IO) {
        if (keep.id == drop.id) return@withContext null
        val oldest = minOf(
            if (keep.addedAt > 0) keep.addedAt else Long.MAX_VALUE,
            if (drop.addedAt > 0) drop.addedAt else Long.MAX_VALUE
        ).let { if (it == Long.MAX_VALUE) 0L else it }
        val notes = listOfNotNull(keep.note, drop.note)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
        val merged = keep.copy(
            addedAt = oldest,
            note = notes.ifEmpty { null },
            done = keep.done || drop.done,
            area = keep.area.ifEmpty { drop.area }
        )
        db.names().delete(drop.id)
        save(merged)
        // Undo restores the dropped row; the merged row stays as it is.
        val entry = LogEntry(
            action = "merge",
            name = merged.name,
            container = merged.container,
            before = snap(drop),
            after = ""
        )
        db.log().add(entry)
        markDirty()
        saveAll()
        entry
    }

    override fun doneToday(): Flow<Int> {
        val start = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return db.log().doneSince(start)
    }

    /** Excel on Windows needs the BOM, otherwise Arabic arrives as garbage. */
    override suspend fun exportCsv(): java.io.File? = withContext(Dispatchers.IO) {
        val rows = db.names().all()
        if (rows.isEmpty()) return@withContext null
        val dir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val file = java.io.File(dir, "الزبائن-$stamp.csv")
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val text = buildString {
            append("الاسم,المنطقة,الموبايل,الراك,الملاحظة,تاريخ الإضافة,الحالة\n")
            rows.sortedWith(compareBy({ it.container }, { it.name })).forEach { person ->
                append(csv(person.name)).append(',')
                append(csv(person.area)).append(',')
                append(csv(person.phone)).append(',')
                append(person.container).append(',')
                append(csv(person.note ?: "")).append(',')
                append(if (person.addedAt > 0L) date.format(java.util.Date(person.addedAt)) else "").append(',')
                append(if (person.done) "اتلم" else "ما استلم").append('\n')
            }
        }
        file.writeText("\uFEFF" + text)
        file
    }

    private fun csv(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) "\"" + clean.replace("\"", "\"\"") + "\"" else clean
    }

    override suspend fun applySuggestedAreas(): Int = withContext(Dispatchers.IO) {
        val rows = db.names().all()
        val updates = rows.mapNotNull { person ->
            if (person.area.isNotEmpty()) return@mapNotNull null
            val guess = Areas.suggest(person.name, person.note) ?: return@mapNotNull null
            person.copy(area = guess)
        }
        if (updates.isNotEmpty()) {
            save(updates)
            markDirty()
            saveAll()
        }
        updates.size
    }

    private suspend fun markDirty() {
        val settings = ensureSettings()
        db.settings().save(settings.copy(dirty = true, updatedAt = System.currentTimeMillis()))
    }

    /**
     * ربط التليفون بكود متجر. مش استبدال: اللي على التليفون بيتحفظ في نسخة محلية الأول،
     * وبعدين بيتعمل اتحاد بينه وبين اللي على الكود — مفيش زبونة بتتشال من التليفون.
     * واللي على التليفون ومش على الكود بيترفع عليه على طول.
     */
    override suspend fun join(code: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val clean = code.uppercase().replace(Regex("[^A-Z0-9]"), "").take(6)
            if (clean.length != 6) return@withContext Result.failure(IllegalArgumentException("الكود 6 حروف"))
            val remote = sync.pull(clean) ?: return@withContext Result.failure(IllegalStateException("مفيش بيانات بالكود ده"))
            val names = Payload.parse(remote.payload ?: "")
            if (names.isEmpty()) return@withContext Result.failure(IllegalStateException("المستند ده فاضي"))
            val settings = ensureSettings()
            val local = db.names().all()
            // نسخة محلية قبل أي حاجة: لو الكود الجديد ناقص، الأسماء مش بتضيع.
            Backup.save(context, Payload.build(local, settings))
            val merged = SyncMerge.merge(local, names)
            db.names().clear()
            save(merged)
            val racks = maxOf(settings.containerCount, merged.maxOfOrNull { it.container } ?: 0)
            val nextSettings = settings.copy(
                storeCode = clean,
                rev = remote.rev,
                updatedAt = remote.updatedAt,
                dirty = false,
                lastSync = System.currentTimeMillis(),
                containerCount = racks,
                labels = mergeLabels(settings.labels, Payload.parseLabels(remote.payload ?: ""))
            )
            db.settings().save(nextSettings)
            val payload = Payload.build(merged, nextSettings)
            if (payload != (remote.payload ?: "")) {
                val pushed = runCatching { sync.push(clean, payload, remote.rev + 1, settings.deviceName) }.isSuccess
                db.settings().save(
                    ensureSettings().copy(
                        rev = if (pushed) remote.rev + 1 else remote.rev,
                        updatedAt = if (pushed) System.currentTimeMillis() else remote.updatedAt,
                        dirty = !pushed
                    )
                )
            }
            saveAll()
            Result.success(merged.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Every change keeps a JSON snapshot of the row, so the log can put it back exactly. */
    private fun snap(person: PersonName?): String = person?.let {
        org.json.JSONObject()
            .put("id", it.id)
            .put("name", it.name)
            .put("container", it.container)
            .put("done", it.done)
            .put("note", it.note ?: "")
            .put("addedAt", it.addedAt)
            .put("kind", it.kind)
            .put("status", it.status)
            .put("received", it.received)
            .toString()
    } ?: ""

    private fun restore(raw: String): PersonName? = runCatching {
        val o = org.json.JSONObject(raw)
        PersonName(
            id = o.getString("id"),
            name = o.getString("name"),
            container = o.getInt("container"),
            done = o.optBoolean("done", false),
            note = o.optString("note", "").ifEmpty { null },
            addedAt = o.optLong("addedAt", 0L),
            kind = o.optString("kind", "normal"),
            status = o.optString("status", ""),
            received = o.optBoolean("received", false)
        )
    }.getOrNull()

    private suspend fun logChange(
        action: String,
        before: PersonName?,
        after: PersonName?,
        name: String = "",
        target: Int? = null
    ) {
        db.log().add(
            LogEntry(
                action = action,
                name = name.ifEmpty { after?.name ?: before?.name ?: "" },
                container = before?.container ?: after?.container,
                target = target,
                before = snap(before),
                after = snap(after)
            )
        )
    }

    /** Put the row back the way it was before [entry]; the undo is itself logged. */
    override suspend fun undo(entry: LogEntry): Boolean = withContext(Dispatchers.IO) {
        if (entry.undone) return@withContext false
        val before = restore(entry.before)
        val after = restore(entry.after)
        when {
            before != null -> {
                if (after != null && after.id != before.id) db.names().delete(after.id)
                save(before.touch())
            }
            after != null -> db.names().delete(after.id)
            else -> return@withContext false
        }
        db.log().update(entry.copy(undone = true))
        logChange("undo", after, before)
        markDirty()
        saveAll()
        true
    }

    /** Read-only: pull the cloud copy and say what a sync would change. Nothing is written. */
    override suspend fun previewSync(): Result<SyncPreview> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            if (settings.storeCode.isBlank()) {
                return@withContext Result.failure(IllegalStateException("مفيش كود متجر — اربط المتجر الأول"))
            }
            val remote = sync.pull(settings.storeCode)
                ?: return@withContext Result.success(SyncPreview(db.names().all().size, 0, db.names().all().size, 0, 0, 0, 0L))
            val remoteNames = Payload.parse(remote.payload ?: "")
            val local = db.names().all()
            val merged = merge(local, remoteNames)
            val remoteKeys = remoteNames.map { identity(it) }.toHashSet()
            val localKeys = local.map { identity(it) }.toHashSet()
            val toAdd = merged.count { identity(it) !in localKeys }
            val toRemove = local.count { identity(it) !in merged.map { m -> identity(m) }.toHashSet() }
            val toUpdate = merged.count { item ->
                local.firstOrNull { identity(it) == identity(item) }?.let { mine ->
                    mine.done != item.done || mine.status != item.status ||
                        mine.addedAt != item.addedAt || mine.name != item.name
                } ?: false
            }
            Result.success(
                SyncPreview(
                    localTotal = local.size,
                    remoteTotal = remoteNames.size,
                    toAdd = toAdd,
                    toUpdate = toUpdate,
                    toRemove = toRemove,
                    rev = remote.rev,
                    remoteUpdatedAt = remote.updatedAt
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "تعذّر قراءة السحابة", e))
        }
    }

    /**
     * Unlink this phone from its store code: local names stay exactly as they are, the cloud
     * copy is not deleted (the rules do not allow it), and a fresh code is issued for new links.
     */
    override suspend fun unlinkCode(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            val count = db.names().all().size
            db.settings().save(
                settings.copy(
                    storeCode = randomCode(6),
                    rev = 0,
                    updatedAt = 0L,
                    lastSync = 0L,
                    dirty = true
                )
            )
            db.log().add(LogEntry(action = "unlink", name = "${settings.storeCode} · $count اسم"))
            markDirty()
            saveAll()
            Result.success(count)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Keys an entry by who it is and where it lives, so two devices agree on identity. */
    private fun identity(person: PersonName) = SyncMerge.identity(person)

    /** كل تعديل محلي بيختم الصف بالوقت، والدمج بياخد الأحدث. */
    private fun PersonName.touch() = copy(updatedAt = System.currentTimeMillis())

    /**
     * Local wins for what the cloud cannot know, the cloud fills gaps, and nothing is
     * ever dropped: the result is a union, and for each row the newest edit wins.
     */
    private fun merge(local: List<PersonName>, remote: List<PersonName>): List<PersonName> =
        SyncMerge.merge(local, remote)

    /**
     * المزامنة التلقائية اتشالت: مفيش دمج ولا استبدال بيحصل لوحده. اللي فاضل
     * هو نفس التصدير، وبيتنادى بس من مكان صريح.
     */
    override suspend fun sync(): Result<SyncReport> =
        exportAll().map { SyncReport(it, true, it, 0) }

    /**
     * تصدير: اللي على التليفون بيستبدل اللي على السحابة — مش دمج.
     * لو المستند على السحابة فيه أسماء مش على التليفون، بتتشال هناك.
     */
    override suspend fun exportAll(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            if (settings.storeCode.isBlank()) {
                return@withContext Result.failure(IllegalStateException("مفيش كود متجر — اربط الأول"))
            }
            val names = db.names().all()
            if (names.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("مفيش أسماء على التليفون — مش هرفع حاجة فاضية"))
            }
            val remote = runCatching { sync.pull(settings.storeCode) }.getOrNull()
            val nextRev = maxOf(remote?.rev ?: 0, settings.rev) + 1
            sync.push(settings.storeCode, Payload.build(names, settings), nextRev, settings.deviceName)
            db.settings().save(
                ensureSettings().copy(
                    rev = nextRev,
                    updatedAt = System.currentTimeMillis(),
                    lastSync = System.currentTimeMillis(),
                    dirty = false
                )
            )
            db.log().add(LogEntry(action = "export", name = "${names.size} أسماء"))
            Result.success(names.size)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "فشل التصدير", e))
        }
    }

    /**
     * جلب: اللي على السحابة بيستبدل اللي على التليفون — مش دمج.
     * بناخد نسخة محلية الأول، ولو الحفظ وقع في النص بنرجّع اللي كان على التليفون.
     */
    override suspend fun importAll(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            if (settings.storeCode.isBlank()) {
                return@withContext Result.failure(IllegalStateException("مفيش كود متجر — اربط الأول"))
            }
            val remote = sync.pull(settings.storeCode)
                ?: return@withContext Result.failure(IllegalStateException("مفيش بيانات على الكود ده"))
            val names = Payload.parse(remote.payload ?: "")
            if (names.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("السحابة فاضية — مش همسح اللي على التليفون"))
            }
            val local = db.names().all()
            // نسخة محلية قبل أي استبدال: لو حصل أي حاجة، الأسماء مش بتضيع.
            Backup.save(context, Payload.build(local, settings))
            try {
                db.names().clear()
                save(names)
            } catch (e: Exception) {
                db.names().clear()
                save(local)
                throw e
            }
            db.settings().save(
                ensureSettings().copy(
                    rev = remote.rev,
                    updatedAt = remote.updatedAt,
                    lastSync = System.currentTimeMillis(),
                    dirty = false,
                    containerCount = maxOf(settings.containerCount, names.maxOfOrNull { it.container } ?: 0),
                    labels = mergeLabels(settings.labels, Payload.parseLabels(remote.payload ?: ""))
                )
            )
            db.log().add(LogEntry(action = "import", name = "${names.size} أسماء"))
            saveAll()
            Result.success(names.size)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "فشل الجلب", e))
        }
    }

    /**
     * تقفيل اليوم: بيمسح كل اللي اتعلّم «استلم» من التليفون، وبعدين بيصدّر —
     * والتصدير بيستبدل مستند السحابة بالكامل، فالصفوف الممسوحة بتختفي منها كمان.
     * وبعدها بيقرا السحابة تاني ويتأكد إن العدد مطابق.
     */
    override suspend fun closeReceived(): Result<CloseResult> = withContext(Dispatchers.IO) {
        try {
            val settings = ensureSettings()
            val victims = db.names().all().filter { it.received }
            if (victims.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("مفيش حد مستلم تمسحه"))
            }
            // نسخة محلية الأول، قبل أي مسح.
            Backup.save(context, Payload.build(db.names().all(), settings))
            victims.forEach { db.names().delete(it.id) }
            db.log().add(LogEntry(action = "close", name = "${victims.size} اتسلموا"))
            val left = db.names().all()
            if (settings.storeCode.isBlank()) {
                return@withContext Result.success(
                    CloseResult(victims.size, -1, false, "اتمسحوا من التليفون. مفيش كود متجر، فالسحابة ما اتلمستش.")
                )
            }
            val pushed = exportAll()
            if (pushed.isFailure) {
                return@withContext Result.success(
                    CloseResult(
                        victims.size, -1, false,
                        "اتمسحوا من التليفون، والسحابة ما اتحدّثتش: " + (pushed.exceptionOrNull()?.message ?: "")
                    )
                )
            }
            val remote = runCatching { sync.pull(settings.storeCode) }.getOrNull()
            val remoteCount = remote?.let { Payload.parse(it.payload ?: "").size } ?: -1
            val verified = remoteCount == left.size
            Result.success(
                CloseResult(
                    victims.size, remoteCount, verified,
                    if (verified) "" else "السحابة فيها $remoteCount والمفروض ${left.size}"
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "فشل التقفيل", e))
        }
    }

    /** عدد الأسماء في كل كود. قراءة مستند واحد لكل كود — من غير قايمة على السحابة. */
    override suspend fun codeInfo(codes: List<String>): List<CodeInfo> = withContext(Dispatchers.IO) {
        val current = ensureSettings().storeCode
        codes.distinct().map { raw ->
            val clean = raw.uppercase().filter { it.isLetterOrDigit() }.take(6)
            if (clean.length != 6) {
                CodeInfo(code = raw, current = raw == current, error = "كود غير صالح")
            } else {
                runCatching {
                    val remote = sync.pull(clean)
                    when {
                        remote == null -> CodeInfo(code = clean, current = clean == current, error = "مفيش بيانات")
                        else -> CodeInfo(
                            code = clean,
                            names = Payload.parse(remote.payload ?: "").size,
                            rev = remote.rev,
                            updatedAt = remote.updatedAt,
                            current = clean == current
                        )
                    }
                }.getOrElse {
                    CodeInfo(code = clean, current = clean == current, error = "تعذّرت القراءة")
                }
            }
        }
    }

    /** Star on a rack card: tap to make it the shipping rack, tap again to clear it. */
    override suspend fun toggleShipping(rack: Int) = withContext(Dispatchers.IO) {
        val settings = ensureSettings()
        val next = if (settings.shippingRack == rack) 0 else rack
        var labels = settings.labels
        if (next == 0) {
            if (labelOf(labels, rack) == SHIPPING_LABEL) labels = withLabel(labels, rack, "")
        } else if (!hasLabel(labels, rack)) {
            labels = withLabel(labels, rack, SHIPPING_LABEL)
        }
        db.settings().save(settings.copy(shippingRack = next, labels = labels))
        db.log().add(LogEntry(action = if (next == 0) "unset-shipping" else "set-shipping", name = "راك $rack"))
        markDirty()
        saveAll()
    }

    override suspend fun clearLog() = withContext(Dispatchers.IO) { db.log().clear() }

    companion object {
        const val SHIPPING_LABEL = "الشحن والمرتجعات"
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun randomCode(length: Int): String = buildString {
            repeat(length) { append(ALPHABET[Random.nextInt(ALPHABET.length)]) }
        }
    }
}
