package com.turbooptimizer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.turbooptimizer.editor.model.TextFont
import com.turbooptimizer.editor.model.TextOverlay
import com.turbooptimizer.ui.components.SectionCard
import com.turbooptimizer.ui.components.formatClock
import com.turbooptimizer.ui.theme.TurboColors
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * Interfaz de los textos sobre el vídeo: superposición en la vista previa, timeline de textos y editor
 * del texto seleccionado. Todo cambia el mismo modelo que se exporta, así que lo que se ve coincide con
 * el resultado (salvo el redondeo de tipografía entre Compose y Canvas).
 */

/** Opacidad con la que se ve un texto seleccionado fuera de su intervalo (para poder colocarlo). */
private const val INACTIVE_ALPHA = 0.35f
private const val NUDGE_MS = 100L
private const val SNAP_MS = 100L
private val LANE_HEIGHT = 32.dp
private val HANDLE_WIDTH = 10.dp
private val MIN_BAR_WIDTH = 14.dp

/** Fondo por defecto: negro al 70 %. */
private val DEFAULT_BACKGROUND = 0xB3000000.toInt()

private val TEXT_COLORS: List<Int> = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFEB3B.toInt(), 0xFFE53935.toInt(), 0xFF43A047.toInt(),
    0xFF00E5FF.toInt(), 0xFF1E88E5.toInt(), 0xFFFF9800.toInt(), 0xFFE040FB.toInt(),
)
private val BACKGROUND_COLORS: List<Int> = listOf(0x000000, 0xFFFFFF, 0xFFEB3B, 0xE53935, 0x1E88E5)

/**
 * Textos sobre la vista previa. Se dibujan los activos en el instante actual y el seleccionado aunque
 * no lo esté (atenuado). Arrastrar un texto cambia su posición; tocarlo lo selecciona.
 */
