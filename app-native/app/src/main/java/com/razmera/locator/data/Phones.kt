package com.razmera.locator.data

/** Egyptian mobile numbers, kept in one shape: 01xxxxxxxxx. */
object Phones {
    fun clean(raw: String): String {
        val digits = Drafts.digits(raw).filter { it.isDigit() }
        val local = when {
            digits.startsWith("0020") -> "0" + digits.removePrefix("0020")
            digits.startsWith("20") && digits.length >= 11 -> "0" + digits.removePrefix("20")
            else -> digits
        }
        return local.take(11)
    }

    fun valid(raw: String): Boolean {
        val clean = clean(raw)
        return clean.length == 11 && clean.startsWith("01")
    }

    /** +201xxxxxxxxx for wa.me. */
    fun international(raw: String): String {
        val clean = clean(raw)
        return if (clean.startsWith("0")) "+20" + clean.drop(1) else clean
    }

    fun whatsapp(raw: String): String = "https://wa.me/" + international(raw).removePrefix("+")
}
