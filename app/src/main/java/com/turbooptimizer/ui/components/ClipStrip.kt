package com.turbooptimizer.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.turbooptimizer.editor.model.Clip

/** Pixeles por segundo de vídeo en la tira. Ajustar aquí cambia la escala de toda la línea de tiempo. */
private const val DP_PER_SECOND = 12f
private val MIN_CLIP_WIDTH: Dp = 88.dp
private const val THUMB_WIDTH_PX = 160
private const val THUMB_HEIGHT_PX = 90

/**
 * Tira horizontal de clips. El ancho de cada bloque es proporcional a su duración; la miniatura
 * la genera Coil (coil-video) a partir de un solo fotograma, sin cargar el vídeo.
 */
@Composable
fun ClipStrip(
    clips: List<Clip>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
            ClipBlock(
                index = index,
                clip = clip,
                selected = clip.id == selectedId,
                onClick = { onSelect(clip.id) },
            )
        }
    }
}

@Composable
private fun ClipBlock(index: Int, clip: Clip, selected: Boolean, onClick: () -> Unit) {
    val width = maxOf(MIN_CLIP_WIDTH, (clip.durationMs / 1000f * DP_PER_SECOND).dp)
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier
            .width(width)
            .height(72.dp)
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .background(Color.Black)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(Uri.parse(clip.source.uri))
                .videoFrameMillis(clip.inMs)
                // Miniatura pequeña: en gama baja un fotograma a resolución completa pesa demasiado.
                .size(THUMB_WIDTH_PX, THUMB_HEIGHT_PX)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = "${index + 1} · ${formatClock(clip.durationMs)}",
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Formato corto para la línea de tiempo: m:ss.d (décimas). */
fun formatClock(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val minutes = safe / 60_000
    val seconds = (safe % 60_000) / 1000
    val tenths = (safe % 1000) / 100
    return "%d:%02d.%d".format(minutes, seconds, tenths)
}
