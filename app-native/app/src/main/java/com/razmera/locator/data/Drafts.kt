package com.razmera.locator.data

/** One name read from speech or a photo, before he approves it. */
data class Draft(val name: String, val rack: Int, val area: String = "")

/**
 * Turns a spoken or photographed line into drafts. It never saves anything: the review screen
 * shows every row and he edits or deletes before anything is written.
 */
object Drafts {
    private val ARABIC_DIGITS = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    /** ٣ → 3, and the Persian forms too. */
    fun digits(text: String): String {
        val out = StringBuilder(text.length)
        text.forEach { ch ->
            val arabic = ARABIC_DIGITS.indexOf(ch)
            when {
                arabic >= 0 -> out.append(('0' + arabic))
                ch in '\u06F0'..'\u06F9' -> out.append(('0' + (ch - '\u06F0')))
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    fun parse(
        text: String,
        rackCount: Int,
        fallbackRack: Int,
        freeRacks: List<Int> = emptyList()
    ): List<Draft> {
        val cleaned = digits(text)
            .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        val segments = cleaned
            .split(Regex("[\\n,،;؛]+|\\s+و\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val used = HashSet<Int>()
        return segments.mapNotNull { segment ->
            val rackMatch = Regex("(?:راك|رف|كونتينر)\\s*(\\d{1,3})").find(segment)
            val bareNumber = Regex("(?:^|\\s)(\\d{1,3})(?:$|\\s)").find(segment)
            val number = rackMatch?.groupValues?.get(1)?.toIntOrNull()
                ?: bareNumber?.groupValues?.get(1)?.toIntOrNull()
            var name = segment
                .replace(Regex("(?:راك|رف|كونتينر)\\s*\\d{1,3}"), " ")
                .replace(Regex("\\d{1,3}"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trim('.', ':', '-', '،', ',')
            if (name.length < 3) return@mapNotNull null
            val area = Areas.suggest(name, null)
            val rack = when {
                number != null && number in 1..rackCount && !used.contains(number) -> number
                number != null && number in 1..rackCount -> number
                else -> freeRacks.firstOrNull { !used.contains(it) } ?: fallbackRack
            }
            used.add(rack)
            Draft(name = name, rack = rack, area = area.orEmpty())
        }
    }

    /** Plain Levenshtein distance over the folded strings. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /** The closest existing name when it is near enough to be the same woman. */
    fun similar(name: String, candidates: List<PersonName>): PersonName? {
        val target = Arabic.fold(name)
        if (target.length < 3) return null
        var best: PersonName? = null
        var bestScore = 0.0
        candidates.forEach { person ->
            val other = Arabic.fold(person.name)
            if (other.isEmpty()) return@forEach
            val distance = distance(target, other)
            val similarity = 1.0 - distance.toDouble() / maxOf(target.length, other.length)
            if ((distance <= 2 || similarity >= 0.85) && similarity > bestScore) {
                best = person
                bestScore = similarity
            }
        }
        return best
    }
}
