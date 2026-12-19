package com.razmera.locator.data

import org.json.JSONArray
import org.json.JSONObject

/** The store document format, shared with the WebView release so both read the same data. */
object Payload {
    /**
     * `added` is written by three different clients: the web build stores `yyyy-MM-dd`,
     * the native build stores millis, and hand edits show up as ISO strings. Anything we
     * cannot read stays 0 (unknown) so the UI can say so instead of showing "0 يوم".
     */
    private val datePatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun readTime(item: JSONObject, key: String): Long {
        val raw = item.opt(key) ?: return 0L
        if (raw is Number) {
            val value = raw.toLong()
            return if (value in 1..9_999_999_999L) value * 1000L else value
        }
        val text = (raw as? String)?.trim().orEmpty()
        if (text.isEmpty()) return 0L
        text.toLongOrNull()?.let { value ->
            return if (value in 1..9_999_999_999L) value * 1000L else value
        }
        for (pattern in datePatterns) {
            val format = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
            format.isLenient = false
            if (pattern.endsWith("'Z'")) format.timeZone = java.util.TimeZone.getTimeZone("UTC")
            val position = java.text.ParsePosition(0)
            val parsed = runCatching { format.parse(text, position) }.getOrNull()
            if (parsed != null && position.index == text.length) return parsed.time
        }
        return 0L
    }

    fun build(names: List<PersonName>, settings: Settings): String {
        val numbers = JSONArray()
        for (i in 1..settings.containerCount) numbers.put(i)
        val containers = JSONArray()
        for (c in 1..settings.containerCount) {
            val bucket = JSONArray()
            names.filter { it.container == c && it.kind == "normal" }.forEach { n ->
                bucket.put(
                    JSONObject()
                        .put("name", n.name)
                        .put("added", n.addedAt)
                        .put("done", n.done)
                        .put("note", n.note ?: "")
                        .put("status", n.status)
                        .put("area", n.area)
                        .put("phone", n.phone)
                        .put("received", n.received)
                        .put("upd", n.updatedAt)
                )
            }
            containers.put(bucket)
        }
        val ship = JSONArray()
        names.filter { it.kind != "normal" }.forEach { n ->
            ship.put(JSONObject().put("name", n.name).put("kind", n.kind).put("added", n.addedAt))
        }
        val labels = JSONObject()
        runCatching { JSONObject(settings.labels) }.getOrNull()?.let { obj ->
            obj.keys().forEach { key -> labels.put(key, obj.optString(key, "")) }
        }
        return JSONObject()
            .put("app", "container-finder")
            .put("labels", labels)
            .put("version", 3)
            .put("numbers", numbers)
            .put("containers", containers)
            .put("ship", ship)
            .put("limit", settings.limitPerContainer)
            .put("log", JSONArray())
            .toString()
    }

    /** Reads both the old "containers" layout and the newer "slots" one. */
    fun parse(raw: String): List<PersonName> {
        val out = ArrayList<PersonName>()
        val root = try { JSONObject(raw) } catch (e: Exception) { return out }
        val containers = root.optJSONArray("containers") ?: root.optJSONArray("slots")
        if (containers != null) {
            for (c in 0 until containers.length()) {
                val bucket = containers.optJSONArray(c) ?: continue
                for (i in 0 until bucket.length()) {
                    val item = bucket.optJSONObject(i) ?: continue
                    val name = item.optString("name", item.optString("n", "")).trim()
                    if (name.isEmpty()) continue
                    out.add(
                        PersonName(
                            id = item.optString("id", name + "#" + (c + 1)),
                            name = name,
                            container = c + 1,
                            done = item.optBoolean("done", false),
                            note = item.optString("note", "").ifEmpty { null },
                            addedAt = readTime(item, "added").takeIf { it > 0L }
                                ?: readTime(item, "addedAt").takeIf { it > 0L }
                                ?: 0L,
                            kind = "normal",
                            area = item.optString("area", "").trim(),
                            phone = item.optString("phone", "").trim(),
                            status = item.optString("status", "").ifEmpty {
                                if (item.optBoolean("done", false)) "delivered" else ""
                            },
                            received = item.optBoolean("received", false),
                            updatedAt = readTime(item, "upd")
                        )
                    )
                }
            }
        }
        val ship = root.optJSONArray("ship")
        if (ship != null) {
            for (i in 0 until ship.length()) {
                val item = ship.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                if (name.isEmpty()) continue
                out.add(
                    PersonName(
                        id = "ship:" + name,
                        name = name,
                        container = 0,
                        addedAt = readTime(item, "added").takeIf { it > 0L } ?: 0L,
                        kind = item.optString("kind", "ship")
                    )
                )
            }
        }
        return out
    }

    /** Rack labels ride along in the same document; an older document simply has none. */
    fun parseLabels(raw: String): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        val root = try { JSONObject(raw) } catch (e: Exception) { return out }
        val labels = root.optJSONObject("labels") ?: return out
        labels.keys().forEach { key ->
            val rack = key.toIntOrNull() ?: return@forEach
            val value = labels.optString(key, "").trim()
            if (value.isNotEmpty()) out[rack] = value
        }
        return out
    }

    fun countNames(raw: String): Int = parse(raw).size
}
