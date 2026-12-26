package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary

/**
 * Shared dark anodized metallic 3D bevel surface for studio panels, racks, and cards.
 */
fun Modifier.studio3dPanel(
    cornerRadius: Dp = 14.dp,
    topColor: Color = Color(0xFF202735),
    bottomColor: Color = Color(0xFF12161F),
    borderAccent: Color = Color(0xFF33415A),
    elevation: Dp = 6.dp
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.85f),
            spotColor = Color.Black.copy(alpha = 0.85f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.14f),
                    borderAccent.copy(alpha = 0.65f),
                    Color.Black.copy(alpha = 0.72f)
                )
            ),
            shape = shape
        )
}

/**
 * Tactile 3D beveled hardware push button with specular top rim, press depth, and LED indicator pip.
 */
@Composable
fun Studio3dButton(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    cornerRadius: Dp = 10.dp,
    icon: ImageVector? = null,
    showLed: Boolean = true,
    activeTextColor: Color = accent,
    inactiveTextColor: Color = StudioTextPrimary,
    filledWhenActive: Boolean = false,
    tag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = tween(60),
        label = "btn3dScale"
    )
    val shadowElev by animateDpAsState(
        targetValue = if (pressed) 1.dp else if (active) 3.dp else 5.dp,
        animationSpec = tween(60),
        label = "btn3dElev"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = when {
        filledWhenActive && active -> Brush.verticalGradient(
            listOf(accent.copy(alpha = 0.98f), accent.copy(alpha = 0.72f))
        )
        active -> Brush.verticalGradient(
            listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.14f))
        )
        pressed -> Brush.verticalGradient(
            listOf(Color(0xFF10141D), Color(0xFF191F2C))
        )
        else -> Brush.verticalGradient(
            listOf(Color(0xFF283142), Color(0xFF151A25))
        )
    }
    val rimBrush = Brush.verticalGradient(
        listOf(
            if (active) accent.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.22f),
            if (active) accent.copy(alpha = 0.55f) else StudioBorder.copy(alpha = 0.85f),
            Color.Black.copy(alpha = 0.82f)
        )
    )
    val textColor = when {
        filledWhenActive && active -> StudioObsidian
        active -> activeTextColor
        else -> inactiveTextColor
    }

    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = if (pressed) 1.5f else 0f
            }
            .shadow(
                elevation = shadowElev,
                shape = shape,
                ambientColor = if (active) accent.copy(alpha = 0.35f) else Color.Black,
                spotColor = if (active) accent.copy(alpha = 0.45f) else Color.Black
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = if (active) 1.25.dp else 1.dp, brush = rimBrush, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .let { if (tag != null) it.testTag(tag) else it }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle specular top lip reflection
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 1.dp)
                .height(1.dp)
                .background(
                    Color.White.copy(alpha = if (pressed) 0.04f else if (filledWhenActive && active) 0.45f else 0.16f)
                )
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showLed) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                filledWhenActive && active -> StudioObsidian.copy(alpha = 0.72f)
                                active -> accent
                                else -> Color(0xFF334155)
                            }
                        )
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Circular molded 3D transport button (e.g. Play/Pause dome or anodized Prev/Next/Loop button).
 */
