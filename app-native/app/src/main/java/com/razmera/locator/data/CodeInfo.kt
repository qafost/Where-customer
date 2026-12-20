package com.razmera.locator.data

/** كود متجر وعدد الأسماء اللي جواه، من قراءة حية للسحابة. */
data class CodeInfo(
    val code: String,
    val names: Int = 0,
    val rev: Int = 0,
    val updatedAt: Long = 0L,
    val current: Boolean = false,
    /** فاضي لو القراءة نجحت. */
    val error: String = ""
)
