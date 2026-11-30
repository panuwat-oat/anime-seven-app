package local.animeseven.download

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * Copy of Media3's `LeastRecentlyUsedCacheEvictor` that skips spans whose key is pinned
 * ([isPinned], see [PinStore]) when it has to free space. Manually downloaded episodes therefore
 * survive a full cache; if only pinned spans are left the cache simply stays over its limit.
 */
@UnstableApi
class PinnedLruEvictor(
    private val maxBytes: Long,
    private val isPinned: (String) -> Boolean,
) : CacheEvictor {
    private val leastRecentlyUsed = TreeSet<CacheSpan>(::compare)
    private var currentSize = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // Do nothing.
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evictCache(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            leastRecentlyUsed.add(span)
            currentSize += span.length
        }
        evictCache(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            leastRecentlyUsed.remove(span)
            currentSize -= span.length
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        while (true) {
            val victim = synchronized(this) {
                if (currentSize + requiredSpace <= maxBytes) null
                else leastRecentlyUsed.firstOrNull { !isPinned(it.key) }
            } ?: return
            cache.removeSpan(victim)
        }
    }

    private companion object {
        fun compare(lhs: CacheSpan, rhs: CacheSpan): Int {
            val delta = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
            if (delta == 0L) return lhs.compareTo(rhs)
            return if (lhs.lastTouchTimestamp < rhs.lastTouchTimestamp) -1 else 1
        }
    }
}
