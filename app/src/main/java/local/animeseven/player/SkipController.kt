package local.animeseven.player

/** Pure-Kotlin port of the userscript's onTime logic (intro skip / resume / ED -> next episode). */
class SkipController(
    private var introStartSec: Double,
    private var introEndSec: Double,
    private var outroSkipSec: Double,
    private var resumePosSec: Double,
) {
    enum class SeekReason { Resume }

    sealed interface Action {
        data object None : Action
        data class SeekTo(val sec: Double, val reason: SeekReason) : Action
        /** OP reached: offer a button to skip to [toSec] (no automatic seek). */
        data class OfferSkipIntro(val toSec: Double) : Action

        /** ED threshold reached: the player counts down to the next episode (the user can keep watching). */
        data object OfferNext : Action

        /** Real end of the episode: automatic countdown to the next one. */
        data object NextEpisode : Action
    }

    private var resumed = false
    private var skipped = false
    private var nextFired = false
    private var edOffered = false
    private var lastPos = 0.0

    fun reset(introStartSec: Double, introEndSec: Double, outroSkipSec: Double, resumePosSec: Double) {
        this.introStartSec = introStartSec
        this.introEndSec = introEndSec
        this.outroSkipSec = outroSkipSec
        this.resumePosSec = resumePosSec
        resumed = false
        skipped = false
        nextFired = false
        edOffered = false
        lastPos = 0.0
    }

    fun onTick(posSec: Double, durSec: Double, playing: Boolean): Action {
        if (durSec <= 0.0 || durSec.isNaN() || durSec.isInfinite()) return Action.None

        if (!resumed) {
            resumed = true
            if (resumePosSec > introEndSec && resumePosSec < durSec - 30 && posSec < resumePosSec - 5) {
                skipped = true
                lastPos = resumePosSec
                return Action.SeekTo(resumePosSec, SeekReason.Resume)
            }
        }

        var result: Action = Action.None
        if (!skipped && introEndSec > 0 && posSec >= introStartSec && posSec < introEndSec - 1 &&
            durSec > introEndSec + 60
        ) {
            skipped = true
            result = Action.OfferSkipIntro(introEndSec)
        } else if (!skipped && posSec > introEndSec) {
            skipped = true
        }

        val thr = durSec - outroSkipSec
        if (!edOffered && !nextFired && outroSkipSec > 0 && durSec > outroSkipSec + introEndSec + 300 &&
            lastPos < thr && posSec >= thr && posSec - lastPos < 3 && playing
        ) {
            edOffered = true
            result = Action.OfferNext
        }
        lastPos = posSec
        return result
    }

    fun onEnded(): Action {
        if (nextFired) return Action.None
        nextFired = true
        return Action.NextEpisode
    }
}
