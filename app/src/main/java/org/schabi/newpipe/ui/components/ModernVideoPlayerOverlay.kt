package org.schabi.newpipe.ui.components

import android.app.Activity
import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import org.schabi.newpipe.ui.data.AppPreferences
import java.util.Locale
import kotlin.math.abs

@Composable
fun rememberAutoRotateEnabled(): Boolean {
    val context = LocalContext.current
    fun readSetting(): Boolean = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
    }.getOrDefault(false)

    var autoRotate by remember { mutableStateOf(readSetting()) }

    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                autoRotate = readSetting()
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
            false,
            observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return autoRotate
}

@Composable
fun ModernVideoPlayerOverlay(
    player: ExoPlayer,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onMinimizeDragDelta: (Float) -> Unit,
    onMinimizeDragEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val autoRotateEnabled = rememberAutoRotateEnabled()
    val gesturesEnabled = AppPreferences.isPlayerGesturesEnabled(context)

    var controlsVisible by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Feedback doble toque ±10s
    var seekFeedbackSeconds by remember { mutableIntStateOf(0) }
    var seekFeedbackIsForward by remember { mutableStateOf(true) }

    // Feedback gestos verticales brillo / volumen
    var activeHudType by remember { mutableStateOf<String?>(null) } // "BRIGHTNESS" | "VOLUME"
    var activeHudPercent by remember { mutableFloatStateOf(0.5f) }
    var currentBrightness by remember { mutableFloatStateOf(-1f) }
    var currentVolumeFloat by remember { mutableFloatStateOf(0.5f) }

    // Polling ligero de posición
    LaunchedEffect(player) {
        while (true) {
            isPlaying = player.isPlaying
            if (!isScrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            durationMs = player.duration.coerceAtLeast(0L)
            delay(250L)
        }
    }

    // Auto-ocultar controles para no tapar la imagen al reproducir
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing) {
        if (controlsVisible && isPlaying && !isScrubbing) {
            delay(2_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFeedbackSeconds) {
        if (seekFeedbackSeconds != 0) {
            delay(750L)
            seekFeedbackSeconds = 0
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(player) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        val isRight = offset.x > size.width / 2f
                        val deltaMs = if (isRight) 10_000L else -10_000L
                        val target = (player.currentPosition + deltaMs).coerceIn(0L, player.duration.coerceAtLeast(0L))
                        player.seekTo(target)
                        positionMs = target
                        if (seekFeedbackIsForward == isRight) {
                            seekFeedbackSeconds += 10
                        } else {
                            seekFeedbackIsForward = isRight
                            seekFeedbackSeconds = 10
                        }
                    }
                )
            }
            .pointerInput(isFullscreen, gesturesEnabled) {
                var dragMode = 0 // 0=none, 1=brightness, 2=volume, 3=minimize
                var cumulativeVelocity = 0f

                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val isLeftEdge = startOffset.x < width * 0.30f
                        val isRightEdge = startOffset.x > width * 0.70f

                        dragMode = when {
                            gesturesEnabled && isLeftEdge -> {
                                if (currentBrightness < 0f) {
                                    val winB = activity?.window?.attributes?.screenBrightness ?: -1f
                                    currentBrightness = if (winB in 0f..1f) winB else {
                                        runCatching {
                                            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                                        }.getOrDefault(0.5f)
                                    }
                                }
                                activeHudType = "BRIGHTNESS"
                                activeHudPercent = currentBrightness
                                1
                            }
                            gesturesEnabled && isRightEdge -> {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                currentVolumeFloat = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                                activeHudType = "VOLUME"
                                activeHudPercent = currentVolumeFloat
                                2
                            }
                            !isFullscreen -> 3 // Centro (o cualquier sitio si gestos desactivados) -> minimizar
                            else -> 0
                        }
                        cumulativeVelocity = 0f
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        when (dragMode) {
                            1 -> {
                                currentBrightness = (currentBrightness - dragAmount / (height * 0.85f)).coerceIn(0.02f, 1f)
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = currentBrightness
                                    win.attributes = lp
                                }
                                activeHudPercent = currentBrightness
                            }
                            2 -> {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                currentVolumeFloat = (currentVolumeFloat - dragAmount / (height * 0.85f)).coerceIn(0f, 1f)
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (currentVolumeFloat * maxVol).toInt(),
                                    0
                                )
                                activeHudPercent = currentVolumeFloat
                            }
                            3 -> {
                                cumulativeVelocity = dragAmount * 25f
                                onMinimizeDragDelta(dragAmount)
                            }
                        }
                    },
                    onDragEnd = {
                        if (dragMode == 3) onMinimizeDragEnd(cumulativeVelocity)
                        activeHudType = null
                        dragMode = 0
                    },
                    onDragCancel = {
                        if (dragMode == 3) onMinimizeDragEnd(0f)
                        activeHudType = null
                        dragMode = 0
                    }
                )
            }
    ) {
        // Indicador flotante moderno de doble toque ±10s
        AnimatedVisibility(
            visible = seekFeedbackSeconds > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (seekFeedbackIsForward) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 32.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.62f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = if (seekFeedbackIsForward) Icons.Default.FastForward else Icons.Default.FastRewind,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${if (seekFeedbackIsForward) "+" else "-"}${seekFeedbackSeconds}s",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // HUD moderno de Brillo / Volumen
        AnimatedVisibility(
            visible = activeHudType != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = if (activeHudType == "BRIGHTNESS") Icons.Default.BrightnessHigh
                        else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    LinearProgressIndicator(
                        progress = { activeHudPercent.coerceIn(0f, 1f) },
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .width(120.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${(activeHudPercent * 100).toInt()}%",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Controles del reproductor (100% invisibles cuando controlsVisible == false)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Black.copy(alpha = 0.12f),
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            ) {
                // ARRIBA DERECHA: Botón de Pantalla Completa (intercambiado con Ajustes)
                // Solo se muestra si la rotación automática está DESACTIVADA
                if (!autoRotateEnabled) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.42f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(40.dp)
                    ) {
                        IconButton(onClick = onToggleFullscreen) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = "Pantalla completa",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // CENTRO: Un único botón redondeado y limpio de Play / Pause (sin botones ±10s ni minimizar)
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.50f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(62.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (player.isPlaying) player.pause() else player.play()
                            isPlaying = player.isPlaying
                        }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // ABAJO: Tiempo + barra de progreso fluida + Botón de Ajustes (donde antes iba pantalla completa)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val displayPos = if (isScrubbing) scrubPositionMs else positionMs
                        Text(
                            text = "${formatPlayerTime(displayPos)} / ${formatPlayerTime(durationMs)}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )

                        // ABAJO DERECHA: Botón de Ajustes (calidad/velocidad) con estilo redondeado
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.42f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Ajustes del vídeo",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
                    val sliderVal = (if (isScrubbing) scrubPositionMs else positionMs).toFloat().coerceIn(0f, safeDuration)

                    Slider(
                        value = sliderVal,
                        onValueChange = { newVal ->
                            isScrubbing = true
                            scrubPositionMs = newVal.toLong()
                        },
                        onValueChangeFinished = {
                            player.seekTo(scrubPositionMs)
                            positionMs = scrubPositionMs
                            isScrubbing = false
                        },
                        valueRange = 0f..safeDuration,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                        ),
                        modifier = Modifier.fillMaxWidth().height(26.dp)
                    )
                }
            }
        }
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