@Composable
internal fun TextOverlaysPreview(
    overlays: List<TextOverlay>,
    timelineMs: Long,
    selectedId: String?,
    vm: VideoEditorViewModel,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        if (size.width > 0 && size.height > 0) {
            overlays.forEach { overlay ->
                val active = overlay.isActiveAt(timelineMs)
                val selected = overlay.id == selectedId
                if (active || selected) {
                    key(overlay.id) {
                        DraggableText(
                            overlay = overlay,
                            active = active,
                            selected = selected,
                            boxSize = size,
                            onSelect = { vm.selectText(overlay.id) },
                            onMoved = { x, y -> vm.editText(overlay.id) { it.copy(centerX = x, centerY = y) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DraggableText(
    overlay: TextOverlay,
    active: Boolean,
    selected: Boolean,
    boxSize: IntSize,
    onSelect: () -> Unit,
    onMoved: (Float, Float) -> Unit,
) {
    val density = LocalDensity.current
    val latestOverlay by rememberUpdatedState(overlay)
    val latestSize by rememberUpdatedState(boxSize)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnMoved by rememberUpdatedState(onMoved)
    /** Centro normalizado mientras se arrastra; null cuando reposa en el valor del modelo. */
    var dragging by remember { mutableStateOf<Offset?>(null) }
    var measured by remember { mutableStateOf(IntSize.Zero) }

    val fontPx = overlay.sizeFraction * boxSize.height
    val padPx = fontPx * TextOverlay.PADDING_EM
    val cornerPx = fontPx * TextOverlay.CORNER_EM
    val center = dragging ?: Offset(overlay.centerX, overlay.centerY)
    // sp = px / (densidad · escala de fuente): el texto escala igual que el vídeo, no con la preferencia del sistema.
    val fontSize = (fontPx / density.density / density.fontScale).sp
    val maxTextWidth = with(density) { (boxSize.width * TextOverlay.MAX_LINE_WIDTH_RATIO - 2 * padPx).toDp() }
        .coerceAtLeast(1.dp)
    val padDp = with(density) { padPx.toDp() }
    val cornerDp = with(density) { cornerPx.toDp() }

    Box(
        Modifier
            .offset {
                IntOffset(
                    (center.x * boxSize.width - measured.width / 2f).roundToInt(),
                    (center.y * boxSize.height - measured.height / 2f).roundToInt(),
                )
            }
            .onSizeChanged { measured = it }
            .alpha(if (active) overlay.opacity else overlay.opacity * INACTIVE_ALPHA)
            .then(
                if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(cornerDp))
                else Modifier,
            )
            .pointerInput(overlay.id) { detectTapGestures(onTap = { latestOnSelect() }) }
            .pointerInput(overlay.id) {
                detectDragGestures(
                    onDragStart = { latestOnSelect() },
                    onDragEnd = {
                        dragging?.let { latestOnMoved(it.x, it.y) }
                        dragging = null
                    },
                    onDragCancel = { dragging = null },
                    onDrag = { change, amount ->
                        change.consume()
                        val from = dragging ?: Offset(latestOverlay.centerX, latestOverlay.centerY)
                        dragging = Offset(
                            x = (from.x + amount.x / latestSize.width).coerceIn(0f, 1f),
                            y = (from.y + amount.y / latestSize.height).coerceIn(0f, 1f),
                        )
                    },
                )
            },
    ) {
        Box(
            Modifier
                .then(
                    overlay.backgroundArgb?.let { Modifier.background(Color(it), RoundedCornerShape(cornerDp)) }
                        ?: Modifier,
                )
                .padding(padDp),
        ) {
            Text(
                text = overlay.text,
                modifier = Modifier.widthIn(max = maxTextWidth),
                style = TextStyle(
                    fontFamily = overlay.font.composeFamily(),
                    fontWeight = if (overlay.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (overlay.italic) FontStyle.Italic else FontStyle.Normal,
                    fontSize = fontSize,
                    textAlign = TextAlign.Center,
                    color = Color(overlay.colorArgb),
                ),
            )
        }
    }
}

/** Timeline de textos: una franja por texto sobre la duración del vídeo, con el cabezal. */
@Composable
internal fun TextTrackCard(
    overlays: List<TextOverlay>,
    selectedId: String?,
    totalMs: Long,
    playheadMs: Long,
    vm: VideoEditorViewModel,
) {
    var trackWidth by remember { mutableIntStateOf(0) }
    // La escala cubre el vídeo y también los textos que sobrepasen su final (p. ej. tras un recorte).
    val spanMs = max(totalMs, overlays.maxOfOrNull { it.endMs } ?: 0L).coerceAtLeast(1L)

    SectionCard(title = "Textos · ${overlays.size}", icon = Icons.Default.TextFields, accent = TurboColors.Pink) {
        Text(
            "Arrastra el centro de una barra para moverla en el tiempo y sus bordes para cambiar su duración. " +
                "Toca una barra para editarla.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.fillMaxWidth().onSizeChanged { trackWidth = it.width }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                overlays.forEach { overlay ->
                    key(overlay.id) {
                        TextLane(
                            overlay = overlay,
                            selected = overlay.id == selectedId,
                            spanMs = spanMs,
                            totalMs = totalMs,
                            trackWidth = trackWidth,
                            onSelect = { vm.selectText(overlay.id) },
                            onTiming = { start, end -> vm.setTextTiming(overlay.id, start, end) },
                        )
                    }
                }
            }
            if (trackWidth > 0) {
                val playheadPx = (playheadMs.toFloat() * trackWidth / spanMs).roundToInt().coerceIn(0, trackWidth)
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier
                            .offset { IntOffset(playheadPx - 1, 0) }
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(Color.White),
                    )
                }
            }
        }
    }
}

/** Parte de la barra que se arrastra: el cuerpo la desplaza, los bordes cambian el inicio o el fin. */
private enum class BarPart { MOVE, START, END }

@Composable
private fun TextLane(
    overlay: TextOverlay,
    selected: Boolean,
    spanMs: Long,
    totalMs: Long,
    trackWidth: Int,
    onSelect: () -> Unit,
    onTiming: (Long, Long) -> Unit,
) {
    val density = LocalDensity.current
    val latestOverlay by rememberUpdatedState(overlay)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnTiming by rememberUpdatedState(onTiming)
    /** Inicio y fin al empezar el arrastre, y el resultado en curso. */
    var origin by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var live by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var accumulatedPx by remember { mutableFloatStateOf(0f) }
    // Sin ancho medido aún no hay escala: no se dibuja (la guarda va después de los remember).
    if (trackWidth <= 0) return
    val pxPerMs = trackWidth / spanMs.toFloat()

    val shownStart = live?.first ?: overlay.startMs
    val shownEnd = live?.second ?: overlay.endMs
    val leftDp = with(density) { (shownStart * pxPerMs).toDp() }
    val widthDp = with(density) { ((shownEnd - shownStart) * pxPerMs).toDp() }

    fun dragModifier(part: BarPart): Modifier = Modifier.pointerInput(overlay.id, pxPerMs, totalMs) {
        detectHorizontalDragGestures(
            onDragStart = {
                origin = latestOverlay.startMs to latestOverlay.endMs
                accumulatedPx = 0f
                latestOnSelect()
            },
            onHorizontalDrag = { change, dx ->
                change.consume()
                accumulatedPx += dx
                origin?.let { base ->
                    live = proposeTiming(part, base, (accumulatedPx / pxPerMs).roundToLong(), totalMs)
                }
            },
            onDragEnd = {
                val result = live
                val base = origin
                live = null
                origin = null
                if (result != null && result != base) latestOnTiming(result.first, result.second)
            },
            onDragCancel = {
                live = null
                origin = null
            },
        )
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(LANE_HEIGHT)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            Modifier
                .offset(x = leftDp)
                .width(widthDp.coerceAtLeast(MIN_BAR_WIDTH))
                .fillMaxHeight()
                .padding(vertical = 3.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(TurboColors.Pink.copy(alpha = if (selected) 1f else 0.55f))
                .pointerInput(overlay.id) { detectTapGestures(onTap = { latestOnSelect() }) }
                .then(dragModifier(BarPart.MOVE)),
        ) {
            Text(
                text = overlay.text.ifBlank { "(vacío)" },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = HANDLE_WIDTH),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .offset(x = leftDp)
                .width(HANDLE_WIDTH)
                .fillMaxHeight()
                .then(dragModifier(BarPart.START)),
        ) { HandleMark(Modifier.align(Alignment.Center)) }
        Box(
            Modifier
                .offset(x = leftDp + widthDp - HANDLE_WIDTH)
                .width(HANDLE_WIDTH)
                .fillMaxHeight()
                .then(dragModifier(BarPart.END)),
        ) { HandleMark(Modifier.align(Alignment.Center)) }
    }
}

@Composable
private fun HandleMark(modifier: Modifier) {
    Box(modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.9f)))
}

/** Nuevo intervalo al arrastrar [part] [deltaMs] desde [origin], ajustado a la rejilla y a los límites del vídeo. */
private fun proposeTiming(part: BarPart, origin: Pair<Long, Long>, deltaMs: Long, totalMs: Long): Pair<Long, Long> {
    val (start, end) = origin
    val limit = max(totalMs, end)
    fun snap(ms: Long): Long = (ms.toFloat() / SNAP_MS).roundToLong() * SNAP_MS
    return when (part) {
        BarPart.MOVE -> {
            val duration = end - start
            val s = snap(start + deltaMs).coerceIn(0L, max(0L, limit - duration))
            s to s + duration
        }
        BarPart.START -> {
            val s = snap(start + deltaMs).coerceIn(0L, end - TextOverlay.MIN_DURATION_MS)
            s to end
        }
        BarPart.END -> {
            val e = snap(end + deltaMs).coerceIn(start + TextOverlay.MIN_DURATION_MS, max(limit, start + TextOverlay.MIN_DURATION_MS))
            start to e
        }
    }
}

/** Editor del texto seleccionado: contenido, estilo, fondo, opacidad y tiempos. */
@Composable
internal fun TextEditorCard(
    overlay: TextOverlay,
    playheadMs: Long,
    vm: VideoEditorViewModel,
) {
    val id = overlay.id
    // Valores locales mientras se arrastra o se teclea; se confirman al soltar (o en cada tecla, agrupado).
    var text by remember(id, overlay.text) { mutableStateOf(overlay.text) }
    var size by remember(id, overlay.sizeFraction) { mutableFloatStateOf(overlay.sizeFraction) }
    var opacity by remember(id, overlay.opacity) { mutableFloatStateOf(overlay.opacity) }
    var backgroundOpacity by remember(id, overlay.backgroundArgb) {
        mutableFloatStateOf(((overlay.backgroundArgb ?: DEFAULT_BACKGROUND) ushr 24) / 255f)
    }

    SectionCard(title = "Texto seleccionado", icon = Icons.Default.TextFields, accent = TurboColors.Pink) {
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                val clipped = value.take(TextOverlay.MAX_TEXT_LENGTH)
                text = clipped
                vm.editText(id, coalesceKey = "text:$id") { it.copy(text = clipped) }
            },
            label = { Text("Texto") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 4,
        )

        Text("Fuente", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextFont.entries.forEach { font ->
                FilterChip(
                    selected = overlay.font == font,
                    onClick = { vm.editText(id) { it.copy(font = font) } },
                    label = { Text(font.label) },
                )
            }
        }

        Text("Tamaño ${(size * 100).toInt()} % de la altura", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = size,
            onValueChange = { size = it },
            valueRange = TextOverlay.MIN_SIZE..TextOverlay.MAX_SIZE,
            onValueChangeFinished = { vm.editText(id) { it.copy(sizeFraction = size) } },
        )

        Text("Color", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TEXT_COLORS.forEach { color ->
                ColorSwatch(color, selected = overlay.colorArgb == color) {
                    vm.editText(id) { it.copy(colorArgb = color) }
                }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = overlay.bold,
                onClick = { vm.editText(id) { it.copy(bold = !it.bold) } },
                label = { Text("Negrita") },
            )
            FilterChip(
                selected = overlay.italic,
                onClick = { vm.editText(id) { it.copy(italic = !it.italic) } },
                label = { Text("Cursiva") },
            )
            FilterChip(
                selected = overlay.backgroundArgb != null,
                onClick = {
                    vm.editText(id) { it.copy(backgroundArgb = if (it.backgroundArgb == null) DEFAULT_BACKGROUND else null) }
                },
                label = { Text("Fondo") },
            )
        }

        overlay.backgroundArgb?.let { background ->
            Text("Color del fondo", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BACKGROUND_COLORS.forEach { rgb ->
                    ColorSwatch(
                        argb = rgb or 0xFF000000.toInt(),
                        selected = (background and RGB_MASK) == rgb,
                    ) {
                        vm.editText(id) { it.copy(backgroundArgb = withAlpha(rgb, alphaOf(it.backgroundArgb))) }
                    }
                }
            }
            Text("Opacidad del fondo ${(backgroundOpacity * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = backgroundOpacity,
                onValueChange = { backgroundOpacity = it },
                valueRange = 0f..1f,
                onValueChangeFinished = {
                    vm.editText(id) { it.copy(backgroundArgb = withAlpha(it.backgroundArgb ?: DEFAULT_BACKGROUND, backgroundOpacity)) }
                },
            )
        }

        Text("Opacidad del texto ${(opacity * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = opacity,
            onValueChange = { opacity = it },
            valueRange = 0f..1f,
            onValueChangeFinished = { vm.editText(id) { it.copy(opacity = opacity) } },
        )

        Text(
            "Aparece en ${formatClock(overlay.startMs)} · desaparece en ${formatClock(overlay.endMs)} · " +
                "dura ${formatClock(overlay.durationMs)}",
            style = MaterialTheme.typography.bodySmall,
        )
        TimingRow(
            label = "Inicio",
            valueMs = overlay.startMs,
            onNudge = { delta -> vm.setTextTiming(id, overlay.startMs + delta, overlay.endMs) },
            onUsePlayhead = { vm.setTextTiming(id, playheadMs, overlay.endMs) },
        )
        TimingRow(
            label = "Fin",
            valueMs = overlay.endMs,
            onNudge = { delta -> vm.setTextTiming(id, overlay.startMs, overlay.endMs + delta) },
            onUsePlayhead = { vm.setTextTiming(id, overlay.startMs, playheadMs) },
        )

        Text(
            "Posición: arrastra el texto sobre la vista previa.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { vm.removeText(id) },
            colors = ButtonDefaults.buttonColors(containerColor = TurboColors.Bad),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Delete, null)
            Text("Eliminar texto")
        }
    }
}

