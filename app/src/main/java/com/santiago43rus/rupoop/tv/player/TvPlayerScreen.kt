package com.santiago43rus.rupoop.tv.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.santiago43rus.rupoop.data.Author
import com.santiago43rus.rupoop.data.SearchResult
import com.santiago43rus.rupoop.data.UserRegistry
import com.santiago43rus.rupoop.parser.AudioTrackSource
import com.santiago43rus.rupoop.parser.Episode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val SEEK_INPUT_DEBOUNCE_MS = 180L
private const val SEEK_PREVIEW_SYNC_TIMEOUT_MS = 3_000L
private const val SEEK_POSITION_TOLERANCE_MS = 1_500L
private const val EXIT_CONFIRMATION_WINDOW_MS = 2_000L

@OptIn(UnstableApi::class)
@Composable
fun TvPlayerScreen(
    currentVideo: SearchResult?,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    registry: UserRegistry,
    relatedVideos: List<SearchResult> = emptyList(),
    episodes: List<Episode> = emptyList(),
    currentEpisodeIndex: Int = 0,
    audioTracks: List<AudioTrackSource> = emptyList(),
    selectedAudioTrackId: String? = null,
    currentQuality: String = "Авто",
    seekStepDurationSeconds: Int = 10,
    onQualitySelected: (String) -> Unit = {},
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onClosePlayer: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onEpisodeSelect: (Int) -> Unit = {},
    onAudioTrackSelect: (AudioTrackSource) -> Unit = {},
    onLike: (SearchResult) -> Unit = {},
    onDislike: (SearchResult) -> Unit = {},
    onWatchLater: (SearchResult) -> Unit = {},
    onAddToPlaylist: (SearchResult) -> Unit = {},
    onAuthorClick: (Author) -> Unit = {},
    onToggleSubscription: (Author) -> Unit = {},
    onRelatedVideoClick: (SearchResult) -> Unit = {},
    onVideoMenuClick: (SearchResult) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var showControls by remember { mutableStateOf(true) }
    var showInfoPanel by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var autoHideJob by remember { mutableStateOf<Job?>(null) }
    var exitPromptJob by remember { mutableStateOf<Job?>(null) }
    var showExitPrompt by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    var currentPositionMs by remember { mutableLongStateOf(exoPlayer.currentPosition) }
    var durationMs by remember { mutableLongStateOf(exoPlayer.duration.coerceAtLeast(0L)) }

    val seekStepDurationMs = (seekStepDurationSeconds * 1000L).coerceAtLeast(5000L)

    var seekPreviewPositionMs by remember(currentVideo) { mutableStateOf<Long?>(null) }
    var pendingSeekJob by remember { mutableStateOf<Job?>(null) }

    fun seekBy(deltaMs: Long) {
        val basePositionMs = seekPreviewPositionMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val mediaDurationMs = exoPlayer.duration
        val targetPositionMs = if (mediaDurationMs > 0L) {
            (basePositionMs + deltaMs).coerceIn(0L, mediaDurationMs)
        } else {
            (basePositionMs + deltaMs).coerceAtLeast(0L)
        }
        seekPreviewPositionMs = targetPositionMs
        pendingSeekJob?.cancel()
        pendingSeekJob = coroutineScope.launch {
            delay(SEEK_INPUT_DEBOUNCE_MS)
            onSeekTo(targetPositionMs)
            repeat((SEEK_PREVIEW_SYNC_TIMEOUT_MS / 250L).toInt()) {
                delay(250)
                if (abs(exoPlayer.currentPosition - targetPositionMs) <= SEEK_POSITION_TOLERANCE_MS) {
                    seekPreviewPositionMs = null
                    return@launch
                }
            }
            seekPreviewPositionMs = null
        }
    }

    fun scheduleAutoHide() {
        autoHideJob?.cancel()
        if (isPlaying && !showInfoPanel && !showSettingsDialog) {
            autoHideJob = coroutineScope.launch {
                delay(4000)
                showControls = false
            }
        }
    }

    LaunchedEffect(currentVideo) {
        pendingSeekJob?.cancel()
        seekPreviewPositionMs = null
        showControls = true
        scheduleAutoHide()
    }

    LaunchedEffect(showControls, isPlaying, showInfoPanel, showSettingsDialog) {
        if (showControls) {
            currentPositionMs = exoPlayer.currentPosition
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (isPlaying && !showInfoPanel && !showSettingsDialog) {
                scheduleAutoHide()
                while (true) {
                    delay(500)
                    currentPositionMs = exoPlayer.currentPosition
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            } else {
                autoHideJob?.cancel()
            }
        }
    }

    // PlayerView is hosted in AndroidView; wait until the Compose focus target
    // is attached before requesting focus. This avoids losing the initial
    // D-pad focus on slower Android TV devices.
    LaunchedEffect(currentVideo) {
        delay(100)
        focusRequester.requestFocus()
    }

    BackHandler {
        if (showSettingsDialog) {
            showSettingsDialog = false
            showControls = true
            scheduleAutoHide()
        } else if (showInfoPanel) {
            showInfoPanel = false
            showControls = true
            scheduleAutoHide()
        } else if (showControls) {
            showControls = false
        } else if (showExitPrompt) {
            exitPromptJob?.cancel()
            showExitPrompt = false
            onClosePlayer()
        } else {
            showExitPrompt = true
            exitPromptJob?.cancel()
            exitPromptJob = coroutineScope.launch {
                delay(EXIT_CONFIRMATION_WINDOW_MS)
                showExitPrompt = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.MediaPlayPause -> {
                            onPlayPause()
                            showControls = true
                            scheduleAutoHide()
                            true
                        }
                        Key.MediaNext -> {
                            onPlayNext()
                            showControls = true
                            scheduleAutoHide()
                            true
                        }
                        Key.MediaPrevious -> {
                            onPlayPrevious()
                            showControls = true
                            scheduleAutoHide()
                            true
                        }
                        else -> {
                            // Если оверлей и панель скрыты: пульт управляет плеером
                            if (!showControls && !showInfoPanel && !showSettingsDialog) {
                                val repeatMultiplier = if (event.nativeKeyEvent.repeatCount > 2) 2 else 1
                                val effectiveStep = seekStepDurationMs * repeatMultiplier
                                when (event.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                                        exitPromptJob?.cancel()
                                        showExitPrompt = false
                                        onPlayPause()
                                        showControls = true
                                        scheduleAutoHide()
                                        true
                                    }
                                    Key.DirectionLeft, Key.MediaRewind -> {
                                        exitPromptJob?.cancel()
                                        showExitPrompt = false
                                        seekBy(-effectiveStep)
                                        showControls = true
                                        scheduleAutoHide()
                                        true
                                    }
                                    Key.DirectionRight, Key.MediaFastForward -> {
                                        exitPromptJob?.cancel()
                                        showExitPrompt = false
                                        seekBy(effectiveStep)
                                        showControls = true
                                        scheduleAutoHide()
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        showControls = true
                                        scheduleAutoHide()
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        showInfoPanel = true
                                        autoHideJob?.cancel()
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        }
                    }
                } else false
            }
    ) {
        // Видеоповерхность ExoPlayer
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    keepScreenOn = true
                }
            },
            update = { playerView ->
                if (playerView.player != exoPlayer) {
                    playerView.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (showExitPrompt) {
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 120.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.42f)
            ) {
                androidx.compose.material3.Text(
                    text = "Нажмите ещё раз, чтобы выйти",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 14.sp
                )
            }
        }

        // Анимация загрузки (крутящийся кружок) во время буферизации
        if (isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp),
                color = Color.Red,
                strokeWidth = 4.dp
            )
        }

        // Панель информации, прогресса и управления (сезоны, серии, звук, кнопки, настройки)
        if (showControls && !showInfoPanel && !showSettingsDialog) {
            TvPlayerOverlay(
                currentVideo = currentVideo,
                currentPositionMs = currentPositionMs,
                seekPreviewPositionMs = seekPreviewPositionMs,
                durationMs = durationMs,
                isPlaying = isPlaying,
                episodes = episodes,
                currentEpisodeIndex = currentEpisodeIndex,
                audioTracks = audioTracks,
                selectedAudioTrackId = selectedAudioTrackId,
                seekStepDurationMs = seekStepDurationMs,
                onPlayPause = onPlayPause,
                onSeekRelative = { deltaMs -> seekBy(deltaMs) },
                onPlayNext = onPlayNext,
                onPlayPrevious = onPlayPrevious,
                onEpisodeSelect = onEpisodeSelect,
                onAudioTrackSelect = onAudioTrackSelect,
                onOpenSettings = {
                    showSettingsDialog = true
                    autoHideJob?.cancel()
                },
                onCloseOverlay = {
                    showControls = false
                },
                onOpenInfoPanel = {
                    showControls = false
                    showInfoPanel = true
                    autoHideJob?.cancel()
                }
            )
        }

        // Диалог настроек качества и скорости видео
        if (showSettingsDialog) {
            TvVideoSettingsDialog(
                exoPlayer = exoPlayer,
                currentQuality = currentQuality,
                onQualitySelected = onQualitySelected,
                onDismiss = {
                    showSettingsDialog = false
                    showControls = true
                    scheduleAutoHide()
                }
            )
        }

        // Панель информации, действий (лайк/подписка/плейлист), серий, озвучек и рекомендаций «Далее»
        if (showInfoPanel) {
            TvVideoInfoPanel(
                currentVideo = currentVideo,
                registry = registry,
                relatedVideos = relatedVideos,
                episodes = episodes,
                currentEpisodeIndex = currentEpisodeIndex,
                audioTracks = audioTracks,
                selectedAudioTrackId = selectedAudioTrackId,
                onEpisodeSelect = onEpisodeSelect,
                onAudioTrackSelect = onAudioTrackSelect,
                onLike = onLike,
                onDislike = onDislike,
                onWatchLater = onWatchLater,
                onAddToPlaylist = onAddToPlaylist,
                onAuthorClick = { author ->
                    exoPlayer.pause()
                    onAuthorClick(author)
                },
                onToggleSubscription = onToggleSubscription,
                onRelatedVideoClick = onRelatedVideoClick,
                onVideoMenuClick = onVideoMenuClick,
                onClose = {
                    showInfoPanel = false
                    showControls = true
                    scheduleAutoHide()
                }
            )
        }
    }
}
