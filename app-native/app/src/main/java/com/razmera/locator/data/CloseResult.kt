package com.razmera.locator.data

/** نتيجة «تقفيل اليوم»: كام اتمسح، وكام بقى على السحابة بعدها، وهل اتأكدنا. */
data class CloseResult(
    val deleted: Int,
    val serverTotal: Int,
    val verified: Boolean,
    val note: String = ""
)
