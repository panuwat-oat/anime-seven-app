package local.animeseven.download

/** Pure queue rules of manual downloads (no Android, unit tested). */
object ManualQueue {
    /** Whether a queued item may run now: any network if it is not metered, else only if mobile data is allowed. */
    fun eligible(st: EpStatus, metered: Boolean, prefMetered: Boolean): Boolean =
        !metered || st.allowMetered || prefMetered

    /** Queued manual items, oldest first. */
    fun queued(statuses: Map<String, EpStatus>): List<Pair<String, EpStatus>> =
        statuses.filter { (_, v) -> v.manual && v.state == EpState.Queued }
            .toList()
            .sortedBy { it.second.updatedMs }

    /** Key (`slug#ep`) of the next item to download, or null when nothing eligible is queued. */
    fun next(statuses: Map<String, EpStatus>, metered: Boolean, prefMetered: Boolean): String? =
        queued(statuses).firstOrNull { eligible(it.second, metered, prefMetered) }?.first

    /** True when the work needs any network (some queued item may use mobile data), false = Wi-Fi/unmetered only. */
    fun needsAnyNetwork(items: Collection<EpStatus>, prefMetered: Boolean): Boolean =
        prefMetered || items.any { it.allowMetered }
}