@Composable
fun Studio3dRoundButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    accent: Color = StudioAmber,
    primary: Boolean = false,
    active: Boolean = false,
    tag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(55),
        label = "round3dScale"
    )
    val bgBrush = when {
        primary -> Brush.radialGradient(
            colors = listOf(Color(0xFFFFD166), accent, Color(0xFFB46908)),
            center = Offset(38f, 26f),
            radius = 120f
        )
        active -> Brush.verticalGradient(
            listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.14f))
        )
        pressed -> Brush.verticalGradient(
            listOf(Color(0xFF0E121A), Color(0xFF1A202D))
        )
        else -> Brush.verticalGradient(
            listOf(Color(0xFF2B3548), Color(0xFF141923))
        )
    }
    val tint = when {
        primary -> StudioObsidian
        active -> accent
        else -> StudioTextPrimary
    }
    val rimColor = when {
        primary -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.65f), Color(0xFF7A4400)))
        active -> Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.45f)))
        else -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Black.copy(alpha = 0.85f)))
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (pressed) 1.dp else if (primary) 10.dp else 4.dp,
                shape = CircleShape,
                ambientColor = if (primary) accent.copy(alpha = 0.55f) else Color.Black,
                spotColor = if (primary) accent.copy(alpha = 0.65f) else Color.Black
            )
            .clip(CircleShape)
            .background(bgBrush)
            .border(width = if (primary) 1.5.dp else 1.dp, brush = rimColor, shape = CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .let { if (tag != null) it.testTag(tag) else it },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 3D hardware keycap tab for BottomStudioDock, NavigationRail, and Mixer mode switchers.
 */
@Composable
fun Studio3dTabKey(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color = StudioAmber,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(55),
        label = "tab3dScale"
    )
    val bgBrush = when {
        selected -> Brush.verticalGradient(
            listOf(Color(0xFF1D2432), Color(0xFF10141E))
        )
        pressed -> Brush.verticalGradient(
            listOf(Color(0xFF0E1118), Color(0xFF151A25))
        )
        else -> Brush.verticalGradient(
            listOf(Color(0xFF202736), Color(0xFF12161F))
        )
    }
    val rimBrush = Brush.verticalGradient(
        listOf(
            if (selected) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
            if (selected) accent.copy(alpha = 0.35f) else Color(0xFF263043),
            Color.Black.copy(alpha = 0.85f)
        )
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = if (selected || pressed) 1f else 0f
            }
            .shadow(
                elevation = if (selected) 2.dp else 4.dp,
                shape = shape,
                ambientColor = if (selected) accent.copy(alpha = 0.4f) else Color.Black,
                spotColor = if (selected) accent.copy(alpha = 0.5f) else Color.Black
            )
            .clip(shape)
            .background(bgBrush)
            .border(width = if (selected) 1.dp else 0.75.dp, brush = rimBrush, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.55f)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                    .background(accent)
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accent else StudioTextMuted,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) accent else StudioTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
    }
}

/**
 * Realistic 3D recessed horizontal studio fader with metallic track, engraved ticks,
 * glowing LED fill, and sculpted brushed-metal fader cap.
 */
