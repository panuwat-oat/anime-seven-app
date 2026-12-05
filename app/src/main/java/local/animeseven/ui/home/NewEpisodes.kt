package local.animeseven.ui.home

import local.animeseven.sync.Record

/** Pure logic of the "new episode" badge / toast and of "ดูจบทั้งเรื่อง" (no Android, JVM-testable). */

/**
 * Per-device, never synced: [baseline] = latest episode the user has acknowledged (opened the series page, or it was the
 * latest when first seen), [latest] = latest episode of the last fetch, [toasted] = latest episode already announced.
 */
data class NewEpState(val baseline: Int, val latest: Int, val toasted: Int = 0)

/** Highest episode the user has reached: max of the watched list and the current episode. */
fun maxSeen(r: Record): Int = maxOf(r.ep, r.watched.maxOrNull() ?: 0)

/** The state after a fresh fetch: the first time there is no baseline, so it becomes [latest] (no badge on first run). */
fun afterFetch(prev: NewEpState?, latest: Int): NewEpState =
    NewEpState(baseline = prev?.baseline ?: latest, latest = latest, toasted = prev?.toasted ?: 0)

/** Opening the series page acknowledges everything fetched so far. */
fun acknowledged(prev: NewEpState?, latest: Int): NewEpState {
    val l = maxOf(latest, prev?.latest ?: 0)
    return NewEpState(baseline = l, latest = l, toasted = prev?.toasted ?: 0)
}

/** Last episode already accounted for: the acknowledged baseline or what the user watched, whichever is higher. */
fun accountedUpTo(r: Record, s: NewEpState): Int = maxOf(s.baseline, maxSeen(r))

/** Episodes that appeared after the baseline and were not watched; finished / deleted series and unchecked ones give 0. */
fun newCount(r: Record, s: NewEpState?): Int {
    if (s == null || r.finished || r.deleted) return 0
    return (s.latest - accountedUpTo(r, s)).coerceAtLeast(0)
}

/** Watching an episode beyond everything seen so far re-opens a series that was marked as finished. */
fun shouldClearFinished(r: Record?, startedEp: Int): Boolean = r != null && r.finished && startedEp > maxSeen(r)

/** One series with new episodes: [from]..[to] are the new ones. */
data class NewEpItem(val slug: String, val shortTitle: String, val source: String, val from: Int, val to: Int)

data class NewEpInput(val slug: String, val record: Record, val state: NewEpState?, val shortTitle: String, val source: String)

/** Series that have new episodes which were not announced yet (once per slug and latest episode). */
fun toastItems(inputs: List<NewEpInput>): List<NewEpItem> = inputs.mapNotNull { i ->
    val s = i.state ?: return@mapNotNull null
    if (newCount(i.record, s) <= 0 || s.latest <= s.toasted) return@mapNotNull null
    NewEpItem(i.slug, i.shortTitle, i.source, accountedUpTo(i.record, s) + 1, s.latest)
}

/** Text of the floating pill. [single] = one series (the button plays it), else the button opens the "ดูต่อ" filter. */
data class NewEpToast(val title: String, val line: String, val slugs: List<String>) {
    val single: Boolean get() = slugs.size == 1
}

fun toastOf(items: List<NewEpItem>): NewEpToast? = when {
    items.isEmpty() -> null
    items.size == 1 -> items[0].let {
        val range = if (it.from >= it.to) "ตอน ${it.to}" else "ตอน ${it.from}–${it.to}"
        NewEpToast("ตอนใหม่มาแล้ว: ${it.shortTitle}", "$range · ${it.source}", listOf(it.slug))
    }
    else -> NewEpToast("ตอนใหม่ ${items.size} เรื่อง", items.joinToString(", ") { it.shortTitle }, items.map { it.slug })
}

/** Status-line prefix of a card with new episodes ("ตอนใหม่ถึงตอน 232"), null when there are none. */
fun newEpPrefix(newCount: Int, latest: Int): String? = if (newCount > 0) "ตอนใหม่ถึงตอน $latest" else null
