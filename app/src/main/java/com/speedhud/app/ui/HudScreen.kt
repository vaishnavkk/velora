package com.speedhud.app.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.platform.LocalContext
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
import com.speedhud.app.data.model.VehicleClass
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val PureBlack = Color(0xFF000000)
private val ObsidianSurface = Color(0xFF12141C)
private val ObsidianInner = Color(0xFF0E1017)
private val SegmentedTrack = Color(0xFF1A1D28)
private val CalmRingGray = Color(0xFF262B3A)
private val ObsidianBorder = Color(0xFF262A38)
private val StatePillBg = Color(0xFF1F2433)

private val SilverWhite = Color(0xFFF5F7FA)
private val SignalCrimson = Color(0xFFFF2D2D)
private val AlertRed = Color(0xFFFF3B30)
private val StopCrimson = Color(0xFFE11D2E)
private val StartEmerald = Color(0xFF22C55E)
private val AmberAlert = Color(0xFFFF9F0A)
private val NeutralDotGray = Color(0xFF6B7280)
private val MutedSlate = Color(0xFF8E95A8)
private val WordmarkGray = Color(0xFF4A5060)
private val ParkedDimGray = Color(0xFF3E4352)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HudScreen(
    state: DrivingHudState,
    overspeedEvents: List<OverspeedEvent>,
    hasLocationPermission: Boolean,
    hasOverlayPermission: Boolean,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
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

    val clockFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var clockText by remember { mutableStateOf(clockFormatter.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = clockFormatter.format(Date())
            delay(1_000L)
        }
    }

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
        val availableHeight = maxHeight

        // Subtle VELORA micro-wordmark visible only when controls are shown
        AnimatedVisibility(
            visible = controlsVisible && !state.isParked,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (isLandscape) 8.dp else 14.dp),
        ) {
            Text(
                text = "VELORA",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 4.sp,
                color = WordmarkGray,
            )
        }

        // Smooth parked vs active driving crossfade
        Crossfade(
            targetState = state.isParked,
            animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
            label = "parkedCrossfade",
            modifier = Modifier.fillMaxSize(),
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
                } else if (isLandscape) {
                    val ringSize = (availableHeight * 0.58f).coerceIn(176.dp, 224.dp)
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset { burnInOffset }
                            .fillMaxWidth()
                            .padding(horizontal = 36.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VeloraSpeedGauge(
                            state = state,
                            clockText = clockText,
                            gaugeSize = ringSize,
                            limitFontSize = 76.sp,
                            clockFontSize = 56.sp,
                            compassCardinalFontSize = 44.sp,
                        )

                        Spacer(modifier = Modifier.width(36.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .animateContentSize(),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            LiveSpeedReadout(
                                currentSpeedKmh = state.currentSpeedKmh,
                                speedFontSize = 46.sp,
                                alignCenter = false,
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            FlowingRoadContextTile(
                                state = state,
                                logCount = overspeedEvents.size,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset { burnInOffset }
                            .padding(horizontal = 20.dp)
                            .animateContentSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        VeloraSpeedGauge(
                            state = state,
                            clockText = clockText,
                            gaugeSize = 252.dp,
                            limitFontSize = 94.sp,
                            clockFontSize = 68.sp,
                            compassCardinalFontSize = 54.sp,
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        LiveSpeedReadout(
                            currentSpeedKmh = state.currentSpeedKmh,
                            speedFontSize = 46.sp,
                            alignCenter = true,
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        FlowingRoadContextTile(
                            state = state,
                            logCount = overspeedEvents.size,
                        )
                    }
                }
            }
        }

        // Sleek Auto-Hiding Bottom Control Dock
        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeIn(tween(260)) +
                scaleIn(initialScale = 0.96f, animationSpec = tween(260)),
            exit = slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it / 3 } +
                fadeOut(tween(220)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = if (isLandscape) 10.dp else 16.dp),
        ) {
            VeloraControlDock(
                state = state,
                isLandscape = isLandscape,
                hasLocationPermission = hasLocationPermission,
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

private enum class GaugeDisplayMode {
    CIRCLE_PAGER,
    KNOWN_LIMIT,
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
    val dirTracker = remember { intArrayOf(sanitized, 1) }
    if (sanitized != dirTracker[0]) {
        dirTracker[1] = if (sanitized >= dirTracker[0]) 1 else -1
        dirTracker[0] = sanitized
    }
    val isIncreasing = dirTracker[1] >= 0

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

@Composable
private fun rememberCompassHeadingDegrees(
    state: DrivingHudState,
    active: Boolean,
): Float {
    val context = LocalContext.current
    var sensorAzimuth by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, active) {
        if (!active) {
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensorManager == null || rotationSensor == null) {
            return@DisposableEffect onDispose { }
        }

        val rotationMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                val deg = ((Math.toDegrees(orientation[0].toDouble()).toFloat() % 360f) + 360f) % 360f
                sensorAzimuth = deg
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    val rawHeading = if (state.isTracking && state.currentSpeedKmh >= 8 && state.bearingDegrees != null) {
        ((state.bearingDegrees % 360f) + 360f) % 360f
    } else {
        sensorAzimuth
    }

    val unwrappedHolder = remember { floatArrayOf(rawHeading) }
    val delta = ((rawHeading - unwrappedHolder[0] + 540f) % 360f) - 180f
    unwrappedHolder[0] += delta

    val animatedHeading by animateFloatAsState(
        targetValue = unwrappedHolder[0],
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f),
        label = "compassHeading",
    )
    return animatedHeading
}

@Composable
private fun VeloraSpeedGauge(
    state: DrivingHudState,
    clockText: String,
    gaugeSize: Dp,
    limitFontSize: TextUnit,
    clockFontSize: TextUnit,
    compassCardinalFontSize: TextUnit,
) {
    val limit = state.speedLimitKmh
    val displayMode = if (state.isTracking && limit != null) {
        GaugeDisplayMode.KNOWN_LIMIT
    } else {
        GaugeDisplayMode.CIRCLE_PAGER
    }
    val inBuffer = isInToleranceBuffer(state)

    val ringStrokeDp by animateDpAsState(
        targetValue = when {
            !state.isTracking -> 10.dp
            limit == null -> 11.dp
            else -> 13.dp
        },
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "ringStrokeWidth",
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            displayMode == GaugeDisplayMode.CIRCLE_PAGER -> CalmRingGray
            state.isOverspeeding -> SignalCrimson
            state.isSpecialZone || inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "gaugeRingColor",
    )

    val limitNumberColor by animateColorAsState(
        targetValue = when {
            state.isOverspeeding -> SignalCrimson
            state.isSpecialZone || inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "limitNumberColor",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "overspeedPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (state.isOverspeeding && displayMode == GaugeDisplayMode.KNOWN_LIMIT) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "badgePulse",
    )

    val pagerState = rememberPagerState(initialPage = 0) { 2 }
    val compassActive = displayMode == GaugeDisplayMode.CIRCLE_PAGER && pagerState.currentPage == 1
    val compassHeading = rememberCompassHeadingDegrees(state = state, active = compassActive)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(gaugeSize),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = ringStrokeDp.toPx()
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

        AnimatedContent(
            targetState = displayMode,
            transitionSpec = {
                fadeIn(tween(240, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(tween(240, easing = FastOutSlowInEasing)))
            },
            label = "gaugeModeTransition",
        ) { mode ->
            when (mode) {
                GaugeDisplayMode.CIRCLE_PAGER -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            if (page == 0) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = clockText,
                                            style = TextStyle(
                                                fontSize = clockFontSize,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                fontFeatureSettings = "tnum",
                                                textAlign = TextAlign.Center,
                                            ),
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = if (state.isTracking) "NO LIMIT" else "READY",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 3.sp,
                                            color = MutedSlate,
                                        )
                                    }
                                }
                            } else {
                                CompassCirclePage(
                                    headingDegrees = compassHeading,
                                    cardinalFontSize = compassCardinalFontSize,
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 24.dp),
                        ) {
                            repeat(2) { dotIdx ->
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (pagerState.currentPage == dotIdx) SilverWhite else WordmarkGray,
                                        ),
                                )
                            }
                        }
                    }
                }

                GaugeDisplayMode.KNOWN_LIMIT -> {
                    NumberFlowText(
                        value = limit ?: 0,
                        fontSize = limitFontSize,
                        color = limitNumberColor,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = displayMode == GaugeDisplayMode.KNOWN_LIMIT &&
                (state.isOverspeeding || state.isSpecialZone),
            enter = scaleIn(
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
            ) + fadeIn(tween(200)),
            exit = scaleOut(tween(180)) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-10).dp, y = (-10).dp)
                .graphicsLayer {
                    val s = if (state.isOverspeeding) pulseScale else 1f
                    scaleX = s
                    scaleY = s
                },
        ) {
            WarningTriangleBadge(
                color = if (state.isOverspeeding) SignalCrimson else AmberAlert,
                modifier = Modifier.size(44.dp),
            )
        }
    }
}

