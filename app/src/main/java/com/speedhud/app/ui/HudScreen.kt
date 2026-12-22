package com.speedhud.app.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.speedhud.app.data.model.DrivingHudState
import com.speedhud.app.data.model.OverspeedEvent
import com.speedhud.app.data.model.RoadCategory
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.data.model.VehicleClass
import com.speedhud.app.domain.LocationPermissionMode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PureBlack = Color(0xFF000000)
private val ObsidianSurface = Color(0xFF12141C)
private val ObsidianInner = Color(0xFF0E1017)
private val SegmentedTrack = Color(0xFF1A1D28)
private val ObsidianBorder = Color(0xFF262A38)
private val StatePillBg = Color(0xFF1F2433)

private val SilverWhite = Color(0xFFF5F7FA)
private val SignalCrimson = Color(0xFFFF2D2D)
private val AlertRed = Color(0xFFFF3B30)
private val StopCrimson = Color(0xFFE11D2E)
private val StartEmerald = Color(0xFF22C55E)
private val AmberAlert = Color(0xFFFF9F0A)
private val ZoneBannerBg = Color(0xFF2A1F0A)
private val ZoneBannerAmber = Color(0xFFFFB800)
private val NeutralDotGray = Color(0xFF6B7280)
private val MutedSlate = Color(0xFF8E95A8)
private val WordmarkGray = Color(0xFF4A5060)
private val ParkedDimGray = Color(0xFF3E4352)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HudScreen(
    state: DrivingHudState,
    overspeedEvents: List<OverspeedEvent>,
    permissionMode: LocationPermissionMode,
    hasOverlayPermission: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onPreciseUpgradeClick: () -> Unit,
    onOpenLocationSettingsClick: () -> Unit,
    onVehicleClassChange: (VehicleClass) -> Unit,
    onMirrorToggle: (Boolean) -> Unit,
    onVoiceToggle: (Boolean) -> Unit,
    onPopupClick: () -> Unit,
    onOpenLogs: () -> Unit,
    onClearLogs: () -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showLogSheet by remember { mutableStateOf(false) }

    // Smooth mirror mode horizontal flip animation
    val mirrorScaleX by animateFloatAsState(
        targetValue = if (state.hudMirrorMode) -1f else 1f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "mirrorScaleX",
    )

    // AMOLED burn-in protection: shift center HUD smoothly by 6 px every 60 s in a 4-corner cycle
    var burnInCorner by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            burnInCorner = (burnInCorner + 1) % 4
        }
    }
    val targetBurnInOffset = when (burnInCorner) {
        0 -> IntOffset(0, 0)
        1 -> IntOffset(6, 0)
        2 -> IntOffset(6, 6)
        else -> IntOffset(0, 6)
    }
    val burnInOffset by animateIntOffsetAsState(
        targetValue = targetBurnInOffset,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "burnInOffset",
    )

    // Auto-hide bottom control dock after 6 s while tracking (paused while log sheet is open)
    LaunchedEffect(controlsVisible, state.isTracking, interactionTick, showLogSheet) {
        if (controlsVisible && state.isTracking && !showLogSheet) {
            delay(6_000L)
            controlsVisible = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .graphicsLayer {
                scaleX = mirrorScaleX
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                controlsVisible = !controlsVisible
                interactionTick++
            },
    ) {
        val isLandscape = maxWidth > maxHeight
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val density = LocalDensity.current

        // Smooth parked vs active driving crossfade inside cutout-safe area
        Crossfade(
            targetState = state.isParked,
            animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
            label = "parkedCrossfade",
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .displayCutoutPadding(),
        ) { parked ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (parked) {
                    Text(
                        text = "VELORA · PARKED",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 5.sp,
                        color = ParkedDimGray,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset { burnInOffset },
                    )
                } else {
                    val hasLimit = state.isTracking && state.speedLimitKmh != null
                    val progress by animateFloatAsState(
                        targetValue = if (hasLimit) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 320f),
                        label = "hudModeTransition",
                    )

                    val ringSize = if (isLandscape) {
                        (availableHeight * 0.56f).coerceIn(160.dp, 212.dp)
                    } else {
                        244.dp
                    }
                    val ringSizeDp = ringSize.value
                    val gaugeLimitFontSize = if (isLandscape) 76.sp else 92.sp
                    val landscapeGaugeX = -(ringSizeDp * 0.72f)
                    val landscapeRightX = ringSizeDp * 0.66f
                    val maxTileWidth = if (isLandscape) {
                        (ringSize * 1.60f).coerceIn(220.dp, availableWidth * 0.48f)
                    } else {
                        (availableWidth - 36.dp).coerceAtLeast(220.dp)
                    }
                    val displayedSpeed = if (state.isTracking) state.currentSpeedKmh else 0

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .offset { burnInOffset },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Speed-Limit Ring (fixed 244.dp in portrait at -58.dp vertical offset)
                        Box(
                            modifier = Modifier.graphicsLayer {
                                val p = progress
                                alpha = p
                                val s = 0.78f + 0.22f * p
                                scaleX = s
                                scaleY = s
                                with(density) {
                                    if (isLandscape) {
                                        translationX = lerpFloat(landscapeGaugeX - 24f, landscapeGaugeX, p).dp.toPx()
                                        translationY = (-10f).dp.toPx()
                                    } else {
                                        translationX = 0f
                                        translationY = (-58f).dp.toPx()
                                    }
                                }
                            },
                        ) {
                            VeloraSpeedGauge(
                                state = state,
                                gaugeSize = ringSize,
                                limitFontSize = gaugeLimitFontSize,
                            )
                        }

                        // White Live Speedometer (NumberFlowText + km/h, fixed 48.sp bold white, tnum)
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.graphicsLayer {
                                val p = progress
                                val s = lerpFloat(1.65f, 1.0f, p)
                                scaleX = s
                                scaleY = s
                                with(density) {
                                    if (isLandscape) {
                                        translationX = lerpFloat(0f, landscapeRightX, p).dp.toPx()
                                        translationY = lerpFloat(-18f, -34f, p).dp.toPx()
                                    } else {
                                        translationX = 0f
                                        translationY = lerpFloat(0f, 126f.dp.toPx(), p)
                                    }
                                }
                            },
                        ) {
                            NumberFlowText(
                                value = displayedSpeed,
                                fontSize = 48.sp,
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "km/h",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = MutedSlate,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }

                        // Temporary school/hospital alert pill directly above Road Context Pill
                        Box(
                            modifier = Modifier
                                .widthIn(max = maxTileWidth)
                                .graphicsLayer {
                                    val p = progress
                                    with(density) {
                                        if (isLandscape) {
                                            translationX = lerpFloat(0f, landscapeRightX, p).dp.toPx()
                                            translationY = lerpFloat(52f, 20f, p).dp.toPx()
                                        } else {
                                            translationX = 0f
                                            translationY = lerpFloat(70f.dp.toPx(), 162f.dp.toPx(), p)
                                        }
                                    }
                                },
                        ) {
                            ActiveZoneAlertBanner(
                                alertText = if (state.isTracking) state.activeZoneAlert else null,
                            )
                        }

                        // Road Context Pill (aligned center)
                        Box(
                            modifier = Modifier
                                .widthIn(max = maxTileWidth)
                                .graphicsLayer {
                                    val p = progress
                                    with(density) {
                                        if (isLandscape) {
                                            translationX = lerpFloat(0f, landscapeRightX, p).dp.toPx()
                                            translationY = lerpFloat(92f, 62f, p).dp.toPx()
                                        } else {
                                            translationX = 0f
                                            translationY = lerpFloat(108f.dp.toPx(), 196f.dp.toPx(), p)
                                        }
                                    }
                                },
                        ) {
                            FlowingRoadContextTile(
                                state = state,
                                logCount = overspeedEvents.size,
                                onOpenLocationSettingsClick = onOpenLocationSettingsClick,
                            )
                        }
                    }
                }
            }
        }

        // Sleek Auto-Hiding Bottom Control Dock + Permission Recovery Banner
        AnimatedVisibility(
            visible = controlsVisible || permissionMode != LocationPermissionMode.GRANTED_FINE,
            enter = slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeIn(tween(260)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260)),
            exit = slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .displayCutoutPadding()
                .padding(horizontal = 16.dp, vertical = if (isLandscape) 10.dp else 16.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (permissionMode != LocationPermissionMode.GRANTED_FINE) {
                    PermissionRecoveryBanner(
                        permissionMode = permissionMode,
                        onGrantOrSettingsClick = onStartClick,
                        onPreciseUpgradeClick = onPreciseUpgradeClick,
                    )
                }

                AnimatedVisibility(visible = controlsVisible) {
                    VeloraControlDock(
                        state = state,
                        isLandscape = isLandscape,
                        permissionMode = permissionMode,
                        hasOverlayPermission = hasOverlayPermission,
                        onInteract = { interactionTick++ },
                        onStartClick = onStartClick,
                        onStopClick = onStopClick,
                        onVehicleClassChange = onVehicleClassChange,
                        onMirrorToggle = onMirrorToggle,
                        onVoiceToggle = onVoiceToggle,
                        onPopupClick = onPopupClick,
                        onLogClick = {
                            interactionTick++
                            onOpenLogs()
                            showLogSheet = true
                        },
                    )
                }
            }
        }
    }

    if (showLogSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLogSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = SilverWhite,
        ) {
            OverspeedLogSheetContent(
                events = overspeedEvents,
                onClear = onClearLogs,
            )
        }
    }
}

