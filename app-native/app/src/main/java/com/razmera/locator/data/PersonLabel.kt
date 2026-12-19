package com.razmera.locator.data

/**
 * The one place the «الاسم — راك N» line is built, so the app and the floating bubble can never
 * show it differently.
 */
object PersonLabel {
    fun line(person: PersonName): String =
        if (person.container > 0) "${person.name} — راك ${person.container}"
        else "${person.name} — شحن ومرتجعات"
}