@Composable
private fun CompassCirclePage(
    headingDegrees: Float,
    cardinalFontSize: TextUnit,
) {
    val normalized = (((headingDegrees % 360f) + 360f) % 360f)
    val cardinals = remember { listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW") }
    val cardinal = cardinals[((normalized + 22.5f) / 45f).toInt() % 8]
    val degreesLabel = String.format(Locale.US, "%03d°", normalized.roundToInt() % 360)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val pointerRadius = (size.minDimension / 2f) - 20.dp.toPx()
            val rad = Math.toRadians((normalized - 90f).toDouble())
            val px = cx + (pointerRadius * cos(rad)).toFloat()
            val py = cy + (pointerRadius * sin(rad)).toFloat()

            val perpRad = rad + Math.PI / 2.0
            val tipR = pointerRadius + 9.dp.toPx()
            val baseR = pointerRadius - 6.dp.toPx()
            val halfW = 6.dp.toPx()
            val tipX = cx + (tipR * cos(rad)).toFloat()
            val tipY = cy + (tipR * sin(rad)).toFloat()
            val baseCx = cx + (baseR * cos(rad)).toFloat()
            val baseCy = cy + (baseR * sin(rad)).toFloat()
            val leftX = baseCx + (halfW * cos(perpRad)).toFloat()
            val leftY = baseCy + (halfW * sin(perpRad)).toFloat()
            val rightX = baseCx - (halfW * cos(perpRad)).toFloat()
            val rightY = baseCy - (halfW * sin(perpRad)).toFloat()

            val pointerPath = Path().apply {
                moveTo(tipX, tipY)
                lineTo(leftX, leftY)
                lineTo(rightX, rightY)
                close()
            }
            drawPath(path = pointerPath, color = SignalCrimson)

            drawCircle(
                color = SilverWhite.copy(alpha = 0.7f),
                radius = 3.dp.toPx(),
                center = Offset(px, py),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = cardinal,
                style = TextStyle(
                    fontSize = cardinalFontSize,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = degreesLabel,
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MutedSlate,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center,
                ),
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

@Composable
private fun LiveSpeedReadout(
    currentSpeedKmh: Int,
    speedFontSize: TextUnit,
    alignCenter: Boolean,
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (alignCenter) Arrangement.Center else Arrangement.Start,
    ) {
        NumberFlowText(
            value = currentSpeedKmh,
            fontSize = speedFontSize,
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
}

private enum class RoadStatusTone { IDLE, UNKNOWN_LIMIT, NORMAL, BUFFER_OR_ZONE, OVERSPEED }

@Composable
private fun FlowingRoadContextTile(
    state: DrivingHudState,
    logCount: Int,
) {
    val inBuffer = isInToleranceBuffer(state)
    val tone = when {
        !state.isTracking -> RoadStatusTone.IDLE
        state.speedLimitKmh == null -> RoadStatusTone.UNKNOWN_LIMIT
        state.isOverspeeding -> RoadStatusTone.OVERSPEED
        state.isSpecialZone || inBuffer -> RoadStatusTone.BUFFER_OR_ZONE
        else -> RoadStatusTone.NORMAL
    }
    val displayLabel = when {
        !state.isTracking -> "Ready · $logCount alerts (3d)"
        state.speedLimitKmh == null -> "${resolveUnknownStreetName(state)} · Limit Unknown"
        else -> resolveRoadHeadline(state)
    }

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ),
    ) {
        AnimatedContent(
            targetState = Triple(state.activeState, displayLabel, tone),
            transitionSpec = {
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(200)),
                    )
            },
            label = "roadTileTransition",
        ) { (code, label, statusTone) ->
            val dotColor by animateColorAsState(
                targetValue = when (statusTone) {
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
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Surface(
                    color = StatePillBg,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = code.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SilverWhite,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = SilverWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                Spacer(modifier = Modifier.width(10.dp))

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
private fun VeloraControlDock(
    state: DrivingHudState,
    isLandscape: Boolean,
    hasLocationPermission: Boolean,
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
                    hasLocationPermission = hasLocationPermission,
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
                        hasLocationPermission = hasLocationPermission,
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
    hasLocationPermission: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (isTracking) StopCrimson else StartEmerald,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "startStopBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isTracking) Color.White else Color(0xFF06120B),
        animationSpec = tween(260),
        label = "startStopContent",
    )

    BouncyPillButton(onClick = onClick, modifier = modifier) { interactionSource, triggerClick ->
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
                    contentDescription = if (running) "Stop" else if (hasLocationPermission) "Start HUD" else "Start HUD",
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(3.dp))
            AnimatedContent(
                targetState = isTracking,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
                label = "startStopLabel",
            ) { running ->
                Text(
                    text = if (running) "Stop" else "Start HUD",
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