@Composable
private fun TimingRow(label: String, valueMs: Long, onNudge: (Long) -> Unit, onUsePlayhead: () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("$label ${formatClock(valueMs)}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        OutlinedButton(onClick = { onNudge(-NUDGE_MS) }) { Text("−0,1 s") }
        OutlinedButton(onClick = { onNudge(NUDGE_MS) }) { Text("+0,1 s") }
        OutlinedButton(onClick = onUsePlayhead) { Text("Usar cabezal") }
    }
}

@Composable
private fun ColorSwatch(argb: Int, selected: Boolean, onClick: () -> Unit) {
    val ring = if (selected) Color.White else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(argb))
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .clickable(onClick = onClick),
    )
}

private fun TextFont.composeFamily(): FontFamily = when (this) {
    TextFont.SANS -> FontFamily.SansSerif
    TextFont.SERIF -> FontFamily.Serif
    TextFont.MONO -> FontFamily.Monospace
    TextFont.CURSIVE -> FontFamily.Cursive
}

private const val RGB_MASK = 0x00FFFFFF

private fun alphaOf(argb: Int?): Float = ((argb ?: DEFAULT_BACKGROUND) ushr 24) / 255f

/** Color RGB con la transparencia [alpha] (0 = invisible, 1 = opaco) en el canal alfa. */
private fun withAlpha(rgb: Int, alpha: Float): Int =
    ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (rgb and RGB_MASK)