@Composable
private fun OverspeedLogSheetContent(
    events: List<OverspeedEvent>,
    onClear: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("dd MMM · h:mm a", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Overspeed Log · Last 3 Days",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = SilverWhite,
            )
            if (events.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text(
                        text = "Clear",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AlertRed,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (events.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
            ) {
                Text(
                    text = "No overspeed events in the last 3 days",
                    fontSize = 14.sp,
                    color = MutedSlate,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(events, key = { it.id }) { event ->
                    val timeLabel = formatter.format(Date(event.timestampEpochMs))
                    val coordLabel = String.format(Locale.US, "%.4f, %.4f", event.latitude, event.longitude)

                    Column(modifier = Modifier.animateItem()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = timeLabel,
                                    fontSize = 12.sp,
                                    color = MutedSlate,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = event.roadLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SilverWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = coordLabel,
                                    fontSize = 12.sp,
                                    color = WordmarkGray,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Surface(
                                color = Color(0xFF2B1014),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, AlertRed.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = "${event.peakSpeedKmh} / ${event.limitKmh}",
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AlertRed,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

private fun isInToleranceBuffer(state: DrivingHudState): Boolean {
    val limit = state.speedLimitKmh ?: return false
    return state.isTracking && !state.isOverspeeding && state.currentSpeedKmh > limit
}

/**
 * Port of @number-flow/react to Jetpack Compose:
 * right-aligned per-digit slots, directional vertical wheel roll, soft gradient fade edges, and tabular numerals.
 */
@Composable
fun NumberFlowText(
    value: Int,
    fontSize: TextUnit,
    color: Color,
    fontWeight: FontWeight = FontWeight.Bold,
    modifier: Modifier = Modifier,
) {
    val sanitized = value.coerceAtLeast(0)
    val digitsStr = sanitized.toString()
    var prevValue by remember { mutableIntStateOf(sanitized) }
    val isIncreasing = sanitized >= prevValue
    SideEffect {
        prevValue = sanitized
    }

    val slotCount = maxOf(3, digitsStr.length)
    val edgeMaskBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.14f to Color.Black,
            0.86f to Color.Black,
            1.00f to Color.Transparent,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = edgeMaskBrush, blendMode = BlendMode.DstIn)
            },
    ) {
        for (place in (slotCount - 1) downTo 0) {
            key(place) {
                val charIndex = digitsStr.length - 1 - place
                val digitChar = if (charIndex >= 0) digitsStr[charIndex] else null
                val rollSpring = spring<IntOffset>(dampingRatio = 0.85f, stiffness = 500f)

                AnimatedVisibility(
                    visible = digitChar != null,
                    enter = expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 500f)) +
                        slideInVertically(rollSpring) { if (isIncreasing) it / 2 else -it / 2 } +
                        fadeIn(tween(140)),
                    exit = shrinkHorizontally(spring(dampingRatio = 0.85f, stiffness = 500f)) +
                        slideOutVertically(rollSpring) { if (isIncreasing) -it / 2 else it / 2 } +
                        fadeOut(tween(110)),
                ) {
                    AnimatedContent(
                        targetState = digitChar ?: ' ',
                        transitionSpec = {
                            (slideInVertically(rollSpring) { if (isIncreasing) it else -it } + fadeIn(tween(130)))
                                .togetherWith(
                                    slideOutVertically(rollSpring) { if (isIncreasing) -it else it } + fadeOut(tween(110)),
                                )
                        },
                        label = "numberFlowDigit_$place",
                    ) { ch ->
                        Text(
                            text = ch.toString(),
                            style = TextStyle(
                                fontSize = fontSize,
                                fontWeight = fontWeight,
                                color = color,
                                fontFeatureSettings = "tnum",
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VeloraSpeedGauge(
    state: DrivingHudState,
    gaugeSize: Dp,
    limitFontSize: TextUnit,
) {
    val limit = state.speedLimitKmh
    var retainedLimit by remember { mutableIntStateOf(limit ?: 60) }
    if (limit != null && limit != retainedLimit) {
        SideEffect { retainedLimit = limit }
    }
    val displayLimit = limit ?: retainedLimit
    val inBuffer = isInToleranceBuffer(state)

    val ringColor by animateColorAsState(
        targetValue = when {
            state.isOverspeeding -> SignalCrimson
            inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "gaugeRingColor",
    )

    val limitNumberColor by animateColorAsState(
        targetValue = when {
            state.isOverspeeding -> SignalCrimson
            inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "limitNumberColor",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "overspeedPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (state.isOverspeeding && limit != null) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "badgePulse",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(gaugeSize),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 13.dp.toPx()
            val radius = (size.minDimension / 2f) - strokePx / 2f - 2.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = ringColor,
                radius = radius,
                center = center,
                style = Stroke(width = strokePx),
            )

            val innerRadius = radius - strokePx * 0.85f
            if (innerRadius > 0f) {
                drawCircle(
                    color = ObsidianInner,
                    radius = innerRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        NumberFlowText(
            value = displayLimit,
            fontSize = limitFontSize,
            color = limitNumberColor,
        )

        AnimatedVisibility(
            visible = limit != null && state.isOverspeeding,
            enter = scaleIn(
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
            ) + fadeIn(tween(200)),
            exit = scaleOut(tween(180)) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-10).dp, y = (-10).dp)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                },
        ) {
            WarningTriangleBadge(
                color = SignalCrimson,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

@Composable
private fun WarningTriangleBadge(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val triPath = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.92f, h * 0.86f)
            lineTo(w * 0.08f, h * 0.86f)
            close()
        }
        drawPath(path = triPath, color = color)
        drawPath(
            path = triPath,
            color = color,
            style = Stroke(width = w * 0.14f, join = StrokeJoin.Round, cap = StrokeCap.Round),
        )
        val barWidth = w * 0.10f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.50f - barWidth / 2f, h * 0.34f),
            size = Size(barWidth, h * 0.28f),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
        )
        drawCircle(
            color = Color.White,
            radius = w * 0.06f,
            center = Offset(w * 0.50f, h * 0.72f),
        )
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float {
    return start + (stop - start) * fraction
}

@Composable
private fun ActiveZoneAlertBanner(alertText: String?) {
    var lastAlertText by remember { mutableStateOf<String?>(null) }
    if (alertText != null) {
        lastAlertText = alertText
    }
    val displayText = alertText ?: lastAlertText.orEmpty()

    AnimatedVisibility(
        visible = alertText != null,
        enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
    ) {
        Surface(
            color = ZoneBannerBg,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ZoneBannerAmber),
        ) {
            Text(
                text = displayText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZoneBannerAmber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

private enum class RoadStatusTone { IDLE, UNKNOWN_LIMIT, NORMAL, BUFFER_OR_ZONE, OVERSPEED }

private data class RoadPillVisualState(
    val stateCode: StateCode,
    val vehicleLabel: String,
    val label: String,
    val tone: RoadStatusTone,
)

@Composable
private fun FlowingRoadContextTile(
    state: DrivingHudState,
    logCount: Int,
    onOpenLocationSettingsClick: () -> Unit,
) {
    val inBuffer = isInToleranceBuffer(state)
    val gpsOff = !state.isGpsEnabled
    val tone = when {
        gpsOff -> RoadStatusTone.BUFFER_OR_ZONE
        !state.isTracking -> RoadStatusTone.IDLE
        state.speedLimitKmh == null -> RoadStatusTone.UNKNOWN_LIMIT
        state.isOverspeeding -> RoadStatusTone.OVERSPEED
        inBuffer -> RoadStatusTone.BUFFER_OR_ZONE
        else -> RoadStatusTone.NORMAL
    }
    val displayLabel = when {
        gpsOff -> "GPS is Off · Enable Location"
        !state.isTracking -> "Ready · $logCount alerts (3d)"
        state.speedLimitKmh == null -> "${resolveUnknownStreetName(state)} · Limit Unknown"
        else -> resolveRoadHeadline(state)
    }

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, if (gpsOff) AmberAlert.copy(alpha = 0.55f) else ObsidianBorder),
        modifier = Modifier.let { mod ->
            if (gpsOff) mod.clickable { onOpenLocationSettingsClick() } else mod
        },
    ) {
        AnimatedContent(
            targetState = RoadPillVisualState(
                stateCode = state.activeState,
                vehicleLabel = state.vehicleClass.shortLabel,
                label = displayLabel,
                tone = tone,
            ),
            contentAlignment = Alignment.Center,
            transitionSpec = {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(200)),
                    )
            },
            label = "roadTileTransition",
        ) { pill ->
            val dotColor by animateColorAsState(
                targetValue = when (pill.tone) {
                    RoadStatusTone.IDLE -> NeutralDotGray
                    RoadStatusTone.UNKNOWN_LIMIT -> NeutralDotGray
                    RoadStatusTone.OVERSPEED -> SignalCrimson
                    RoadStatusTone.BUFFER_OR_ZONE -> AmberAlert
                    RoadStatusTone.NORMAL -> StartEmerald
                },
                animationSpec = tween(240),
                label = "roadStatusDot",
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Surface(
                    color = StatePillBg,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = pill.stateCode.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SilverWhite,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    color = SegmentedTrack,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.5.dp, ObsidianBorder),
                ) {
                    Text(
                        text = pill.vehicleLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MutedSlate,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }

                Spacer(modifier = Modifier.width(9.dp))

                Text(
                    text = pill.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = SilverWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                Spacer(modifier = Modifier.width(9.dp))

                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

private fun resolveUnknownStreetName(state: DrivingHudState): String {
    val ref = state.roadRef?.takeIf { it.isNotBlank() }
    val name = state.roadName.takeIf {
        it.isNotBlank() &&
            !it.equals("Waiting for GPS...", ignoreCase = true) &&
            !it.equals("Acquiring GPS...", ignoreCase = true) &&
            !it.equals("Unclassified", ignoreCase = true) &&
            !it.equals("Unknown Road", ignoreCase = true)
    }
    return ref ?: name ?: "Local Street"
}

private fun resolveRoadHeadline(state: DrivingHudState): String {
    val roadTitle = state.roadRef?.takeIf { it.isNotBlank() } ?: state.roadName
    return if (state.roadCategory == RoadCategory.UNKNOWN) {
        roadTitle
    } else {
        "$roadTitle · ${state.roadCategory.displayName}"
    }
}

@Composable
private fun PermissionRecoveryBanner(
    permissionMode: LocationPermissionMode,
    onGrantOrSettingsClick: () -> Unit,
    onPreciseUpgradeClick: () -> Unit,
) {
    val message = when (permissionMode) {
        LocationPermissionMode.PERMANENTLY_DENIED ->
            "Location permission is blocked. Enable Precise Location in Settings."
        LocationPermissionMode.CAN_REQUEST_DIALOG ->
            "Location permission is needed for live road limits."
        LocationPermissionMode.GRANTED_COARSE_ONLY ->
            "Approximate location active. Enable Precise Location for accuracy."
        LocationPermissionMode.GRANTED_FINE -> return
    }
    val ctaLabel = when (permissionMode) {
        LocationPermissionMode.PERMANENTLY_DENIED -> "Open App Settings"
        LocationPermissionMode.CAN_REQUEST_DIALOG -> "Grant Location Permission"
        LocationPermissionMode.GRANTED_COARSE_ONLY -> "Enable Precise Location"
        LocationPermissionMode.GRANTED_FINE -> return
    }
    val isBlocked = permissionMode == LocationPermissionMode.PERMANENTLY_DENIED
    val accent = if (isBlocked) AlertRed else AmberAlert

    Surface(
        color = ObsidianSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = message,
                fontSize = 12.sp,
                color = SilverWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = {
                    if (permissionMode == LocationPermissionMode.GRANTED_COARSE_ONLY) {
                        onPreciseUpgradeClick()
                    } else {
                        onGrantOrSettingsClick()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = if (isBlocked) Color.White else Color(0xFF0C0D12),
                ),
            ) {
                Text(
                    text = ctaLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun VeloraControlDock(
    state: DrivingHudState,
    isLandscape: Boolean,
    permissionMode: LocationPermissionMode,
    hasOverlayPermission: Boolean,
    onInteract: () -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onVehicleClassChange: (VehicleClass) -> Unit,
    onMirrorToggle: (Boolean) -> Unit,
    onVoiceToggle: (Boolean) -> Unit,
    onPopupClick: () -> Unit,
    onLogClick: () -> Unit,
) {
    val popupActive = hasOverlayPermission && state.popupEnabled

    Surface(
        color = ObsidianSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (isLandscape) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlidingVehicleSelector(
                    selectedVehicle = state.vehicleClass,
                    onSelect = { vc ->
                        onInteract()
                        onVehicleClassChange(vc)
                    },
                    modifier = Modifier.weight(1.22f),
                )

                StartStopPillButton(
                    isTracking = state.isTracking,
                    permissionMode = permissionMode,
                    onClick = {
                        onInteract()
                        if (state.isTracking) onStopClick() else onStartClick()
                    },
                    modifier = Modifier.weight(0.68f),
                )

                DockActionPill(
                    label = "Popup",
                    icon = Icons.Rounded.Layers,
                    active = popupActive,
                    onClick = {
                        onInteract()
                        onPopupClick()
                    },
                    modifier = Modifier.weight(0.50f),
                )

                DockActionPill(
                    label = "Mirror",
                    icon = Icons.Rounded.Flip,
                    active = state.hudMirrorMode,
                    onClick = {
                        onInteract()
                        onMirrorToggle(!state.hudMirrorMode)
                    },
                    modifier = Modifier.weight(0.50f),
                )

                DockActionPill(
                    label = "Voice",
                    icon = if (state.voiceAlerts) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                    active = state.voiceAlerts,
                    onClick = {
                        onInteract()
                        onVoiceToggle(!state.voiceAlerts)
                    },
                    modifier = Modifier.weight(0.50f),
                )

                DockActionPill(
                    label = "Log",
                    icon = Icons.Rounded.History,
                    active = false,
                    onClick = onLogClick,
                    modifier = Modifier.weight(0.45f),
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SlidingVehicleSelector(
                    selectedVehicle = state.vehicleClass,
                    onSelect = { vc ->
                        onInteract()
                        onVehicleClassChange(vc)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StartStopPillButton(
                        isTracking = state.isTracking,
                        permissionMode = permissionMode,
                        onClick = {
                            onInteract()
                            if (state.isTracking) onStopClick() else onStartClick()
                        },
                        modifier = Modifier.weight(1.22f),
                    )

                    DockActionPill(
                        label = "Popup",
                        icon = Icons.Rounded.Layers,
                        active = popupActive,
                        onClick = {
                            onInteract()
                            onPopupClick()
                        },
                        modifier = Modifier.weight(0.84f),
                    )

                    DockActionPill(
                        label = "Mirror",
                        icon = Icons.Rounded.Flip,
                        active = state.hudMirrorMode,
                        onClick = {
                            onInteract()
                            onMirrorToggle(!state.hudMirrorMode)
                        },
                        modifier = Modifier.weight(0.84f),
                    )

                    DockActionPill(
                        label = "Voice",
                        icon = if (state.voiceAlerts) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        active = state.voiceAlerts,
                        onClick = {
                            onInteract()
                            onVoiceToggle(!state.voiceAlerts)
                        },
                        modifier = Modifier.weight(0.84f),
                    )

                    DockActionPill(
                        label = "Log",
                        icon = Icons.Rounded.History,
                        active = false,
                        onClick = onLogClick,
                        modifier = Modifier.weight(0.76f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlidingVehicleSelector(
    selectedVehicle: VehicleClass,
    onSelect: (VehicleClass) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = remember {
        listOf(
            Triple(VehicleClass.M1_CAR, "Car", Icons.Rounded.DirectionsCar),
            Triple(VehicleClass.TWO_WHEELER, "Bike", Icons.Rounded.TwoWheeler),
        )
    }
    val selectedIndex = if (selectedVehicle == VehicleClass.TWO_WHEELER) 1 else 0
    val haptic = LocalHapticFeedback.current

    Surface(
        color = SegmentedTrack,
        shape = RoundedCornerShape(50),
        modifier = modifier.height(44.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val segmentWidth = maxWidth / 2
            val indicatorOffset by animateDpAsState(
                targetValue = segmentWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = 700f,
                ),
                label = "vehicleIndicatorOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(SilverWhite),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { (vc, label, icon) ->
                    val isSelected = (vc == selectedVehicle) ||
                        (vc == VehicleClass.M1_CAR && selectedVehicle != VehicleClass.TWO_WHEELER)
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) Color(0xFF0C0D12) else MutedSlate,
                        animationSpec = tween(120),
                        label = "vehicleLabelColor",
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(vc)
                            },
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BouncyPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (interactionSource: MutableInteractionSource, triggerClick: () -> Unit) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "bouncyPillScale",
    )
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        content(interactionSource) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    }
}

@Composable
private fun StartStopPillButton(
    isTracking: Boolean,
    permissionMode: LocationPermissionMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastTapElapsedMs by remember { mutableLongStateOf(0L) }
    val bgColor by animateColorAsState(
        targetValue = when {
            isTracking -> StopCrimson
            permissionMode == LocationPermissionMode.PERMANENTLY_DENIED -> AmberAlert
            else -> StartEmerald
        },
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "startStopBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isTracking) Color.White else Color(0xFF06120B),
        animationSpec = tween(260),
        label = "startStopContent",
    )

    val idleLabel = when (permissionMode) {
        LocationPermissionMode.PERMANENTLY_DENIED -> "Open Settings"
        LocationPermissionMode.CAN_REQUEST_DIALOG -> "Allow GPS"
        LocationPermissionMode.GRANTED_FINE,
        LocationPermissionMode.GRANTED_COARSE_ONLY,
        -> "Start HUD"
    }

    BouncyPillButton(
        onClick = {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTapElapsedMs >= 400L) {
                lastTapElapsedMs = now
                onClick()
            }
        },
        modifier = modifier,
    ) { interactionSource, triggerClick ->
        Button(
            onClick = triggerClick,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = bgColor,
                contentColor = contentColor,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
        ) {
            AnimatedContent(
                targetState = isTracking,
                transitionSpec = {
                    (scaleIn(initialScale = 0.8f, animationSpec = tween(200)) + fadeIn(tween(200)))
                        .togetherWith(scaleOut(targetScale = 0.8f, animationSpec = tween(160)) + fadeOut(tween(160)))
                },
                label = "startStopIcon",
            ) { running ->
                Icon(
                    imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (running) "Stop" else idleLabel,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(3.dp))
            AnimatedContent(
                targetState = if (isTracking) "Stop" else idleLabel,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                label = "startStopLabel",
            ) { label ->
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DockActionPill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) Color(0xFF1F2433) else ObsidianInner,
        animationSpec = tween(260),
        label = "pillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) Color(0xFF47506B) else ObsidianBorder,
        animationSpec = tween(260),
        label = "pillBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) SilverWhite else MutedSlate,
        animationSpec = tween(260),
        label = "pillContent",
    )

    BouncyPillButton(onClick = onClick, modifier = modifier) { interactionSource, triggerClick ->
        OutlinedButton(
            onClick = triggerClick,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, borderColor),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = bgColor,
                contentColor = contentColor,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
