package gov.anzong.androidnga.ui.reader.body

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

private val DIRECT_VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "m3u8")
private val DURATION_QUERY_REGEX = Regex("(?:^|[?&])duration=(\\d+)(?:&|$)", RegexOption.IGNORE_CASE)
private val FILENAME_QUERY_REGEX = Regex("(?:^|[?&])filename=([^&#]+)", RegexOption.IGNORE_CASE)

/** Returns true when [url] points directly to a playable video stream/file rather than a web page. */
internal fun isPlayableDirectVideoUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
        return false
    }
    val pathExt = trimmed.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
    if (pathExt in DIRECT_VIDEO_EXTENSIONS) return true
    val filenameExt = FILENAME_QUERY_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        ?.substringAfterLast('.', "")?.lowercase()
    return filenameExt != null && filenameExt in DIRECT_VIDEO_EXTENSIONS
}

/** Parses optional `?duration=N` seconds hint embedded in NGA `[flash=audio]` URLs. */
internal fun parseDurationHintMs(url: String): Int {
    val seconds = DURATION_QUERY_REGEX.find(url)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return 0
    return (seconds.coerceIn(0, 86_400)) * 1000
}

internal fun formatMediaTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}

/** Coordinates single-active inline playback so starting one player pauses any previously playing one. */
internal object InlineMediaPlaybackCoordinator {
    private var activeId: Any? = null
    private var pauseActive: (() -> Unit)? = null

    @Synchronized
    fun claim(id: Any, onPause: () -> Unit) {
        if (activeId !== id) {
            val previousPause = pauseActive
            activeId = id
            pauseActive = onPause
            previousPause?.invoke()
        } else {
            pauseActive = onPause
        }
    }

    @Synchronized
    fun release(id: Any) {
        if (activeId === id) {
            activeId = null
            pauseActive = null
        }
    }
}

private enum class InlineMediaPhase { Idle, Preparing, Playing, Paused, Error }

