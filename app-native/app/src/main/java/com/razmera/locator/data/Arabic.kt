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
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace(Regex("\\s+"), " ")
        .trim()
        .lowercase()

    fun matches(person: PersonName, foldedNeedle: String): Boolean {
        if (foldedNeedle.isEmpty()) return false
        if (fold(person.name).contains(foldedNeedle)) return true
        person.note?.let { if (fold(it).contains(foldedNeedle)) return true }
        return person.container.toString() == foldedNeedle
    }
}
