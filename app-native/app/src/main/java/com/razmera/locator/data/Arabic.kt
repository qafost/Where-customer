package com.razmera.locator.data

/**
 * Search folding for Arabic. The names are typed by hand, so the same name arrives with
 * or without tashkeel (fatha/damma/shadda...), with tatweel, or with a different hamza.
 * Both the stored name and what he types are folded the same way, so either spelling finds
 * the other — the tashkeel never hides a customer.
 */
object Arabic {
    private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    fun fold(text: String): String = text
        .replace(DIACRITICS, "")
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ٱ', 'ا')
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        // «ال» في أول الكلمة مش بتفرق: «الشيخ زايد» = «شيخ زايد».
        .replace(Regex("(^|\\s)ال"), "$1")
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase()

    /**
     * The same name with a final ى/ي written as ا, because «نورى» و«نوري» و«نورا» are the
     * same customer typed three ways. Only the last letter is touched, so «سيد» stays «سيد».
     */
    fun loose(text: String): String = fold(text).replace(Regex("ى$|ي$"), "ا")

    /** Counted noun for أسماء: 1 اسم واحد، 2 اسمين، 3-10 أسماء، 11+ اسم. */
    fun names(n: Int): String = when {
        n == 1 -> "اسم واحد"
        n == 2 -> "اسمين"
        n in 3..10 -> "$n أسماء"
        else -> "$n اسم"
    }

    // Folding runs several regex passes, so each distinct string is folded once and kept.
    private val foldedCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun foldCached(text: String): String = foldedCache[text] ?: fold(text).also { foldedCache[text] = it }

    fun looseCached(text: String): String = loose(foldCached(text))

    /** Every word of the query must be somewhere in the row (name, area, note, rack). */
    fun matchesAll(person: PersonName, foldedQuery: String): Boolean {
        if (foldedQuery.isEmpty()) return false
        val tokens = foldedQuery.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return tokens.all { matches(person, it) }
    }

    fun matches(person: PersonName, foldedNeedle: String): Boolean {
        if (foldedNeedle.isEmpty()) return false
        val looseNeedle = loose(foldedNeedle)
        val nameFolded = foldCached(person.name)
        if (nameFolded.contains(foldedNeedle)) return true
        if (loose(nameFolded).contains(looseNeedle)) return true
        person.note?.let {
            val noteFolded = foldCached(it)
            if (noteFolded.contains(foldedNeedle) || loose(noteFolded).contains(looseNeedle)) return true
        }
        if (person.phone.isNotEmpty() && person.phone.contains(foldedNeedle.replace(" ", ""))) return true
        if (person.area.isNotEmpty()) {
            val areaFolded = foldCached(person.area)
            if (areaFolded.contains(foldedNeedle) || loose(areaFolded).contains(looseNeedle)) return true
        }
        return person.container.toString() == foldedNeedle
    }
}
