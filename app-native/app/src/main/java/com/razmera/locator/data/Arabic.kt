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

    fun matches(person: PersonName, foldedNeedle: String): Boolean {
        if (foldedNeedle.isEmpty()) return false
        val looseNeedle = loose(foldedNeedle)
        if (fold(person.name).contains(foldedNeedle)) return true
        if (loose(person.name).contains(looseNeedle)) return true
        person.note?.let {
            if (fold(it).contains(foldedNeedle) || loose(it).contains(looseNeedle)) return true
        }
        return person.container.toString() == foldedNeedle
    }
}