@Composable
fun Studio3dHorizontalFader(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    accent: Color = StudioAmber,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    trackThickness: Dp = 7.dp,
    thumbWidth: Dp = 20.dp,
    thumbHeight: Dp = 24.dp,
    centerDetent: Boolean = false,
    enabled: Boolean = true
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val frac = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(valueRange)

    Box(
        modifier = modifier
            .height(height)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange.start, valueRange.endInclusive), valueRange)
                setProgress { target ->
                    currentOnChange(target.coerceIn(currentRange.start, currentRange.endInclusive))
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val pad = thumbWidth.toPx() * 0.5f
                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                    val nf = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                    currentOnChange(currentRange.start + nf * (currentRange.endInclusive - currentRange.start))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val pad = thumbWidth.toPx() * 0.5f
                    val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                    val nf = ((change.position.x - pad) / usable).coerceIn(0f, 1f)
                    currentOnChange(currentRange.start + nf * (currentRange.endInclusive - currentRange.start))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = thumbWidth.toPx() * 0.5f
            val trackW = (size.width - pad * 2f).coerceAtLeast(1f)
            val trackH = trackThickness.toPx()
            val cy = size.height * 0.5f
            val ty = cy - trackH * 0.5f
            val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            // Engraved scale ticks above & below track
            val tickCount = 10
            for (t in 0..tickCount) {
                val tx = pad + (trackW * t / tickCount)
                val major = t == 0 || t == tickCount || (centerDetent && t == tickCount / 2)
                val th = if (major) 5.dp.toPx() else 3.dp.toPx()
                drawLine(
                    color = if (major) accent.copy(alpha = 0.55f) else Color(0xFF334155),
                    start = Offset(tx, ty - 2.dp.toPx() - th),
                    end = Offset(tx, ty - 2.dp.toPx()),
                    strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx()
                )
            }

            // Recessed 3D track groove (dark inner shadow + bottom rim light)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF04060A), Color(0xFF141923), Color(0xFF283142))
                ),
                topLeft = Offset(pad, ty),
                size = Size(trackW, trackH),
                cornerRadius = r
            )

            // Glowing LED value fill (center-out when centerDetent e.g. Pan, else left-to-right)
            val knobX = pad + trackW * frac
            val fillStart = if (centerDetent) minOf(pad + trackW * 0.5f, knobX) else pad
            val fillEnd = if (centerDetent) maxOf(pad + trackW * 0.5f, knobX) else knobX
            if (fillEnd - fillStart > 1f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.95f), accent.copy(alpha = 0.55f))
                    ),
                    topLeft = Offset(fillStart, ty + 1.dp.toPx()),
                    size = Size(fillEnd - fillStart, (trackH - 2.dp.toPx()).coerceAtLeast(1f)),
                    cornerRadius = r
                )
            }

            // Sculpted 3D Metallic Fader Cap
            val kw = thumbWidth.toPx()
            val kh = thumbHeight.toPx()
            val kx = knobX - kw * 0.5f
            val ky = cy - kh * 0.5f
            val kr = CornerRadius(5.dp.toPx(), 5.dp.toPx())

            // Contact drop shadow
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.65f),
                topLeft = Offset(kx + 1.dp.toPx(), ky + 3.dp.toPx()),
                size = Size(kw, kh),
                cornerRadius = kr
            )
            // Brushed aluminum body
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFCBD5E1), Color(0xFF64748B), Color(0xFF1E293B))
                ),
                topLeft = Offset(kx, ky),
                size = Size(kw, kh),
                cornerRadius = kr
            )
            // Dark recessed grip inner face
            val inset = 2.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF283142), Color(0xFF12161F))
                ),
                topLeft = Offset(kx + inset, ky + inset),
                size = Size(kw - inset * 2f, kh - inset * 2f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            // Center glowing LED notch line
            drawLine(
                color = accent,
                start = Offset(knobX, ky + 4.dp.toPx()),
                end = Offset(knobX, ky + kh - 4.dp.toPx()),
                strokeWidth = 2.2.dp.toPx()
            )
            // Crisp top specular highlight
            drawLine(
                color = Color.White.copy(alpha = 0.55f),
                start = Offset(kx + 3.dp.toPx(), ky + 1.dp.toPx()),
                end = Offset(kx + kw - 3.dp.toPx(), ky + 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

/**
 * Slim realistic 3D vertical studio fader ideal for the Player left-center master volume control.
 * Keeps a compact visual footprint while preserving a comfortable full drag area.
 */
@Composable
fun Studio3dVerticalFader(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1.5f,
    accent: Color = StudioAmber,
    modifier: Modifier = Modifier,
    trackWidth: Dp = 5.dp,
    capWidth: Dp = 22.dp,
    capHeight: Dp = 15.dp,
    enabled: Boolean = true
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val frac = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(valueRange)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange.start, valueRange.endInclusive), valueRange)
                setProgress { target ->
                    currentOnChange(target.coerceIn(currentRange.start, currentRange.endInclusive))
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val pad = capHeight.toPx() * 0.6f
                    val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                    val nf = (1f - ((offset.y - pad) / usable)).coerceIn(0f, 1f)
                    currentOnChange(currentRange.start + nf * (currentRange.endInclusive - currentRange.start))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val pad = capHeight.toPx() * 0.6f
                    val usable = (size.height - pad * 2f).coerceAtLeast(1f)
                    val nf = (1f - ((change.position.y - pad) / usable)).coerceIn(0f, 1f)
                    currentOnChange(currentRange.start + nf * (currentRange.endInclusive - currentRange.start))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = capHeight.toPx() * 0.6f
            val trackH = (size.height - pad * 2f).coerceAtLeast(1f)
            val tw = trackWidth.toPx()
            val cx = size.width * 0.5f
            val tx = cx - tw * 0.5f
            val r = CornerRadius(tw * 0.5f, tw * 0.5f)

            // Side engraved dB ruler ticks
            val ticks = 8
            for (i in 0..ticks) {
                val ty = pad + trackH * i / ticks
                val major = i == 0 || i == ticks || i == ticks / 2
                val len = if (major) 4.dp.toPx() else 2.5.dp.toPx()
                val c = if (major) accent.copy(alpha = 0.55f) else Color(0xFF334155)
                drawLine(c, Offset(tx - 2.dp.toPx() - len, ty), Offset(tx - 2.dp.toPx(), ty), 1.dp.toPx())
                drawLine(c, Offset(tx + tw + 2.dp.toPx(), ty), Offset(tx + tw + 2.dp.toPx() + len, ty), 1.dp.toPx())
            }

            // Deep recessed vertical slot
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFF030509), Color(0xFF131822), Color(0xFF283142))
                ),
                topLeft = Offset(tx, pad),
                size = Size(tw, trackH),
                cornerRadius = r
            )

            // Glowing LED fill rising from bottom
            val knobY = pad + trackH * (1f - frac)
            val fillH = (pad + trackH - knobY).coerceAtLeast(0f)
            if (fillH > 1f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.65f), accent, accent.copy(alpha = 0.72f))
                    ),
                    topLeft = Offset(tx + 0.8.dp.toPx(), knobY),
                    size = Size((tw - 1.6.dp.toPx()).coerceAtLeast(1f), fillH),
                    cornerRadius = r
                )
            }

            // Slim 3D horizontal metallic fader cap
            val kw = capWidth.toPx()
            val kh = capHeight.toPx()
            val kx = cx - kw * 0.5f
            val ky = knobY - kh * 0.5f
            val kr = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            // Shadow below knob
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.7f),
                topLeft = Offset(kx, ky + 3.dp.toPx()),
                size = Size(kw, kh),
                cornerRadius = kr
            )
            // Metallic outer bevel
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFE2E8F0), Color(0xFF64748B), Color(0xFF1E293B))
                ),
                topLeft = Offset(kx, ky),
                size = Size(kw, kh),
                cornerRadius = kr
            )
            // Dark recessed center groove
            val inset = 1.6.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF2B3548), Color(0xFF0F141D))),
                topLeft = Offset(kx + inset, ky + inset),
                size = Size(kw - inset * 2f, kh - inset * 2f),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            )
            // Glowing center hairline
            drawLine(
                color = accent,
                start = Offset(kx + 3.dp.toPx(), knobY),
                end = Offset(kx + kw - 3.dp.toPx(), knobY),
                strokeWidth = 2.dp.toPx()
            )
            // Top highlight
            drawLine(
                color = Color.White.copy(alpha = 0.6f),
                start = Offset(kx + 2.5.dp.toPx(), ky + 1.dp.toPx()),
                end = Offset(kx + kw - 2.5.dp.toPx(), ky + 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
    }
}

