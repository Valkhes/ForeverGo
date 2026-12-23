package app.gamenative.wow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.wow.install.DownloadSpeed
import app.gamenative.wow.install.InstallProgress
import app.gamenative.wow.install.InstallUiState
import app.gamenative.wow.ui.theme.Fw

/** Download speed in bytes per second for a stream of [progress] updates, averaged over [windowMs]. */
@Composable
fun rememberDownloadSpeed(progress: InstallProgress?, windowMs: Long = 3_000): Long? {
    val speed = remember { DownloadSpeed(windowMs) }
    var bytesPerSecond by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(progress) {
        progress?.let { p -> speed.add(p.fetchedBytes, System.nanoTime() / 1_000_000)?.let { bytesPerSecond = it } }
    }
    return bytesPerSecond
}

/** A running download: what it is and how far, the bar, then size, speed and time left, and the file it is at. */
@Composable
fun DownloadReadout(title: String, progress: InstallProgress?, speed: Long?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fraction = progress?.fraction
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = Fw.RowTitle, modifier = Modifier.weight(1f))
            fraction?.let { Text("${(it * 100).toInt()}%", style = Fw.RowTitle.copy(color = Fw.Accent)) }
        }

        FwProgress(fraction)

        val size = progress?.takeIf { it.totalBytes > 0 }?.let { DownloadSpeed.summary(context, it, speed) } ?: stringResource(R.string.fw_reading_the_build_manifest)
        Text(size, style = Fw.Data)
        // Kept while no file is named, so the rows below don't jump.
        Text(progress?.stepText(context).orEmpty(), style = Fw.Data.copy(color = Fw.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A paused download: why, how far it got, and its bar. */
@Composable
fun DownloadPaused(state: InstallUiState.Paused, modifier: Modifier = Modifier) {
    val (_, progress, reason) = state
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(reason ?: stringResource(R.string.fw_download_paused_everything_downloaded_so_far_is), style = Fw.Secondary.copy(color = if (reason != null) Fw.Warn else Fw.Bone))

        progress?.let {
            FwProgress(it.fraction)
            if (it.totalBytes > 0) Text(it.sizeText(LocalContext.current), style = Fw.Data)
        }
    }
}
