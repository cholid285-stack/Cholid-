package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.StudioTab
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioStrip
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioViolet
import com.example.ui.theme.StudioVioletDim

fun formatTimeSec(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 100 -> "%.0f MB".format(mb)
        mb >= 1 -> "%.1f MB".format(mb)
        else -> "%.0f KB".format(kb)
    }
}

private data class NavTabItem(
    val tab: StudioTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val StudioNavItems = listOf(
    NavTabItem(StudioTab.PLAYER, R.string.tab_player, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq, "tab_player"),
    NavTabItem(StudioTab.MIXER, R.string.tab_mixer, Icons.Filled.Equalizer, Icons.Outlined.Equalizer, "tab_mixer"),
    NavTabItem(StudioTab.FILES, R.string.tab_files, Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen, "tab_files"),
    NavTabItem(StudioTab.SF2, R.string.tab_sf2, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, "tab_sf2"),
    NavTabItem(StudioTab.SETTINGS, R.string.tab_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "tab_settings")
)

/**
 * Persistent bottom studio dock containing:
 *  - Mini timeline scrubber with Reff marker dot
 *  - Transport controls: Prev, Reff (tap=jump, long-press=save current), Play/Pause, Next, Reff Loop
 *  - Navigation bar tabs (when in compact portrait layout)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BottomStudioDock(
    isPlaying: Boolean,
    positionSec: Double,
    durationSec: Double,
    reffMarkerSec: Double,
    reffLoopEnabled: Boolean,
    activeTab: StudioTab,
    showTabs: Boolean,
    onSeek: (Double) -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onJumpReff: () -> Unit,
    onSaveReff: () -> Unit,
    onToggleReffLoop: () -> Unit,
    onSelectTab: (StudioTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .studioRackChassis(
                cornerRadius = 0.dp,
                topColor = Color(0xFF232A38),
                midColor = Color(0xFF171C26),
                bottomColor = Color(0xFF0A0D13),
                borderAccent = Color(0xFF3A4966),
                elevation = 12.dp,
                showScrews = true
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Compact 3D scrubber with REFF pin
            val safeDur = durationSec.coerceAtLeast(1.0)
            val progress = (positionSec / safeDur).toFloat().coerceIn(0f, 1f)
            val reffFraction = (reffMarkerSec / safeDur).toFloat().coerceIn(0f, 1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 4.dp)
            ) {
                Studio3dHorizontalFader(
                    value = progress,
                    onValueChange = { frac -> onSeek(frac * safeDur) },
                    valueRange = 0f..1f,
                    accent = StudioAmber,
                    height = 34.dp,
                    trackThickness = 6.dp,
                    thumbWidth = 18.dp,
                    thumbHeight = 20.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transport_scrubber")
                )
                // Visual REFF pin dot overlaid on track
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 9.dp)
                ) {
                    val x = size.width * reffFraction
                    drawCircle(
                        color = StudioViolet,
                        radius = 4.dp.toPx(),
                        center = Offset(x, size.height / 2f)
                    )
                }
            }

            // Transport row: Time | Prev | Reff | Play/Pause | Next | Loop
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StudioOledDisplay(
                    modifier = Modifier.width(84.dp),
                    cornerRadius = 8.dp,
                    accentGlow = StudioAmber
                ) {
                    Text(
                        text = "${formatTimeSec(positionSec)} / ${formatTimeSec(durationSec)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StudioAmber,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Prev 3D button
                    Studio3dRoundButton(
                        icon = Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_prev_track),
                        onClick = onPrev,
                        size = 48.dp,
                        iconSize = 24.dp,
                        accent = StudioAmber,
                        tag = "transport_prev_button"
                    )

                    // REFF 3D keycap button (tap = jump to Reff, long-press = set Reff at current position)
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .studio3dPanel(
                                cornerRadius = 11.dp,
                                topColor = if (reffLoopEnabled) StudioViolet else Color(0xFF2A2344),
                                bottomColor = if (reffLoopEnabled) Color(0xFF5D3FD3) else Color(0xFF161326),
                                borderAccent = StudioViolet,
                                elevation = if (reffLoopEnabled) 3.dp else 5.dp
                            )
                            .combinedClickable(
                                onClick = onJumpReff,
                                onLongClick = onSaveReff
                            )
                            .padding(horizontal = 10.dp)
                            .testTag("transport_reff_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = stringResource(R.string.cd_reff_jump),
                                tint = if (reffLoopEnabled) StudioObsidian else StudioViolet,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.action_reff).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (reffLoopEnabled) StudioObsidian else StudioViolet
                            )
                        }
                    }

                    // Prominent Amber 3D Dome Play/Pause button
                    Studio3dRoundButton(
                        icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        onClick = onPlayPause,
                        size = 54.dp,
                        iconSize = 28.dp,
                        accent = StudioAmber,
                        primary = true,
                        tag = "transport_play_pause_button"
                    )

                    // Next 3D button
                    Studio3dRoundButton(
                        icon = Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.cd_next_track),
                        onClick = onNext,
                        size = 48.dp,
                        iconSize = 24.dp,
                        accent = StudioAmber,
                        tag = "transport_next_button"
                    )
                }

                // Loop Reff 3D toggle
                Studio3dRoundButton(
                    icon = Icons.Filled.Repeat,
                    contentDescription = "Toggle Reff loop",
                    onClick = onToggleReffLoop,
                    size = 48.dp,
                    iconSize = 20.dp,
                    accent = StudioViolet,
                    active = reffLoopEnabled,
                    tag = "transport_reff_loop_button"
                )
            }

            // 3D Hardware Keycap Tab Bar (Compact screens)
            if (showTabs) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A0D13))
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StudioNavItems.forEach { item ->
                        val selected = activeTab == item.tab
                        val label = stringResource(item.labelRes)
                        Studio3dTabKey(
                            label = label,
                            icon = if (selected) item.selectedIcon else item.unselectedIcon,
                            selected = selected,
                            accent = StudioAmber,
                            onClick = { onSelectTab(item.tab) },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag(item.tag)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StudioNavigationRail(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(78.dp)
            .studio3dPanel(
                cornerRadius = 0.dp,
                topColor = Color(0xFF151A24),
                bottomColor = Color(0xFF0B0E14),
                borderAccent = Color(0xFF283449),
                elevation = 8.dp
            )
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioNavItems.forEach { item ->
            val selected = activeTab == item.tab
            val label = stringResource(item.labelRes)
            Studio3dTabKey(
                label = label,
                icon = if (selected) item.selectedIcon else item.unselectedIcon,
                selected = selected,
                accent = StudioAmber,
                onClick = { onSelectTab(item.tab) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("${item.tag}_rail")
            )
        }
    }
}

/**
 * Dual-channel LED segmented master peak VU meter bar.
 */
@Composable
fun MasterVuMeterBar(
    peakL: Float,
    peakR: Float,
    modifier: Modifier = Modifier
) {
    val animL by animateFloatAsState(
        targetValue = peakL.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 55),
        label = "vuL"
    )
    val animR by animateFloatAsState(
        targetValue = peakR.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 55),
        label = "vuR"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(StudioStrip)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        LedRow(level = animL)
        LedRow(level = animR)
    }
}

@Composable
private fun LedRow(level: Float) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
    ) {
        val segments = 16
        val gap = 2.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val litCount = (level * segments).toInt().coerceIn(0, segments)
        for (i in 0 until segments) {
            val isLit = i < litCount
            val color = when {
                !isLit -> Color(0xFF1F2736)
                i >= 13 -> StudioCrimson
                i >= 10 -> StudioAmber
                else -> StudioEmerald
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (segW + gap), 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
        }
    }
}
