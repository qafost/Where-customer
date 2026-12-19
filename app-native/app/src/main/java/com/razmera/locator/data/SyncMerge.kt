package com.razmera.locator.data

/**
 * الدمج بين نسختين من نفس البيانات (تليفونين على نفس كود المتجر).
 *
 * القاعدة: لكل صف، الأحدث ([PersonName.updatedAt]) هو اللي بيكسب. فلو زبونة
 * اتعلمت «استلم» على تليفون، وبعدين اترجعت على تليفون تاني، اللي بعدها هو
 * اللي بيفضل — والاتنين بيوصلوا لنفس الحالة.
 *
 * ولو الاتنين بنفس الوقت، أو الاتنين جايين من نسخة قديمة معندهاش الحقل
 * (updatedAt = 0)، بنعمل اتحاد آمن: علامة «استلم» مبتتشالش، والتاريخ اللي
 * اتسجّل على أي تليفون بيفضل. كده جهاز بنسخة أقدم مستحيل يرجّع زبونة.
 */
object SyncMerge {

    fun identity(person: PersonName) = person.kind + "|" + person.name.trim() + "|" + person.container

    fun merge(local: List<PersonName>, remote: List<PersonName>): List<PersonName> {
        val out = ArrayList<PersonName>(local.size + remote.size)
        val seen = HashSet<String>(local.size * 2)
        local.forEach { mine ->
            val theirs = remote.firstOrNull { identity(it) == identity(mine) }
            out.add(
                when {
                    theirs == null -> mine
                    theirs.updatedAt > mine.updatedAt -> mine.copy(
                        done = theirs.done,
                        received = theirs.received,
                        status = theirs.status.ifEmpty { mine.status },
                        area = theirs.area.ifEmpty { mine.area },
                        phone = theirs.phone.ifEmpty { mine.phone },
                        addedAt = if (mine.addedAt > 0L) mine.addedAt else theirs.addedAt,
                        updatedAt = theirs.updatedAt
                    )
                    mine.updatedAt > theirs.updatedAt -> mine.copy(
                        addedAt = if (mine.addedAt > 0L) mine.addedAt else theirs.addedAt
                    )
                    else -> mine.copy(
                        addedAt = if (mine.addedAt > 0L) mine.addedAt else theirs.addedAt,
                        status = mine.status.ifEmpty { theirs.status },
                        area = mine.area.ifEmpty { theirs.area },
                        phone = mine.phone.ifEmpty { theirs.phone },
                        done = mine.done || theirs.done,
                        received = mine.received || theirs.received
                    )
                }
            )
            seen.add(identity(mine))
        }
        remote.forEach { if (identity(it) !in seen) out.add(it) }
        return out
    }
}
