package com.razmera.locator.data

/** What a sync would do, computed without touching anything. */
data class SyncPreview(
    val localTotal: Int,
    val remoteTotal: Int,
    val toAdd: Int,
    val toUpdate: Int,
    val toRemove: Int,
    val rev: Int,
    val remoteUpdatedAt: Long
) {
    val headline: String
        get() = when {
            toAdd == 0 && toUpdate == 0 && toRemove == 0 -> "الجهاز والسحابة متطابقين — مفيش أي تغيير"
            else -> "هيتضاف $toAdd · هيتحدّث $toUpdate · هيتشال $toRemove"
        }
}
