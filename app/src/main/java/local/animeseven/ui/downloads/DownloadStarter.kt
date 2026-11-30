package local.animeseven.ui.downloads

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import local.animeseven.container
import local.animeseven.data.Episode
import local.animeseven.download.DownloadBudget
import local.animeseven.download.Downloads
import local.animeseven.download.SeriesRef
import local.animeseven.ui.series.MeteredSheet

/**
 * Starts a manual download from anywhere outside the series page, the same way it does: asks for the
 * notification permission once and, on mobile data with the mobile switch off, shows the metered sheet first.
 * Returns the function to call; the sheet is drawn by this composable.
 */
@Composable
fun rememberDownloadStarter(): (SeriesRef, List<Episode>) -> Unit {
    val ctx = LocalContext.current
    val c = ctx.container
    val statuses by c.prefetchStatus.statuses.collectAsState()
    var pending by remember { mutableStateOf<Pair<SeriesRef, List<Episode>>?>(null) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun go(ref: SeriesRef, eps: List<Episode>, allowMetered: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && !c.prefs.notificationAsked &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            c.prefs.notificationAsked = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Downloads.enqueue(ctx, ref, eps, allowMetered)
    }

    pending?.let { (ref, eps) ->
        MeteredSheet(
            eps.size, DownloadBudget.estimate(eps.size, DownloadBudget.perEp(ref.slug, statuses)),
            onDismiss = { pending = null },
            onConfirm = { mobile -> pending = null; go(ref, eps, mobile) },
        )
    }
    return remember {
        { ref, eps ->
            if (Downloads.isMetered(ctx) && !c.prefs.downloadMetered.value) pending = ref to eps else go(ref, eps, false)
        }
    }
}
