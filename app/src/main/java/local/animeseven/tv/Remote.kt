package local.animeseven.tv

import android.view.KeyEvent
import local.animeseven.player.ui.PillAction

enum class RemoteAction { Toggle, SeekBack, SeekForward, OpenBar, OpenEpisodes, SkipIntro, PlayNext }

/**
 * What a remote key does while the video has the remote. Null = not ours: let the focused button have it.
 * [inBar] = the user moved into the control bar, where the arrows and OK belong to its buttons.
 */
fun remoteAction(key: Int, inBar: Boolean, upNext: Boolean, pill: PillAction?): RemoteAction? = when (key) {
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> RemoteAction.Toggle
    KeyEvent.KEYCODE_MEDIA_REWIND -> RemoteAction.SeekBack
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> RemoteAction.SeekForward
    else -> if (inBar) null else when (key) {
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
            upNext -> RemoteAction.PlayNext
            pill != null -> RemoteAction.SkipIntro
            else -> RemoteAction.Toggle
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> RemoteAction.SeekBack
        KeyEvent.KEYCODE_DPAD_RIGHT -> RemoteAction.SeekForward
        KeyEvent.KEYCODE_DPAD_UP -> RemoteAction.OpenBar
        KeyEvent.KEYCODE_DPAD_DOWN -> RemoteAction.OpenEpisodes
        else -> null
    }
}

enum class RemoteBack { CancelUpNext, KeepIntro, HideBar }

/** What Back does before it leaves the player; null = leave. */
fun remoteBack(barShown: Boolean, upNext: Boolean, pill: PillAction?): RemoteBack? = when {
    upNext -> RemoteBack.CancelUpNext
    pill == PillAction.KeepIntro -> RemoteBack.KeepIntro
    barShown -> RemoteBack.HideBar
    else -> null
}

/** Seconds one key event moves: a press = 10 s; held (about 20 repeats a second) = every other repeat, 30 s each after ~2 s. */
fun seekStep(repeat: Int): Int = when {
    repeat % 2 == 1 -> 0
    repeat < 40 -> 10
    else -> 30
}