@Composable
internal fun InlineAudioPlayer(
    url: String,
    title: String?,
    tokens: PostBodyTokens,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerId = remember { Any() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val initialDurationMs = remember(url) { parseDurationHintMs(url) }
    var phase by remember(url) { mutableStateOf(InlineMediaPhase.Idle) }
    var positionMs by remember(url) { mutableIntStateOf(0) }
    var durationMs by remember(url) { mutableIntStateOf(initialDurationMs) }
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember(url) { mutableStateOf(false) }

    fun releasePlayer() {
        InlineMediaPlaybackCoordinator.release(playerId)
        val existing = player
        player = null
        prepared = false
        runCatching { existing?.reset() }
        runCatching { existing?.release() }
    }

    fun pausePlayer() {
        val current = player ?: return
        if (prepared) {
            runCatching { if (current.isPlaying) current.pause() }
        }
        if (phase == InlineMediaPhase.Playing || phase == InlineMediaPhase.Preparing) {
            phase = if (prepared) InlineMediaPhase.Paused else InlineMediaPhase.Idle
        }
        InlineMediaPlaybackCoordinator.release(playerId)
    }

    fun startOrToggle() {
        when (phase) {
            InlineMediaPhase.Playing -> pausePlayer()
            InlineMediaPhase.Preparing -> {
                releasePlayer()
                phase = InlineMediaPhase.Idle
            }
            InlineMediaPhase.Paused -> {
                val current = player
                if (current != null && prepared) {
                    InlineMediaPlaybackCoordinator.claim(playerId, ::pausePlayer)
                    runCatching {
                        current.start()
                        phase = InlineMediaPhase.Playing
                    }.onFailure {
                        releasePlayer()
                        phase = InlineMediaPhase.Error
                    }
                } else {
                    phase = InlineMediaPhase.Idle
                    startOrToggle()
                }
            }
            InlineMediaPhase.Idle, InlineMediaPhase.Error -> {
                releasePlayer()
                positionMs = 0
                phase = InlineMediaPhase.Preparing
                InlineMediaPlaybackCoordinator.claim(playerId, ::pausePlayer)
                val mp = MediaPlayer()
                player = mp
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build(),
                )
                mp.setOnPreparedListener { ready ->
                    if (player !== ready) {
                        runCatching { ready.release() }
                        return@setOnPreparedListener
                    }
                    prepared = true
                    durationMs = runCatching { ready.duration }.getOrDefault(0).takeIf { it > 0 } ?: initialDurationMs
                    if (phase == InlineMediaPhase.Preparing) {
                        runCatching {
                            ready.start()
                            phase = InlineMediaPhase.Playing
                        }.onFailure {
                            releasePlayer()
                            phase = InlineMediaPhase.Error
                        }
                    }
                }
                mp.setOnCompletionListener { completed ->
                    if (player !== completed) return@setOnCompletionListener
                    positionMs = durationMs
                    phase = InlineMediaPhase.Paused
                    InlineMediaPlaybackCoordinator.release(playerId)
                }
                mp.setOnErrorListener { failed, _, _ ->
                    if (player === failed) {
                        releasePlayer()
                        phase = InlineMediaPhase.Error
                    }
                    true
                }
                runCatching {
                    mp.setDataSource(url)
                    mp.prepareAsync()
                }.onFailure {
                    releasePlayer()
                    phase = InlineMediaPhase.Error
                }
            }
        }
    }

    LaunchedEffect(phase, player) {
        while (phase == InlineMediaPhase.Playing) {
            val current = player ?: break
            if (prepared) {
                runCatching {
                    positionMs = current.currentPosition.coerceAtLeast(0)
                    val d = current.duration
                    if (d > 0) durationMs = d
                }
            }
            delay(250L)
        }
    }

    DisposableEffect(lifecycleOwner, url) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) pausePlayer()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releasePlayer()
        }
    }

    val shape = RoundedCornerShape(if (tokens.isClassic) 4.dp else tokens.cornerRadiusDp.dp)
    val bg = when {
        tokens.isMiuix -> tokens.miuixSurfaceAtDepth(0)
        tokens.isClassic -> tokens.classicButtonBackground
        else -> tokens.collapseBackground
    }
    val borderColor = if (tokens.isMiuix) null else if (tokens.isClassic) tokens.classicButtonBorderColor else tokens.collapseBorderColor
    val displayTitle = title?.takeIf { it.isNotBlank() } ?: "语音 / 音频"
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .let { if (borderColor != null) it.border(BorderStroke(1.dp, borderColor), shape) else it }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(tokens.accentColor)
                .clickable(onClick = ::startOrToggle),
            contentAlignment = Alignment.Center,
        ) {
            when (phase) {
                InlineMediaPhase.Preparing -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
                InlineMediaPhase.Playing -> PauseGlyph(Color.White, Modifier.size(16.dp))
                else -> PlayGlyph(Color.White, Modifier.size(16.dp))
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = if (phase == InlineMediaPhase.Error) "播放失败，点击重试" else displayTitle,
                    style = TextStyle(
                        color = if (phase == InlineMediaPhase.Error) tokens.errorColor else tokens.textColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = tokens.bodyFontFamily,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(6.dp))
                val timeText = if (durationMs > 0) {
                    "${formatMediaTime(positionMs)} / ${formatMediaTime(durationMs)}"
                } else {
                    formatMediaTime(positionMs)
                }
                BasicText(
                    text = timeText,
                    style = TextStyle(
                        color = tokens.secondaryTextColor,
                        fontSize = 11.sp,
                        fontFamily = tokens.bodyFontFamily,
                    ),
                    maxLines = 1,
                )
            }
            MediaSeekBar(
                progress = progress,
                activeColor = tokens.accentColor,
                trackColor = tokens.dividerColor,
                enabled = prepared && durationMs > 0,
                onSeekFraction = { frac ->
                    val target = (frac * durationMs).toInt().coerceIn(0, durationMs)
                    positionMs = target
                    if (prepared) runCatching { player?.seekTo(target) }
                },
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenExternal),
            contentAlignment = Alignment.Center,
        ) {
            ExternalLinkGlyph(tokens.secondaryTextColor, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun InlineVideoPlayer(
    url: String,
    title: String?,
    tokens: PostBodyTokens,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerId = remember { Any() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var activated by remember(url) { mutableStateOf(false) }
    var phase by remember(url) { mutableStateOf(InlineMediaPhase.Idle) }
    var buffering by remember(url) { mutableStateOf(false) }
    var muted by remember(url) { mutableStateOf(false) }
    var positionMs by remember(url) { mutableIntStateOf(0) }
    var durationMs by remember(url) { mutableIntStateOf(0) }
    var aspectRatio by remember(url) { mutableFloatStateOf(16f / 9f) }
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember(url) { mutableStateOf(false) }
    var pendingAutoPlay by remember(url) { mutableStateOf(false) }
    val surfaceHolder = remember(url) { arrayOfNulls<Surface>(1) }

    fun releasePlayer() {
        InlineMediaPlaybackCoordinator.release(playerId)
        val existing = player
        player = null
        prepared = false
        buffering = false
        pendingAutoPlay = false
        runCatching { existing?.setSurface(null) }
        runCatching { existing?.reset() }
        runCatching { existing?.release() }
    }

    fun pausePlayer() {
        pendingAutoPlay = false
        val current = player ?: return
        if (prepared) {
            runCatching { if (current.isPlaying) current.pause() }
        }
        if (phase == InlineMediaPhase.Playing) phase = InlineMediaPhase.Paused
        InlineMediaPlaybackCoordinator.release(playerId)
    }

    fun tryStartWhenReady() {
        val current = player ?: return
        if (!prepared || surfaceHolder[0] == null || !pendingAutoPlay) return
        pendingAutoPlay = false
        InlineMediaPlaybackCoordinator.claim(playerId, ::pausePlayer)
        runCatching {
            val vol = if (muted) 0f else 1f
            current.setVolume(vol, vol)
            current.start()
            phase = InlineMediaPhase.Playing
        }.onFailure {
            releasePlayer()
            phase = InlineMediaPhase.Error
        }
    }

    fun prepareAndPlay() {
        releasePlayer()
        activated = true
        positionMs = 0
        durationMs = 0
        phase = InlineMediaPhase.Preparing
        pendingAutoPlay = true
        InlineMediaPlaybackCoordinator.claim(playerId, ::pausePlayer)
        val mp = MediaPlayer()
        player = mp
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build(),
        )
        surfaceHolder[0]?.let { runCatching { mp.setSurface(it) } }
        mp.setOnVideoSizeChangedListener { _, w, h ->
            if (w > 0 && h > 0) {
                aspectRatio = (w.toFloat() / h.toFloat()).coerceIn(9f / 16f, 21f / 9f)
            }
        }
        mp.setOnInfoListener { _, what, _ ->
            when (what) {
                MediaPlayer.MEDIA_INFO_BUFFERING_START -> buffering = true
                MediaPlayer.MEDIA_INFO_BUFFERING_END, MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> buffering = false
            }
            false
        }
        mp.setOnPreparedListener { ready ->
            if (player !== ready) {
                runCatching { ready.release() }
                return@setOnPreparedListener
            }
            prepared = true
            buffering = false
            durationMs = runCatching { ready.duration }.getOrDefault(0).coerceAtLeast(0)
            tryStartWhenReady()
            if (phase == InlineMediaPhase.Preparing && !pendingAutoPlay && !runCatching { ready.isPlaying }.getOrDefault(false)) {
                phase = InlineMediaPhase.Paused
            }
        }
        mp.setOnCompletionListener { completed ->
            if (player !== completed) return@setOnCompletionListener
            positionMs = durationMs
            phase = InlineMediaPhase.Paused
            InlineMediaPlaybackCoordinator.release(playerId)
        }
        mp.setOnErrorListener { failed, _, _ ->
            if (player === failed) {
                releasePlayer()
                phase = InlineMediaPhase.Error
            }
            true
        }
        runCatching {
            mp.setDataSource(url)
            mp.prepareAsync()
        }.onFailure {
            releasePlayer()
            phase = InlineMediaPhase.Error
        }
    }

    fun togglePlayPause() {
        when (phase) {
            InlineMediaPhase.Playing -> pausePlayer()
            InlineMediaPhase.Paused -> {
                val current = player
                if (current != null && prepared) {
                    pendingAutoPlay = true
                    tryStartWhenReady()
                } else {
                    prepareAndPlay()
                }
            }
            InlineMediaPhase.Preparing -> pausePlayer()
            InlineMediaPhase.Idle, InlineMediaPhase.Error -> prepareAndPlay()
        }
    }

    LaunchedEffect(phase, player) {
        while (phase == InlineMediaPhase.Playing) {
            val current = player ?: break
            if (prepared) {
                runCatching {
                    positionMs = current.currentPosition.coerceAtLeast(0)
                    val d = current.duration
                    if (d > 0) durationMs = d
                }
            }
            delay(250L)
        }
    }

    DisposableEffect(lifecycleOwner, url) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) pausePlayer()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releasePlayer()
            surfaceHolder[0]?.release()
            surfaceHolder[0] = null
        }
    }

    val shape = RoundedCornerShape(if (tokens.isClassic) 4.dp else tokens.cornerRadiusDp.dp)
    val displayTitle = title?.takeIf { it.isNotBlank() } ?: "视频"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF141416)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .heightIn(max = 320.dp)
                .clickable(onClick = ::togglePlayPause),
            contentAlignment = Alignment.Center,
        ) {
            if (activated) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                    val surface = Surface(st)
                                    surfaceHolder[0]?.release()
                                    surfaceHolder[0] = surface
                                    runCatching { player?.setSurface(surface) }
                                    tryStartWhenReady()
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    runCatching { player?.setSurface(null) }
                                    surfaceHolder[0]?.release()
                                    surfaceHolder[0] = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (phase == InlineMediaPhase.Preparing || buffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(34.dp),
                    color = Color.White,
                    strokeWidth = 3.dp,
                )
            } else if (phase != InlineMediaPhase.Playing) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayGlyph(Color.White, Modifier.size(24.dp))
                    }
                    BasicText(
                        text = if (phase == InlineMediaPhase.Error) "视频加载失败，点击重试" else displayTitle,
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            fontFamily = tokens.bodyFontFamily,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(onClick = onOpenExternal),
                contentAlignment = Alignment.Center,
            ) {
                ExternalLinkGlyph(Color.White, Modifier.size(14.dp))
            }
        }

        if (activated) {
            val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E1E22))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = ::togglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    if (phase == InlineMediaPhase.Playing) {
                        PauseGlyph(Color.White, Modifier.size(14.dp))
                    } else {
                        PlayGlyph(Color.White, Modifier.size(14.dp))
                    }
                }
                BasicText(
                    text = formatMediaTime(positionMs),
                    style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp),
                )
                MediaSeekBar(
                    progress = progress,
                    activeColor = tokens.accentColor,
                    trackColor = Color.White.copy(alpha = 0.28f),
                    enabled = prepared && durationMs > 0,
                    onSeekFraction = { frac ->
                        val target = (frac * durationMs).toInt().coerceIn(0, durationMs)
                        positionMs = target
                        if (prepared) runCatching { player?.seekTo(target) }
                    },
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = formatMediaTime(durationMs),
                    style = TextStyle(color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp),
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable {
                            muted = !muted
                            val vol = if (muted) 0f else 1f
                            runCatching { player?.setVolume(vol, vol) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    VolumeGlyph(muted = muted, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

@Composable
private fun MediaSeekBar(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    enabled: Boolean,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(onSeekFraction) {
                            detectTapGestures { offset -> onSeekFraction((offset.x / widthPx).coerceIn(0f, 1f)) }
                        }
                        .pointerInput(onSeekFraction) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                onSeekFraction((change.position.x / widthPx).coerceIn(0f, 1f))
                            }
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val trackH = 3.dp.toPx()
            val y = (size.height - trackH) / 2f
            val r = CornerRadius(trackH / 2f, trackH / 2f)
            drawRoundRect(trackColor, Offset(0f, y), Size(size.width, trackH), r)
            val fillW = (size.width * clamped).coerceIn(0f, size.width)
            if (fillW > 0f) {
                drawRoundRect(activeColor, Offset(0f, y), Size(fillW, trackH), r)
            }
            if (enabled) {
                drawCircle(activeColor, radius = 5.dp.toPx(), center = Offset(fillW, size.height / 2f))
            }
        }
    }
}

@Composable
private fun PlayGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.24f, size.height * 0.14f)
            lineTo(size.width * 0.88f, size.height * 0.5f)
            lineTo(size.width * 0.24f, size.height * 0.86f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun PauseGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val barW = size.width * 0.24f
        val barH = size.height * 0.72f
        val top = size.height * 0.14f
        val radius = CornerRadius(barW / 3f, barW / 3f)
        drawRoundRect(color, Offset(size.width * 0.18f, top), Size(barW, barH), radius)
        drawRoundRect(color, Offset(size.width * 0.58f, top), Size(barW, barH), radius)
    }
}