/**
 * Physical hardware audio-deck chassis surface with brushed dark aluminum lines,
 * machined bevel rim, and optional tiny corner rack screws.
 */
fun Modifier.studioRackChassis(
    cornerRadius: Dp = 14.dp,
    topColor: Color = Color(0xFF252D3D),
    midColor: Color = Color(0xFF1A202D),
    bottomColor: Color = Color(0xFF0E121A),
    borderAccent: Color = Color(0xFF3E4D6B),
    elevation: Dp = 8.dp,
    showScrews: Boolean = true
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.9f),
            spotColor = Color.Black.copy(alpha = 0.9f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(topColor, midColor, bottomColor)))
        .drawBehind {
            // Subtle brushed aluminum horizontal grain
            val step = 3.dp.toPx()
            var y = 2.dp.toPx()
            var toggle = false
            while (y < size.height) {
                drawLine(
                    color = if (toggle) Color.White.copy(alpha = 0.024f) else Color.Black.copy(alpha = 0.04f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
                toggle = !toggle
            }
            // Top machined chamfer highlight
            drawLine(
                color = Color.White.copy(alpha = 0.14f),
                start = Offset(8.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 8.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
        .border(
            width = 1.2.dp,
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.20f),
                    borderAccent.copy(alpha = 0.72f),
                    Color.Black.copy(alpha = 0.85f)
                )
            ),
            shape = shape
        )
        .drawWithContent {
            drawContent()
            if (showScrews && size.width > 64.dp.toPx() && size.height > 40.dp.toPx()) {
                val inset = 7.dp.toPx()
                val r = 2.4.dp.toPx()
                val corners = listOf(
                    Offset(inset, inset),
                    Offset(size.width - inset, inset),
                    Offset(inset, size.height - inset),
                    Offset(size.width - inset, size.height - inset)
                )
                for (c in corners) {
                    drawCircle(color = Color.Black.copy(alpha = 0.75f), radius = r + 0.8f, center = Offset(c.x, c.y + 0.6f))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF94A3B8), Color(0xFF334155), Color(0xFF0F172A)),
                            center = Offset(c.x - 0.8f, c.y - 0.8f),
                            radius = r * 1.4f
                        ),
                        radius = r,
                        center = c
                    )
                    drawLine(
                        color = Color(0xFF0A0D12),
                        start = Offset(c.x - r * 0.55f, c.y - r * 0.35f),
                        end = Offset(c.x + r * 0.55f, c.y + r * 0.35f),
                        strokeWidth = 1.1f
                    )
                }
            }
        }
}

/**
 * Recessed dark glass OLED instrument readout panel with subtle diagonal glass sheen.
 */
@Composable
fun StudioOledDisplay(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    accentGlow: Color = StudioAmber,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF04070C), Color(0xFF080D15), Color(0xFF0B121D))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.92f),
                        accentGlow.copy(alpha = 0.32f),
                        Color.White.copy(alpha = 0.14f)
                    )
                ),
                shape = shape
            )
            .drawWithContent {
                drawContent()
                // Subtle glass sheen across upper third of display
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.07f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.42f
                    )
                )
            }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        content()
    }
}

