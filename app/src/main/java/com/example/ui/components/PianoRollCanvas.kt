package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.GeneralMidiNames
import com.example.audio.MidiNote
import com.example.ui.theme.MidiChannelColors
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioViolet
import kotlin.math.max
import kotlin.math.min

/**
 * Real-time Piano Roll notation visualizer supporting both:
 * - Horizontal scrolling mode (left keyboard rail, notes scroll right -> left)
 * - Vertical falling-notes mode (bottom keyboard rail, notes fall top -> bottom)
 */
@Composable
fun PianoRollCanvas(
    notes: List<MidiNote>,
    positionSec: Double,
    durationSec: Double,
    currentBpm: Double,
    reffMarkerSec: Double,
    hiddenChannels: Set<Int>,
    windowSeconds: Double,
    onSeek: (Double) -> Unit,
    isVertical: Boolean = false,
    modifier: Modifier = Modifier
) {
    val pitchRange = remember(notes) {
        if (notes.isEmpty()) {
            36..84
        } else {
            val nonDrum = notes.filter { it.channel != 9 }.ifEmpty { notes }
            val minP = (nonDrum.minOf { it.pitch } - 3).coerceIn(24, 60)
            val maxP = (nonDrum.maxOf { it.pitch } + 4).coerceIn(minP + 24, 108)
            minP..maxP
        }
    }

    val activePitchesAndColors = remember(notes, positionSec, hiddenChannels) {
        val map = HashMap<Int, Color>()
        val lo = binarySearchFirstPotential(notes, positionSec - 8.0)
        for (i in lo until notes.size) {
            val n = notes[i]
            if (n.startSec > positionSec) break
            if (n.channel in hiddenChannels) continue
            if (n.endSec >= positionSec) {
                map[n.pitch] = MidiChannelColors[n.channel % MidiChannelColors.size]
            }
        }
        map
    }

    var dragAccumulator by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StudioObsidian)
            .testTag(if (isVertical) "piano_roll_canvas_vertical" else "piano_roll_canvas")
            .pointerInput(durationSec, windowSeconds, isVertical) {
                detectTapGestures { offset ->
                    if (isVertical) {
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val keyRailPx = 46.dp.toPx()
                        val rollH = (h - keyRailPx).coerceAtLeast(1f)
                        val distAbovePlayhead = (rollH - offset.y).coerceIn(0f, rollH)
                        val deltaSec = (distAbovePlayhead / rollH) * windowSeconds
                        onSeek((positionSec + deltaSec).coerceIn(0.0, durationSec))
                    } else {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val keyRailPx = 42.dp.toPx()
                        val rollW = (w - keyRailPx).coerceAtLeast(1f)
                        val playheadX = keyRailPx + (rollW * 0.24f)
                        val dx = offset.x - playheadX
                        val deltaSec = (dx / rollW) * windowSeconds
                        onSeek((positionSec + deltaSec).coerceIn(0.0, durationSec))
                    }
                }
            }
            .pointerInput(durationSec, windowSeconds, positionSec, isVertical) {
                if (isVertical) {
                    detectVerticalDragGestures(
                        onDragStart = { dragAccumulator = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val deltaSec = (dragAmount / h) * windowSeconds
                            onSeek((positionSec + deltaSec).coerceIn(0.0, durationSec))
                        }
                    )
                } else {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulator = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val deltaSec = -(dragAmount / w) * windowSeconds
                            onSeek((positionSec + deltaSec).coerceIn(0.0, durationSec))
                        }
                    )
                }
            }
    ) {
        if (notes.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "PIANO ROLL READY",
                    style = MaterialTheme.typography.labelMedium,
                    color = StudioTextMuted
                )
                Text(
                    text = "Select a MIDI file from Files to visualize notation",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (isVertical) {
                    drawVerticalPianoRoll(
                        notes = notes,
                        pitchRange = pitchRange,
                        activePitchesAndColors = activePitchesAndColors,
                        positionSec = positionSec,
                        currentBpm = currentBpm,
                        reffMarkerSec = reffMarkerSec,
                        hiddenChannels = hiddenChannels,
                        windowSeconds = windowSeconds
                    )
                } else {
                    drawHorizontalPianoRoll(
                        notes = notes,
                        pitchRange = pitchRange,
                        activePitchesAndColors = activePitchesAndColors,
                        positionSec = positionSec,
                        currentBpm = currentBpm,
                        reffMarkerSec = reffMarkerSec,
                        hiddenChannels = hiddenChannels,
                        windowSeconds = windowSeconds
                    )
                }
            }

            // Corner REFF chip if marker is nearby (kept clear of lyrics overlay)
            val reffTagOffset = reffMarkerSec - positionSec
            if (reffTagOffset > -0.5 && reffTagOffset < windowSeconds * (if (isVertical) 0.95 else 0.76)) {
                Box(
                    modifier = Modifier
                        .align(if (isVertical) Alignment.TopStart else Alignment.BottomStart)
                        .padding(
                            start = if (isVertical) 8.dp else 50.dp,
                            top = 8.dp,
                            bottom = 8.dp
                        )
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioViolet.copy(alpha = 0.22f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "REFF IN %.1fs".format(reffTagOffset.coerceAtLeast(0.0)),
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioViolet
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawHorizontalPianoRoll(
    notes: List<MidiNote>,
    pitchRange: IntRange,
    activePitchesAndColors: Map<Int, Color>,
    positionSec: Double,
    currentBpm: Double,
    reffMarkerSec: Double,
    hiddenChannels: Set<Int>,
    windowSeconds: Double
) {
    val keyRailW = 42.dp.toPx()
    val rollX = keyRailW
    val rollW = (size.width - keyRailW).coerceAtLeast(1f)
    val h = size.height

    val lowPitch = pitchRange.first
    val highPitch = pitchRange.last
    val totalKeys = (highPitch - lowPitch + 1).coerceAtLeast(12)
    val rowH = h / totalKeys

    val playheadFraction = 0.24
    val playheadX = rollX + (rollW * playheadFraction).toFloat()
    val startVisSec = positionSec - (windowSeconds * playheadFraction)
    val endVisSec = positionSec + (windowSeconds * (1.0 - playheadFraction))
    val pxPerSec = (rollW / windowSeconds).toFloat()

    // 1. Subtle lane striping
    for (p in lowPitch..highPitch) {
        val y = h - ((p - lowPitch + 1) * rowH)
        val isBlack = GeneralMidiNames.isBlackKey(p)
        drawRect(
            color = if (isBlack) StudioObsidian else Color(0xFF10141D),
            topLeft = Offset(rollX, y),
            size = Size(rollW, rowH)
        )
        if (p % 12 == 0) {
            drawLine(
                color = StudioBorderSubtle.copy(alpha = 0.9f),
                start = Offset(rollX, y + rowH),
                end = Offset(size.width, y + rowH),
                strokeWidth = 1.dp.toPx()
            )
        }
    }

    // 2. Vertical beat & bar grid lines synced to live BPM
    val secPerBeat = 60.0 / currentBpm.coerceIn(30.0, 280.0)
    val firstBeatIdx = max(0, (startVisSec / secPerBeat).toInt())
    val lastBeatIdx = (endVisSec / secPerBeat).toInt() + 1
    for (b in firstBeatIdx..lastBeatIdx) {
        val bt = b * secPerBeat
        val x = rollX + ((bt - startVisSec) * pxPerSec).toFloat()
        if (x in rollX..size.width) {
            val isBar = (b % 4 == 0)
            drawLine(
                color = if (isBar) Color(0xFF283247) else Color(0xFF19202E),
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = if (isBar) 1.4.dp.toPx() else 0.7.dp.toPx()
            )
        }
    }

    // 3. Reff marker line
    if (reffMarkerSec in startVisSec..endVisSec) {
        val rx = rollX + ((reffMarkerSec - startVisSec) * pxPerSec).toFloat()
        drawRect(
            color = StudioViolet.copy(alpha = 0.14f),
            topLeft = Offset(rx, 0f),
            size = Size(18.dp.toPx(), h)
        )
        drawLine(
            color = StudioViolet,
            start = Offset(rx, 0f),
            end = Offset(rx, h),
            strokeWidth = 2.dp.toPx()
        )
    }

    // 4. MIDI notes
    val startIdx = binarySearchFirstPotential(notes, startVisSec - 6.0)
    val notePad = 0.7.dp.toPx()
    val noteCorner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

    for (i in startIdx until notes.size) {
        val n = notes[i]
        if (n.startSec > endVisSec) break
        if (n.endSec < startVisSec) continue
        if (n.channel in hiddenChannels) continue
        if (n.pitch < lowPitch || n.pitch > highPitch) continue

        val rawX = rollX + ((n.startSec - startVisSec) * pxPerSec).toFloat()
        val rawEnd = rollX + ((n.endSec - startVisSec) * pxPerSec).toFloat()
        val clampedX = max(rawX, rollX)
        val noteW = max(3.dp.toPx(), min(rawEnd, size.width) - clampedX)
        if (noteW <= 0f) continue

        val y = h - ((n.pitch - lowPitch + 1) * rowH) + notePad
        val nh = max(2.dp.toPx(), rowH - notePad * 2f)
        val baseColor = MidiChannelColors[n.channel % MidiChannelColors.size]
        val isPlayingNow = positionSec >= n.startSec && positionSec <= n.endSec
        val velAlpha = (0.48f + (n.velocity / 127f) * 0.52f).coerceIn(0.4f, 1f)

        if (isPlayingNow) {
            drawRoundRect(
                color = baseColor.copy(alpha = 0.28f),
                topLeft = Offset(clampedX - 2.dp.toPx(), y - 2.dp.toPx()),
                size = Size(noteW + 4.dp.toPx(), nh + 4.dp.toPx()),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
        }
        drawRoundRect(
            color = if (isPlayingNow) baseColor else baseColor.copy(alpha = velAlpha * 0.78f),
            topLeft = Offset(clampedX, y),
            size = Size(noteW, nh),
            cornerRadius = noteCorner
        )
        if (isPlayingNow || n.velocity > 90) {
            drawRoundRect(
                color = Color.White.copy(alpha = if (isPlayingNow) 0.55f else 0.18f),
                topLeft = Offset(clampedX, y),
                size = Size(noteW, max(1.dp.toPx(), nh * 0.30f)),
                cornerRadius = noteCorner
            )
        }
    }

    // 5. Playhead glow + vertical amber needle
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, StudioAmber.copy(alpha = 0.22f), StudioAmber.copy(alpha = 0.0f)),
            startX = playheadX - 18.dp.toPx(),
            endX = playheadX + 10.dp.toPx()
        ),
        topLeft = Offset(playheadX - 18.dp.toPx(), 0f),
        size = Size(28.dp.toPx(), h)
    )
    drawLine(
        color = StudioAmber,
        start = Offset(playheadX, 0f),
        end = Offset(playheadX, h),
        strokeWidth = 2.dp.toPx()
    )

    // 6. Left Piano Keyboard Rail
    drawRect(
        color = StudioDeck,
        topLeft = Offset(0f, 0f),
        size = Size(keyRailW, h)
    )
    for (p in lowPitch..highPitch) {
        val y = h - ((p - lowPitch + 1) * rowH)
        val isBlack = GeneralMidiNames.isBlackKey(p)
        val activeColor = activePitchesAndColors[p]
        val keyWidth = if (isBlack) keyRailW * 0.62f else keyRailW - 1.dp.toPx()
        val keyFill = when {
            activeColor != null -> activeColor
            isBlack -> Color(0xFF171C26)
            else -> Color(0xFFCFD8E6)
        }
        drawRect(
            color = keyFill,
            topLeft = Offset(0f, y + 0.35.dp.toPx()),
            size = Size(keyWidth, max(1f, rowH - 0.7.dp.toPx()))
        )
        if (!isBlack && p % 12 == 0) {
            drawCircle(
                color = if (activeColor != null) StudioObsidian else StudioCyan,
                radius = min(2.2.dp.toPx(), rowH * 0.22f),
                center = Offset(keyRailW - 7.dp.toPx(), y + rowH * 0.5f)
            )
        }
    }
    drawLine(
        color = StudioBorderSubtle,
        start = Offset(keyRailW, 0f),
        end = Offset(keyRailW, h),
        strokeWidth = 1.dp.toPx()
    )
}

private fun DrawScope.drawVerticalPianoRoll(
    notes: List<MidiNote>,
    pitchRange: IntRange,
    activePitchesAndColors: Map<Int, Color>,
    positionSec: Double,
    currentBpm: Double,
    reffMarkerSec: Double,
    hiddenChannels: Set<Int>,
    windowSeconds: Double
) {
    val keyRailH = 46.dp.toPx()
    val w = size.width
    val rollH = (size.height - keyRailH).coerceAtLeast(1f)
    val playheadY = rollH

    val lowPitch = pitchRange.first
    val highPitch = pitchRange.last
    val totalKeys = (highPitch - lowPitch + 1).coerceAtLeast(12)
    val colW = w / totalKeys

    val startVisSec = positionSec
    val endVisSec = positionSec + windowSeconds
    val pxPerSec = (rollH / windowSeconds).toFloat()

    // 1. Subtle vertical lane striping
    for (p in lowPitch..highPitch) {
        val x = (p - lowPitch) * colW
        val isBlack = GeneralMidiNames.isBlackKey(p)
        drawRect(
            color = if (isBlack) StudioObsidian else Color(0xFF10141D),
            topLeft = Offset(x, 0f),
            size = Size(colW, rollH)
        )
        if (p % 12 == 0) {
            drawLine(
                color = StudioBorderSubtle.copy(alpha = 0.9f),
                start = Offset(x, 0f),
                end = Offset(x, rollH),
                strokeWidth = 1.dp.toPx()
            )
        }
    }

    // 2. Horizontal beat & bar grid lines falling top -> bottom synced to live BPM
    val secPerBeat = 60.0 / currentBpm.coerceIn(30.0, 280.0)
    val firstBeatIdx = max(0, (startVisSec / secPerBeat).toInt())
    val lastBeatIdx = (endVisSec / secPerBeat).toInt() + 1
    for (b in firstBeatIdx..lastBeatIdx) {
        val bt = b * secPerBeat
        val y = playheadY - ((bt - startVisSec) * pxPerSec).toFloat()
        if (y in 0f..playheadY) {
            val isBar = (b % 4 == 0)
            drawLine(
                color = if (isBar) Color(0xFF283247) else Color(0xFF19202E),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (isBar) 1.4.dp.toPx() else 0.7.dp.toPx()
            )
        }
    }

    // 3. Reff horizontal marker bar
    if (reffMarkerSec in startVisSec..endVisSec) {
        val ry = playheadY - ((reffMarkerSec - startVisSec) * pxPerSec).toFloat()
        drawRect(
            color = StudioViolet.copy(alpha = 0.14f),
            topLeft = Offset(0f, max(0f, ry - 16.dp.toPx())),
            size = Size(w, min(16.dp.toPx(), ry))
        )
        drawLine(
            color = StudioViolet,
            start = Offset(0f, ry),
            end = Offset(w, ry),
            strokeWidth = 2.dp.toPx()
        )
    }

    // 4. Falling MIDI notes (top -> bottom toward the piano keys)
    val startIdx = binarySearchFirstPotential(notes, startVisSec - 6.0)
    val notePad = 0.7.dp.toPx()
    val noteCorner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

    for (i in startIdx until notes.size) {
        val n = notes[i]
        if (n.startSec > endVisSec) break
        if (n.endSec < startVisSec) continue
        if (n.channel in hiddenChannels) continue
        if (n.pitch < lowPitch || n.pitch > highPitch) continue

        // Lower edge of note corresponds to startSec; upper edge corresponds to endSec
        val rawBottom = playheadY - ((n.startSec - startVisSec) * pxPerSec).toFloat()
        val rawTop = playheadY - ((n.endSec - startVisSec) * pxPerSec).toFloat()
        val clampedBottom = min(rawBottom, playheadY)
        val clampedTop = max(rawTop, 0f)
        val noteH = max(3.dp.toPx(), clampedBottom - clampedTop)
        if (noteH <= 0f) continue

        val x = (n.pitch - lowPitch) * colW + notePad
        val nw = max(2.dp.toPx(), colW - notePad * 2f)
        val baseColor = MidiChannelColors[n.channel % MidiChannelColors.size]
        val isPlayingNow = positionSec >= n.startSec && positionSec <= n.endSec
        val velAlpha = (0.48f + (n.velocity / 127f) * 0.52f).coerceIn(0.4f, 1f)

        if (isPlayingNow) {
            drawRoundRect(
                color = baseColor.copy(alpha = 0.30f),
                topLeft = Offset(x - 2.dp.toPx(), clampedTop - 2.dp.toPx()),
                size = Size(nw + 4.dp.toPx(), noteH + 4.dp.toPx()),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )
        }
        drawRoundRect(
            color = if (isPlayingNow) baseColor else baseColor.copy(alpha = velAlpha * 0.80f),
            topLeft = Offset(x, clampedTop),
            size = Size(nw, noteH),
            cornerRadius = noteCorner
        )
        if (isPlayingNow || n.velocity > 90) {
            // Crisp bottom contact edge right where the note strikes the key
            drawRoundRect(
                color = Color.White.copy(alpha = if (isPlayingNow) 0.58f else 0.18f),
                topLeft = Offset(x, clampedBottom - max(2.dp.toPx(), min(6.dp.toPx(), noteH * 0.30f))),
                size = Size(nw, max(2.dp.toPx(), min(6.dp.toPx(), noteH * 0.30f))),
                cornerRadius = noteCorner
            )
        }
    }

    // 5. Upward amber impact glow + horizontal playhead bar right above the keyboard
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, StudioAmber.copy(alpha = 0.25f)),
            startY = playheadY - 22.dp.toPx(),
            endY = playheadY
        ),
        topLeft = Offset(0f, playheadY - 22.dp.toPx()),
        size = Size(w, 22.dp.toPx())
    )
    drawLine(
        color = StudioAmber,
        start = Offset(0f, playheadY),
        end = Offset(w, playheadY),
        strokeWidth = 2.dp.toPx()
    )

    // 6. Bottom Piano Keyboard Rail
    drawRect(
        color = StudioDeck,
        topLeft = Offset(0f, playheadY),
        size = Size(w, keyRailH)
    )
    // Pass A: white keys
    for (p in lowPitch..highPitch) {
        if (GeneralMidiNames.isBlackKey(p)) continue
        val x = (p - lowPitch) * colW
        val activeColor = activePitchesAndColors[p]
        val keyFill = activeColor ?: Color(0xFFCFD8E6)
        drawRect(
            color = keyFill,
            topLeft = Offset(x + 0.35.dp.toPx(), playheadY + 1.dp.toPx()),
            size = Size(max(1f, colW - 0.7.dp.toPx()), keyRailH - 1.dp.toPx())
        )
        if (p % 12 == 0) {
            drawCircle(
                color = if (activeColor != null) StudioObsidian else StudioCyan,
                radius = min(2.3.dp.toPx(), colW * 0.25f),
                center = Offset(x + colW * 0.5f, playheadY + keyRailH - 7.dp.toPx())
            )
        }
    }
    // Pass B: black keys (slightly narrower & taller than top half, on top)
    for (p in lowPitch..highPitch) {
        if (!GeneralMidiNames.isBlackKey(p)) continue
        val x = (p - lowPitch) * colW
        val activeColor = activePitchesAndColors[p]
        val keyFill = activeColor ?: Color(0xFF171C26)
        drawRect(
            color = keyFill,
            topLeft = Offset(x + 0.2.dp.toPx(), playheadY + 1.dp.toPx()),
            size = Size(max(1f, colW - 0.4.dp.toPx()), keyRailH * 0.62f)
        )
    }
    drawLine(
        color = StudioBorderSubtle,
        start = Offset(0f, playheadY),
        end = Offset(w, playheadY),
        strokeWidth = 1.dp.toPx()
    )
}

private fun binarySearchFirstPotential(notes: List<MidiNote>, targetSec: Double): Int {
    var lo = 0
    var hi = notes.size - 1
    var ans = notes.size
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (notes[mid].startSec >= targetSec) {
            ans = mid
            hi = mid - 1
        } else {
            lo = mid + 1
        }
    }
    return ans.coerceIn(0, notes.size)
}