@Composable
private fun ExternalLinkGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        val p = size.width * 0.16f
        val far = size.width - p
        drawLine(color, Offset(size.width * 0.45f, size.height * 0.55f), Offset(far, p), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.56f, p), Offset(far, p), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(far, p), Offset(far, size.height * 0.44f), stroke.width, StrokeCap.Round)
        val boxPath = Path().apply {
            moveTo(size.width * 0.42f, size.height * 0.22f)
            lineTo(p, size.height * 0.22f)
            lineTo(p, far)
            lineTo(size.width * 0.78f, far)
            lineTo(size.width * 0.78f, size.height * 0.58f)
        }
        drawPath(boxPath, color, style = stroke)
    }
}

@Composable
private fun VolumeGlyph(muted: Boolean, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val speaker = Path().apply {
            moveTo(size.width * 0.12f, size.height * 0.36f)
            lineTo(size.width * 0.34f, size.height * 0.36f)
            lineTo(size.width * 0.56f, size.height * 0.16f)
            lineTo(size.width * 0.56f, size.height * 0.84f)
            lineTo(size.width * 0.34f, size.height * 0.64f)
            lineTo(size.width * 0.12f, size.height * 0.64f)
            close()
        }
        drawPath(speaker, color)
        val strokeW = 1.5.dp.toPx()
        if (muted) {
            drawLine(color, Offset(size.width * 0.68f, size.height * 0.32f), Offset(size.width * 0.92f, size.height * 0.68f), strokeW, StrokeCap.Round)
            drawLine(color, Offset(size.width * 0.92f, size.height * 0.32f), Offset(size.width * 0.68f, size.height * 0.68f), strokeW, StrokeCap.Round)
        } else {
            drawArc(
                color = color,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(size.width * 0.48f, size.height * 0.28f),
                size = Size(size.width * 0.36f, size.height * 0.44f),
                style = Stroke(strokeW, cap = StrokeCap.Round),
            )
        }
    }
}
