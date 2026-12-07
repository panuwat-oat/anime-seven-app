package local.animeseven.tv

import android.view.KeyEvent
import local.animeseven.player.ui.PillAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteTest {
    private fun key(k: Int, inBar: Boolean = false, upNext: Boolean = false, pill: PillAction? = null) = remoteAction(k, inBar, upNext, pill)

    @Test fun okPlaysPausesUnlessSomethingIsOffered() {
        val ok = KeyEvent.KEYCODE_DPAD_CENTER
        assertEquals(RemoteAction.Toggle, key(ok))
        assertEquals(RemoteAction.SkipIntro, key(ok, pill = PillAction.KeepIntro))
        assertEquals(RemoteAction.SkipIntro, key(ok, pill = PillAction.SkipIntro))
        assertEquals(RemoteAction.PlayNext, key(ok, upNext = true))
    }

    @Test fun arrows() {
        assertEquals(RemoteAction.SeekBack, key(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(RemoteAction.SeekForward, key(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(RemoteAction.OpenBar, key(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(RemoteAction.OpenEpisodes, key(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test fun barButtonsGetTheirKeysButMediaKeysStillWork() {
        assertNull(key(KeyEvent.KEYCODE_DPAD_CENTER, inBar = true))
        assertNull(key(KeyEvent.KEYCODE_DPAD_LEFT, inBar = true))
        assertEquals(RemoteAction.Toggle, key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, inBar = true))
        assertNull(key(KeyEvent.KEYCODE_VOLUME_UP))
    }

    @Test fun backHidesBeforeLeaving() {
        assertEquals(RemoteBack.CancelUpNext, remoteBack(true, true, null))
        assertEquals(RemoteBack.KeepIntro, remoteBack(false, false, PillAction.KeepIntro))
        assertEquals(RemoteBack.HideBar, remoteBack(true, false, null))
        assertNull(remoteBack(false, false, PillAction.SkipIntro))
    }

    @Test fun holdSeeksFaster() {
        assertEquals(10, seekStep(0))
        assertEquals(0, seekStep(1))
        assertEquals(30, seekStep(40))
    }
}
