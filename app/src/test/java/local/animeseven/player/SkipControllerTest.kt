package local.animeseven.player

import local.animeseven.player.SkipController.Action
import local.animeseven.player.SkipController.SeekReason
import org.junit.Assert.assertEquals
import org.junit.Test

class SkipControllerTest {
    private val dur = 1420.0

    private fun ctrl(resume: Double = 0.0) = SkipController(0.0, 140.0, 85.0, resume)

    @Test
    fun resumeOnce() {
        val c = ctrl(resume = 600.0)
        assertEquals(Action.SeekTo(600.0, SeekReason.Resume), c.onTick(1.0, dur, true))
        assertEquals(Action.None, c.onTick(1.5, dur, true))
    }

    @Test
    fun skipIntroOnce() {
        val c = ctrl()
        assertEquals(Action.OfferSkipIntro(140.0), c.onTick(2.0, dur, true))
        assertEquals(Action.None, c.onTick(2.5, dur, true))
        assertEquals(Action.None, c.onTick(140.5, dur, true))
        assertEquals(Action.None, c.onTick(3.0, dur, true))
    }

    @Test
    fun noSkipWhenStartedPastIntro() {
        val c = ctrl()
        assertEquals(Action.None, c.onTick(200.0, dur, true))
        assertEquals(Action.None, c.onTick(10.0, dur, true))
    }

    @Test
    fun resumeIgnoredWhenCloseToPosition() {
        val c = ctrl(resume = 600.0)
        assertEquals(Action.None, c.onTick(598.0, dur, true))
    }

    @Test
    fun edCrossingFiresOnce() {
        val c = ctrl()
        c.onTick(500.0, dur, true)
        assertEquals(Action.None, c.onTick(1334.0, dur, true))
        assertEquals(Action.OfferNext, c.onTick(1335.5, dur, true))
        assertEquals(Action.None, c.onTick(1336.5, dur, true))
        assertEquals(Action.NextEpisode, c.onEnded())
        assertEquals(Action.None, c.onEnded())
    }

    @Test
    fun seekingIntoEdDoesNotFire() {
        val c = ctrl()
        c.onTick(500.0, dur, true)
        assertEquals(Action.None, c.onTick(1380.0, dur, true))
        assertEquals(Action.None, c.onTick(1381.0, dur, true))
    }

    @Test
    fun pausedCrossingDoesNotFire() {
        val c = ctrl()
        c.onTick(1334.0, dur, true)
        assertEquals(Action.None, c.onTick(1336.0, dur, false))
    }

    @Test
    fun shortDurationDoesNotFire() {
        val c = ctrl()
        val d = 400.0
        c.onTick(200.0, d, true)
        assertEquals(Action.None, c.onTick(314.0, d, true))
        assertEquals(Action.None, c.onTick(316.0, d, true))
    }

    @Test
    fun onEndedFiresOnceAndResetClears() {
        val c = ctrl()
        assertEquals(Action.NextEpisode, c.onEnded())
        assertEquals(Action.None, c.onEnded())
        c.reset(0.0, 140.0, 85.0, 0.0)
        assertEquals(Action.NextEpisode, c.onEnded())
    }

    @Test
    fun midEpisodeOpSkippedOnlyWhenReached() {
        val c = SkipController(95.0, 184.0, 85.0, 0.0)
        assertEquals(Action.None, c.onTick(1.0, dur, true))
        assertEquals(Action.None, c.onTick(94.5, dur, true))
        assertEquals(Action.OfferSkipIntro(184.0), c.onTick(95.2, dur, true))
        assertEquals(Action.None, c.onTick(100.0, dur, true))
    }
}
