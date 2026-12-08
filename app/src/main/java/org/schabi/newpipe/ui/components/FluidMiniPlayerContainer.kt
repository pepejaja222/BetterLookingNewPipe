package org.schabi.newpipe.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun FluidMiniPlayerContainer(
    isMinimized: Boolean,
    isFullscreen: Boolean,
    title: String,
    channel: String,
    isPlaying: Boolean,
    onMinimizedChange: (Boolean) -> Unit,
    onTogglePlay: () -> Unit,
    onClosePlayer: () -> Unit,
    videoSurface: @Composable (onDragDelta: (Float) -> Unit, onDragEnd: (Float) -> Unit) -> Unit,
    detailsContent: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // 0f = Expandido, 1f = Minimizado
    val progress = remember { Animatable(if (isMinimized) 1f else 0f) }

    LaunchedEffect(isMinimized) {
        progress.animateTo(
            targetValue = if (isMinimized) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val miniBarHeightDp = 66.dp
        val miniBarHeightPx = with(density) { miniBarHeightDp.toPx() }
        val bottomOffsetPx = with(density) { 80.dp.toPx() } // Espacio sobre la barra de navegación
        val maxTranslateY = (totalHeightPx - miniBarHeightPx - bottomOffsetPx).coerceAtLeast(1f)

        val p = progress.value.coerceIn(0f, 1f)
        val detailsAlpha = (1f - p * 3.5f).coerceIn(0f, 1f)
        val miniControlsAlpha = ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)

        val onDragDelta: (Float) -> Unit = { dy ->
            if (!isFullscreen) {
                val next = (progress.value + dy / maxTranslateY).coerceIn(0f, 1f)
                scope.launch { progress.snapTo(next) }
            }
        }
        val onDragEnd: (Float) -> Unit = { velocityY ->
            if (!isFullscreen) {
                val shouldMin = progress.value > 0.25f || velocityY > 700f
                onMinimizedChange(shouldMin)
                scope.launch {
                    progress.animateTo(
                        if (shouldMin) 1f else 0f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    )
                }
            }
        }

        // Capa de detalles (desaparece en GPU sin recomponer la lista durante el arrastre)
        if (detailsAlpha > 0.01f && !isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = p * maxTranslateY
                        alpha = detailsAlpha
                    }
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Hueco del vídeo expandido
                    Spacer(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    detailsContent()
                }
            }
        }

        // Capa única del reproductor (escala y traslada en GPU a 60/120 fps constantes)
        Surface(
            shape = RoundedCornerShape((16f * p).dp),
            tonalElevation = (6f * p).dp,
            shadowElevation = (8f * p).dp,
            color = if (p > 0.5f) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = (10f * p).dp)
                .graphicsLayer {
                    translationY = if (isFullscreen) 0f else p * maxTranslateY
                }
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Vídeo que se encoge con transform GPU sin destruir TextureView
                Box(
                    modifier = Modifier
                        .then(
                            if (isFullscreen) Modifier.fillMaxSize()
                            else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                        )
                        .graphicsLayer {
                            val targetScale = if (isFullscreen) 1f else (1f - 0.66f * p)
                            scaleX = targetScale
                            scaleY = targetScale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .clip(RoundedCornerShape((14f * p).dp))
                ) {
                    videoSurface(onDragDelta, onDragEnd)
                }

                // Controles del minirreproductor (tocar expande de nuevo)
                if (miniControlsAlpha > 0.05f && !isFullscreen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(miniBarHeightDp)
                            .graphicsLayer { alpha = miniControlsAlpha }
                            .clickable { onMinimizedChange(false) }
                            .padding(start = 128.dp, end = 4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(channel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = onTogglePlay) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                        }
                        IconButton(onClick = onClosePlayer) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar")
                        }
                    }
                }
            }
        }
    }
}
