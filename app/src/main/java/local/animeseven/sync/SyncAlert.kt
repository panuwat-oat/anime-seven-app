package local.animeseven.sync

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import local.animeseven.sync.firebase.FirebaseSync
import local.animeseven.sync.firebase.RELOGIN_MESSAGE
import local.animeseven.ui.theme.Motion
import local.animeseven.ui.theme.err
import local.animeseven.ui.theme.ok
import local.animeseven.ui.theme.rememberReducedMotion
import local.animeseven.ui.theme.surface2
import local.animeseven.ui.theme.surface3
import local.animeseven.ui.theme.text
import local.animeseven.ui.theme.text2

/** Why sync does not work, in the user's words. [reconnect] = trying again cannot help, a new token can. */
data class SyncCause(val short: String, val hint: String, val reconnect: Boolean = false)

fun syncCauseOf(message: String): SyncCause {
    val code = Regex("^GitHub (?:raw )?([0-9]{3})").find(message)?.groupValues?.get(1)
    return when {
        code == "401" || message == "No GitHub token" -> SyncCause("token หมดอายุหรือใช้ไม่ได้", "ใส่ใหม่ในตั้งค่า", reconnect = true)
        code == "404" -> SyncCause("ไม่เจอที่เก็บประวัติบน GitHub", "เชื่อมใหม่ในตั้งค่า", reconnect = true)
        code != null -> SyncCause("GitHub ไม่ตอบ ($code)", "จะลองใหม่เอง")
        message == RELOGIN_MESSAGE -> SyncCause("ต้องล็อกอิน Google ใหม่", "สิทธิ์ถูกเพิกถอน", reconnect = true)
        message == GistSync.NO_NETWORK || message == FirebaseSync.NO_NETWORK -> SyncCause(message, "ประวัติยังอยู่ในเครื่อง")
        else -> SyncCause("ซิงก์ผิดพลาด", "จะลองใหม่เอง")
    }
}

sealed interface SyncHealth {
    /** [recovered] = a sync went through after a problem. */
    data class Good(val recovered: Boolean = false) : SyncHealth
    data class Bad(val cause: SyncCause, val sinceMs: Long) : SyncHealth
}

/** The problem stays while a retry runs ([SyncState.Syncing]) and ends with a sync that really happened after it began. */
fun nextHealth(prev: SyncHealth, state: SyncState, now: Long): SyncHealth = when (state) {
    is SyncState.Syncing -> prev
    is SyncState.Off -> SyncHealth.Good()
    is SyncState.Idle -> SyncHealth.Good(recovered = prev is SyncHealth.Bad && state.lastSyncMs >= prev.sinceMs)
    is SyncState.Error -> SyncHealth.Bad(syncCauseOf(state.message), (prev as? SyncHealth.Bad)?.sinceMs ?: now)
}

/** "Sync does not work" for the whole app: a bar on every page, a pill over the video. */
class SyncAlert(private val gist: HistorySync, private val scope: CoroutineScope, tv: Boolean) {
    private val _health = MutableStateFlow<SyncHealth>(SyncHealth.Good())
    val health: StateFlow<SyncHealth> = _health.asStateFlow()

    private val _dismissed = MutableStateFlow(false)
    val dismissed: StateFlow<Boolean> = _dismissed.asStateFlow()
    private var remind: Job? = null

    /** Something at the bottom of the page must not be covered (the download selection tray). */
    val covered = MutableStateFlow(false)

    /** The bar's "ตั้งค่า" button: the main screen goes to the settings tab, which opens the connect sheet. */
    val connectRequested = MutableStateFlow(false)

