package local.animeseven.stats

import kotlin.math.roundToLong

/**
 * Turns the player's 500 ms ticks into `watch` events: wall-clock seconds actually spent playing (not paused,
 * buffering or in a YouTube ad). One event every [periodMs] of playback; [flush] writes the remainder (>= 1 s)
 * on pause, episode change, close and background; a rate change flushes first so each span has one rate.
 *
 * A tick only adds time when the previous tick was counting too, and never more than [maxGapMs] (a suspended
 * process must not look like minutes of playback).
 */
class WatchAccumulator(
    private val sink: (sec: Long, rate: Float) -> Unit,
    private val periodMs: Long = 60_000L,
    private val maxGapMs: Long = 2_000L,
) {
    private var accMs = 0L
    private var lastTickMs = 0L
    private var lastCounting = false
    private var rate = 1f

    fun tick(nowMs: Long, counting: Boolean, currentRate: Float) {
        if (currentRate != rate) {
            flush()
            rate = currentRate
        }
        if (counting && lastCounting) accMs += (nowMs - lastTickMs).coerceIn(0L, maxGapMs)
        lastTickMs = nowMs
        lastCounting = counting
        if (accMs >= periodMs) flush()
    }

    /** Emits the buffered time when it is at least one second; shorter leftovers stay for the next span. */
    fun flush() {
        if (accMs < 1000) return
        val sec = (accMs / 1000.0).roundToLong()
        accMs = 0
        sink(sec, rate)
    }

    /** New episode / player: forget the tick history (the buffer was flushed before). */
    fun resetTicks() {
        lastCounting = false
    }
}
