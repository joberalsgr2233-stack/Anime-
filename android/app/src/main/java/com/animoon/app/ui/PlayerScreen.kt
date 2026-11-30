package com.animoon.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.animoon.app.R
import com.animoon.app.data.Downloads
import com.animoon.app.data.PlayResponse
import com.animoon.app.data.Prefs
import com.animoon.app.data.SourceItem
import com.animoon.app.data.ProgressStore
import com.animoon.app.data.Sync
import com.animoon.app.data.UiState
import kotlinx.coroutines.delay

private fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun fmt(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private fun initialSourceIndex(data: PlayResponse): Int {
    val offline = data.sources.indexOfFirst { it.quality == "Offline" }
    if (offline >= 0) return offline
    if (!Prefs.dataSaver) return 0
    fun q(s: SourceItem) = Regex("\\d+").find(s.quality)?.value?.toIntOrNull() ?: Int.MAX_VALUE
    return data.sources.indices.minByOrNull { q(data.sources[it]) } ?: 0
}

private fun subtitleMime(url: String): String {
    val u = url.substringBefore('?').lowercase()
    return when {
        u.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
        u.endsWith(".ass") || u.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_VTT
    }
}

@Composable
fun PlayerScreen(episodeId: Int, onBack: () -> Unit, onEpisode: (Int) -> Unit) {
    val vm: PlayerViewModel = viewModel(key = "player$episodeId", factory = viewModelFactory { initializer { PlayerViewModel(episodeId) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var landscape by remember { mutableStateOf(true) }

    // Immersive full-screen while the player is open; restore everything on exit.
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val window = activity?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            ctl?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(landscape) {
        context.findActivity()?.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    val data = (state as? UiState.Success<PlayResponse>)?.data
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            state is UiState.Loading -> CenterLoading()
            state is UiState.Error -> ErrorView(onRetry = vm::load)
            data != null && data.sources.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_sources), color = Color.White)
            }
            data != null -> PlayerContent(data, { landscape = !landscape }, onBack, onEpisode)
        }
        if (data == null || data.sources.isEmpty()) {
            IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerContent(
    data: PlayResponse,
    onToggleOrientation: () -> Unit,
    onBack: () -> Unit,
    onEpisode: (Int) -> Unit,
) {
    val context = LocalContext.current
    val ep = data.episode
    val isAr = LocalConfiguration.current.locales[0].language == "ar"
    val animeTitle = (if (isAr) ep.animeTitleAr ?: ep.animeTitleEn else ep.animeTitleEn ?: ep.animeTitleAr) ?: ""
    val title = "$animeTitle · ${stringResource(R.string.episode_n, ep.number)}"
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember { ExoPlayer.Builder(context).build() }
    val currentOnEpisode by rememberUpdatedState(onEpisode)

    val startIndex = remember { initialSourceIndex(data) }
    var sourceIndex by remember { mutableIntStateOf(startIndex) }
    var downloadStarted by remember { mutableStateOf(false) }
    var subLang by remember { mutableStateOf(data.subtitles.firstOrNull { it.lang == "ar" }?.lang) }
    var speed by remember { mutableFloatStateOf(1f) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var pinned by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    val tried = remember { mutableSetOf<Int>() }

    fun load(index: Int, startMs: Long) {
        val src = data.sources[index]
        val subs = data.subtitles.map { s ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.url))
                .setMimeType(subtitleMime(s.url))
                .setLanguage(s.lang)
                .setLabel(s.label ?: s.lang)
                .build()
        }
        val item = MediaItem.Builder()
            .setUri(src.url)
            .setMimeType(
                when (src.kind) {
                    "hls" -> MimeTypes.APPLICATION_M3U8
                    "dash" -> MimeTypes.APPLICATION_MPD
                    else -> MimeTypes.VIDEO_MP4
                }
            )
            .setSubtitleConfigurations(subs)
            .build()
        player.setMediaItem(item, startMs)
        player.prepare()
        player.playWhenReady = true
    }

    fun applySubtitle(lang: String?) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, lang == null)
            .apply { if (lang != null) setPreferredTextLanguage(lang) }
            .build()
    }

    fun saveProgress() {
        val d = player.duration
        val p = player.currentPosition
        if (d != C.TIME_UNSET && d > 0 && p > 5_000) ProgressStore.put(context, ep.id, p, d)
    }

    LaunchedEffect(Unit) {
        val start = maxOf(data.resumeSec * 1000L, ProgressStore.resumeMs(context, ep.id))
        applySubtitle(subLang)
        if (Prefs.dataSaver) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setMaxVideoSizeSd().build()
        }
        load(startIndex, start)
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) message = null
                if (playbackState == Player.STATE_ENDED) {
                    if (player.duration != C.TIME_UNSET) ProgressStore.put(context, ep.id, player.duration, player.duration)
                    Sync.pushAsync(context)
                    data.nextEpisodeId?.let { currentOnEpisode(it) }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                val pos = player.currentPosition
                tried.add(sourceIndex)
                val next = data.sources.indices.firstOrNull { it !in tried }
                if (next != null) {
                    sourceIndex = next
                    message = R.string.switching_source
                    load(next, pos)
                } else {
                    failed = true
                }
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            saveProgress()
            Sync.pushAsync(context)
            player.release()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) {
                player.pause()
                saveProgress()
                Sync.pushAsync(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(player) {
        var tick = 0
        while (true) {
            positionMs = player.currentPosition
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            if (++tick % 20 == 0 && player.isPlaying) saveProgress()
            delay(500)
        }
    }

    LaunchedEffect(controls, isPlaying, touch, pinned, seeking) {
        if (controls && isPlaying && !pinned && !seeking) {
            delay(3500)
            controls = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = false; this.player = player; keepScreenOn = true } },
            modifier = Modifier.fillMaxSize(),
        )

        // Tap = show/hide controls, double-tap left/right = seek 10s
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { o ->
                        val back = o.x < size.width / 2f
                        player.seekTo((player.currentPosition + if (back) -10_000L else 10_000L).coerceAtLeast(0L))
                        controls = true
                        touch++
                    },
                )
            }
        )

        message?.let {
            Text(
                stringResource(it),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xCC000000)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (failed) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.player_error), color = Color.White)
                Spacer(Modifier.height(10.dp))
                Button(onClick = {
                    failed = false
                    tried.clear()
                    sourceIndex = 0
                    load(0, positionMs)
                }) { Text(stringResource(R.string.retry)) }
            }
        } else if (buffering && !controls) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }

        AnimatedVisibility(visible = controls, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x80000000))) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
                    }
                    Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)); touch++ },
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Filled.Replay10, null, tint = Color.White, modifier = Modifier.size(36.dp)) }

                    IconButton(
                        onClick = { if (player.isPlaying) player.pause() else player.play(); touch++ },
                        modifier = Modifier.size(72.dp),
                    ) {
                        if (buffering) CircularProgressIndicator(color = Color.White)
                        else Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(56.dp))
                    }

                    IconButton(
                        onClick = { player.seekTo(player.currentPosition + 10_000L); touch++ },
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Filled.Forward10, null, tint = Color.White, modifier = Modifier.size(36.dp)) }
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val range = maxOf(durationMs, 1L).toFloat()
                        val shown = if (seeking) seekValue else positionMs.toFloat()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fmt(shown.toLong()), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = shown.coerceIn(0f, range),
                                onValueChange = { seeking = true; seekValue = it; touch++ },
                                onValueChangeFinished = { player.seekTo(seekValue.toLong()); seeking = false },
                                valueRange = 0f..range,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                colors = SliderDefaults.colors(thumbColor = Violet, activeTrackColor = Violet),
                            )
                            Text(fmt(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row {
                            if (data.subtitles.isNotEmpty()) {
                                PickerButton(
                                    label = stringResource(R.string.player_subtitles),
                                    icon = Icons.Filled.ClosedCaption,
                                    options = listOf("off" to stringResource(R.string.subs_off)) +
                                        data.subtitles.distinctBy { it.lang }.map { it.lang to (it.label ?: it.lang) },
                                    selected = subLang ?: "off",
                                    onExpanded = { pinned = it },
                                ) { key ->
                                    subLang = if (key == "off") null else key
                                    applySubtitle(subLang)
                                }
                            }
                            PickerButton(
                                label = "${if (speed == 1f) "1" else speed.toString()}x",
                                icon = Icons.Filled.Speed,
                                options = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map { it.toString() to "${if (it == 1f) "1" else it.toString()}x" },
                                selected = speed.toString(),
                                onExpanded = { pinned = it },
                            ) { key ->
                                speed = key.toFloat()
                                player.setPlaybackSpeed(speed)
                            }
                            if (data.sources.size > 1) {
                                PickerButton(
                                    label = data.sources[sourceIndex].quality,
                                    icon = Icons.Filled.HighQuality,
                                    options = data.sources.mapIndexed { i, s -> i.toString() to s.quality },
                                    selected = sourceIndex.toString(),
                                    onExpanded = { pinned = it },
                                ) { key ->
                                    val idx = key.toInt()
                                    if (idx != sourceIndex) {
                                        val pos = player.currentPosition
                                        tried.clear()
                                        failed = false
                                        sourceIndex = idx
                                        load(idx, pos)
                                    }
                                }
                            }
                        }
                        Row {
                            if (Downloads.canDownload(data) && !downloadStarted && Downloads.get(context, ep.id) == null) {
                                IconButton(onClick = {
                                    downloadStarted = true
                                    val ok = Downloads.start(context, data)
                                    Toast.makeText(context, if (ok) R.string.download_started else R.string.download_failed, Toast.LENGTH_SHORT).show()
                                }) {
                                    Icon(Icons.Filled.Download, stringResource(R.string.download_action), tint = Color.White)
                                }
                            }
                            data.nextEpisodeId?.let { next ->
                                IconButton(onClick = { currentOnEpisode(next) }) {
                                    Icon(Icons.Filled.SkipNext, stringResource(R.string.next_episode), tint = Color.White)
                                }
                            }
                            IconButton(onClick = onToggleOrientation) {
                                Icon(Icons.Filled.ScreenRotation, stringResource(R.string.rotate), tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerButton(
    label: String,
    icon: ImageVector,
    options: List<Pair<String, String>>,
    selected: String?,
    onExpanded: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true; onExpanded(true) },
            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
        ) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text(label)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false; onExpanded(false) }) {
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    leadingIcon = { if (key == selected) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; onExpanded(false); onSelect(key) },
                )
            }
        }
    }
}