    /** What the bar says, null = hidden. A TV has the pill instead (nothing the remote could land on). */
    val bar: StateFlow<SyncCause?> = combine(_health, _dismissed, covered) { h, d, c ->
        (h as? SyncHealth.Bad)?.cause?.takeIf { !d && !c && !tv }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val syncing: StateFlow<SyncState> = gist.state

    init {
        scope.launch {
            gist.state.collect { s ->
                _health.value = nextHealth(_health.value, s, System.currentTimeMillis())
                if (_health.value is SyncHealth.Good) {
                    remind?.cancel()
                    _dismissed.value = false
                }
            }
        }
    }

    /** Closed by the user: says so again when sync still does not work after [REMIND_MS]. */
    fun dismiss() {
        _dismissed.value = true
        remind?.cancel()
        remind = scope.launch {
            delay(REMIND_MS)
            _dismissed.value = false
        }
    }

    fun retry() {
        scope.launch { runCatching { gist.syncNow() } }
    }

    private companion object {
        const val REMIND_MS = 5 * 60_000L
    }
}

/** The bar above the tab bar, on every page of the app. */
@Composable
fun SyncAlertBar(alert: SyncAlert, modifier: Modifier = Modifier) {
    val cause by alert.bar.collectAsState()
    val syncing = alert.syncing.collectAsState().value is SyncState.Syncing
    val reduced = rememberReducedMotion()
    val slide = with(LocalDensity.current) { 16.dp.roundToPx() }
    val shown = remember { mutableStateOf<SyncCause?>(null) } // stays drawn while it fades out
    cause?.let { shown.value = it }
    AnimatedVisibility(
        cause != null, modifier,
        enter = fadeIn(tween(Motion.Medium, easing = Motion.Enter)) + slideInVertically(tween(Motion.Medium, easing = Motion.Enter)) { if (reduced) 0 else slide },
        exit = fadeOut(tween(Motion.Fast, easing = Motion.Exit)) + slideOutVertically(tween(Motion.Fast, easing = Motion.Exit)) { if (reduced) 0 else slide },
    ) {
        val c = shown.value ?: return@AnimatedVisibility
        Row(
            Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface2.copy(alpha = 0.97f))
                .border(1.dp, err.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                .semantics { liveRegion = LiveRegionMode.Assertive }
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.CloudOff, null, Modifier.size(20.dp), tint = err)
            Column(Modifier.weight(1f)) {
                Text("ซิงก์ไม่ได้", color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text("${c.short} · ${c.hint}", color = text2, fontSize = 12.sp, lineHeight = 16.sp)
            }
            ActionButton(c, syncing, onRetry = alert::retry, onConnect = { alert.connectRequested.value = true })
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = alert::dismiss),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, "ปิด", Modifier.size(18.dp), tint = text) }
        }
    }
}

enum class SyncPillMode { Hidden, Full, Dot, Back }

/** Full for 8 s, then a red cloud until sync works again, then "ซิงก์ได้แล้ว" for 3 s. */
@Composable
fun rememberSyncPillMode(alert: SyncAlert): MutableState<SyncPillMode> {
    val health by alert.health.collectAsState()
    val mode = remember { mutableStateOf(SyncPillMode.Hidden) }
    LaunchedEffect(health is SyncHealth.Bad) {
        val h = health
        mode.value = when {
            h is SyncHealth.Bad -> if (alert.dismissed.value) SyncPillMode.Dot else SyncPillMode.Full
            mode.value != SyncPillMode.Hidden && (h as SyncHealth.Good).recovered -> SyncPillMode.Back
            else -> SyncPillMode.Hidden
        }
    }
    LaunchedEffect(mode.value) {
        if (mode.value == SyncPillMode.Full) {
            delay(8000)
            mode.value = SyncPillMode.Dot
        } else if (mode.value == SyncPillMode.Back) {
            delay(3000)
            mode.value = SyncPillMode.Hidden
        }
    }
    return mode
}

/** Over the video (and everywhere on a TV, with [interactive] off: the app retries by itself). [small] = no room for the text now. */
@Composable
fun SyncPill(
    alert: SyncAlert,
    mode: MutableState<SyncPillMode>,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    small: Boolean = false,
    onConnect: () -> Unit = {},
) {
    val health by alert.health.collectAsState()
    val syncing = alert.syncing.collectAsState().value is SyncState.Syncing
    val last = remember { mutableStateOf<SyncCause?>(null) }
    (health as? SyncHealth.Bad)?.let { last.value = it.cause }
    val m = mode.value
    if (m == SyncPillMode.Hidden) return
    val back = m == SyncPillMode.Back
    val icon = if (back) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff
    val tint = if (back) ok else err
    if (m == SyncPillMode.Dot || small) {
        Box(
            modifier.size(48.dp).clip(CircleShape).then(if (interactive) Modifier.clickable(role = Role.Button) { mode.value = SyncPillMode.Full } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(PillBg.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
                Icon(icon, if (back) "ซิงก์ได้แล้ว" else "ซิงก์ไม่ได้", Modifier.size(18.dp), tint = tint)
            }
        }
        return
    }
    val cause = last.value
    val button = interactive && !back && cause != null
    Row(
        modifier.clip(RoundedCornerShape(24.dp)).background(PillBg.copy(alpha = 0.9f))
            .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp).padding(start = 16.dp, end = if (button) 6.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
        if (back) {
            Text("ซิงก์ได้แล้ว", color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text("ซิงก์ไม่ได้", color = text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("· ${cause?.short.orEmpty()}", color = text, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (button) ActionButton(cause!!, syncing, onRetry = alert::retry, onConnect = onConnect)
        }
    }
}

/** 36 dp button inside a 48 dp touch box. */
@Composable
private fun ActionButton(cause: SyncCause, syncing: Boolean, onRetry: () -> Unit, onConnect: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .clickable(enabled = !syncing, role = Role.Button, onClick = if (cause.reconnect) onConnect else onRetry),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (syncing) "กำลังลอง…" else if (cause.reconnect) "ตั้งค่า" else "ลองใหม่",
            color = if (syncing) text2 else text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(surface3).padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

private val PillBg = Color(0xFF0C0C0D)
