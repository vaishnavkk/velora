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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.unit.DpOffset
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
private val SchoolZoneYellow = Color(0xFFFFD60A)
private val SchoolZoneYellowBg = Color(0xFF282104)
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
    appVersion: String = "v1.1.0",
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
    onShowSpeedInPopupChange: (Boolean) -> Unit,
    onOpenLogs: () -> Unit,
    onClearLogs: () -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showLogSheet by remember { mutableStateOf(false) }
    var showPopupMenu by remember { mutableStateOf(false) }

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

    // Auto-hide bottom control dock after 6 s while tracking (paused while log sheet or popup menu is open)
    LaunchedEffect(controlsVisible, state.isTracking, interactionTick, showLogSheet, showPopupMenu) {
        if (controlsVisible && state.isTracking && !showLogSheet && !showPopupMenu) {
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
                    val progressState = animateFloatAsState(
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
                    val inBuffer = isInToleranceBuffer(state)
                    val gpsOff = !state.isGpsEnabled
                    val roadTone = when {
                        gpsOff -> RoadStatusTone.BUFFER_OR_ZONE
                        !state.isTracking -> RoadStatusTone.IDLE
                        state.speedLimitKmh == null -> RoadStatusTone.UNKNOWN_LIMIT
                        state.isOverspeeding -> RoadStatusTone.OVERSPEED
                        state.isSchoolZoneAhead -> RoadStatusTone.SCHOOL_AHEAD
                        inBuffer -> RoadStatusTone.BUFFER_OR_ZONE
                        else -> RoadStatusTone.NORMAL
                    }
                    val roadHeadline = when {
                        gpsOff -> "GPS is Off · Enable Location"
                        !state.isTracking -> "Ready · ${overspeedEvents.size} alerts (3d)"
                        state.speedLimitKmh == null -> "${resolveUnknownStreetName(state)} · Limit Unknown"
                        else -> resolveRoadHeadline(state)
                    }
                    val zoneBannerText = when {
                        !state.isTracking -> null
                        state.isSchoolZoneAhead -> "School Zone Ahead"
                        else -> state.activeZoneAlert
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .offset { burnInOffset },
                        contentAlignment = Alignment.Center,
                    ) {
                        CenterGaugeLayer(
                            speedLimitKmh = state.speedLimitKmh,
                            isOverspeeding = state.isOverspeeding,
                            isSchoolZoneAhead = state.isSchoolZoneAhead,
                            inBuffer = inBuffer,
                            gaugeSize = ringSize,
                            limitFontSize = gaugeLimitFontSize,
                            isLandscape = isLandscape,
                            landscapeGaugeX = landscapeGaugeX,
                            progressState = progressState,
                        )

                        CenterSpeedometerDisplay(
                            displayedSpeed = displayedSpeed,
                            isLandscape = isLandscape,
                            landscapeRightX = landscapeRightX,
                            progressState = progressState,
                        )

                        CenterZoneBannerLayer(
                            alertText = zoneBannerText,
                            isSchoolZoneAhead = state.isSchoolZoneAhead,
                            maxTileWidth = maxTileWidth,
                            isLandscape = isLandscape,
                            landscapeRightX = landscapeRightX,
                            progressState = progressState,
                        )

                        CenterRoadPillLayer(
                            activeState = state.activeState,
                            vehicleClass = state.vehicleClass,
                            headline = roadHeadline,
                            tone = roadTone,
                            gpsOff = gpsOff,
                            maxTileWidth = maxTileWidth,
                            isLandscape = isLandscape,
                            landscapeRightX = landscapeRightX,
                            progressState = progressState,
                            onOpenLocationSettingsClick = onOpenLocationSettingsClick,
                        )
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VeloraControlDock(
                            isTracking = state.isTracking,
                            vehicleClass = state.vehicleClass,
                            hudMirrorMode = state.hudMirrorMode,
                            voiceAlerts = state.voiceAlerts,
                            popupEnabled = state.popupEnabled,
                            showSpeedInPopup = state.showSpeedInPopup,
                            showPopupMenu = showPopupMenu,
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
                            onPopupMenuOpen = {
                                interactionTick++
                                showPopupMenu = true
                            },
                            onPopupMenuDismiss = {
                                interactionTick++
                                showPopupMenu = false
                            },
                            onShowSpeedInPopupChange = { enabled ->
                                interactionTick++
                                onShowSpeedInPopupChange(enabled)
                            },
                            onLogClick = {
                                interactionTick++
                                onOpenLogs()
                                showLogSheet = true
                            },
                        )

                        Text(
                            text = "Velora · $appVersion",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.5.sp,
                            color = WordmarkGray,
                        )
                    }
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
                appVersion = appVersion,
                onClear = onClearLogs,
            )
        }
    }
}

@Composable
private fun CenterGaugeLayer(
    speedLimitKmh: Int?,
    isOverspeeding: Boolean,
    isSchoolZoneAhead: Boolean,
    inBuffer: Boolean,
    gaugeSize: Dp,
    limitFontSize: TextUnit,
    isLandscape: Boolean,
    landscapeGaugeX: Float,
    progressState: State<Float>,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier.graphicsLayer {
            val p = progressState.value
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
            speedLimitKmh = speedLimitKmh,
            isOverspeeding = isOverspeeding,
            isSchoolZoneAhead = isSchoolZoneAhead,
            inBuffer = inBuffer,
            gaugeSize = gaugeSize,
            limitFontSize = limitFontSize,
        )
    }
}

@Composable
private fun CenterSpeedometerDisplay(
    displayedSpeed: Int,
    isLandscape: Boolean,
    landscapeRightX: Float,
    progressState: State<Float>,
) {
    val density = LocalDensity.current
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.graphicsLayer {
            val p = progressState.value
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
}

@Composable
private fun CenterZoneBannerLayer(
    alertText: String?,
    isSchoolZoneAhead: Boolean,
    maxTileWidth: Dp,
    isLandscape: Boolean,
    landscapeRightX: Float,
    progressState: State<Float>,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .widthIn(max = maxTileWidth)
            .graphicsLayer {
                val p = progressState.value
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
            alertText = alertText,
            isSchoolZoneAhead = isSchoolZoneAhead,
        )
    }
}

@Composable
private fun CenterRoadPillLayer(
    activeState: StateCode,
    vehicleClass: VehicleClass,
    headline: String,
    tone: RoadStatusTone,
    gpsOff: Boolean,
    maxTileWidth: Dp,
    isLandscape: Boolean,
    landscapeRightX: Float,
    progressState: State<Float>,
    onOpenLocationSettingsClick: () -> Unit,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .widthIn(max = maxTileWidth)
            .graphicsLayer {
                val p = progressState.value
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
            activeState = activeState,
            vehicleClass = vehicleClass,
            headline = headline,
            tone = tone,
            gpsOff = gpsOff,
            onOpenLocationSettingsClick = onOpenLocationSettingsClick,
        )
    }
}

@Composable
private fun OverspeedLogSheetContent(
    events: List<OverspeedEvent>,
    appVersion: String,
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
            Column {
                Text(
                    text = "Overspeed Log · Last 3 Days",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = SilverWhite,
                )
                Text(
                    text = "Velora $appVersion",
                    fontSize = 11.sp,
                    color = MutedSlate,
                )
            }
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
    speedLimitKmh: Int?,
    isOverspeeding: Boolean,
    isSchoolZoneAhead: Boolean,
    inBuffer: Boolean,
    gaugeSize: Dp,
    limitFontSize: TextUnit,
) {
    val limit = speedLimitKmh
    var retainedLimit by remember { mutableIntStateOf(limit ?: 60) }
    if (limit != null && limit != retainedLimit) {
        SideEffect { retainedLimit = limit }
    }
    val displayLimit = limit ?: retainedLimit

    val ringColor by animateColorAsState(
        targetValue = when {
            isOverspeeding -> SignalCrimson
            isSchoolZoneAhead -> SchoolZoneYellow
            inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "gaugeRingColor",
    )

    val limitNumberColor by animateColorAsState(
        targetValue = when {
            isOverspeeding -> SignalCrimson
            isSchoolZoneAhead -> SchoolZoneYellow
            inBuffer -> AmberAlert
            else -> SilverWhite
        },
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "limitNumberColor",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "overspeedPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isOverspeeding && limit != null) 1.12f else 1.0f,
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
            visible = limit != null && isOverspeeding,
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
private fun ActiveZoneAlertBanner(
    alertText: String?,
    isSchoolZoneAhead: Boolean,
) {
    var lastAlertText by remember { mutableStateOf<String?>(null) }
    if (alertText != null) {
        lastAlertText = alertText
    }
    val displayText = alertText ?: lastAlertText.orEmpty()
    val bannerColor = if (isSchoolZoneAhead) SchoolZoneYellow else ZoneBannerAmber
    val bannerBg = if (isSchoolZoneAhead) SchoolZoneYellowBg else ZoneBannerBg

    AnimatedVisibility(
        visible = alertText != null,
        enter = fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
    ) {
        Surface(
            color = bannerBg,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, bannerColor),
        ) {
            Text(
                text = displayText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = bannerColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

private enum class RoadStatusTone { IDLE, UNKNOWN_LIMIT, NORMAL, BUFFER_OR_ZONE, SCHOOL_AHEAD, OVERSPEED }

@Composable
private fun FlowingRoadContextTile(
    activeState: StateCode,
    vehicleClass: VehicleClass,
    headline: String,
    tone: RoadStatusTone,
    gpsOff: Boolean,
    onOpenLocationSettingsClick: () -> Unit,
) {
    val dotColor by animateColorAsState(
        targetValue = when (tone) {
            RoadStatusTone.IDLE -> NeutralDotGray
            RoadStatusTone.UNKNOWN_LIMIT -> NeutralDotGray
            RoadStatusTone.OVERSPEED -> SignalCrimson
            RoadStatusTone.SCHOOL_AHEAD -> SchoolZoneYellow
            RoadStatusTone.BUFFER_OR_ZONE -> AmberAlert
            RoadStatusTone.NORMAL -> StartEmerald
        },
        animationSpec = tween(240),
        label = "roadStatusDot",
    )

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, if (gpsOff) AmberAlert.copy(alpha = 0.55f) else ObsidianBorder),
        modifier = Modifier.let { mod ->
            if (gpsOff) mod.clickable { onOpenLocationSettingsClick() } else mod
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Surface(
                color = StatePillBg,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = activeState.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SilverWhite,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            AnimatedContent(
                targetState = vehicleClass,
                transitionSpec = {
                    val movingRight = targetState == VehicleClass.TWO_WHEELER &&
                        initialState != VehicleClass.TWO_WHEELER
                    if (movingRight) {
                        (slideInHorizontally(tween(170, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(150)))
                            .togetherWith(
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(120)),
                            )
                    } else {
                        (slideInHorizontally(tween(170, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(150)))
                            .togetherWith(
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(120)),
                            )
                    }
                },
                label = "vehicleChipTransition",
                modifier = Modifier.clipToBounds(),
            ) { modeClass ->
                Surface(
                    color = SegmentedTrack,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.5.dp, ObsidianBorder),
                ) {
                    Text(
                        text = modeClass.shortLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MutedSlate,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(9.dp))

            AnimatedContent(
                targetState = headline,
                contentAlignment = Alignment.CenterStart,
                transitionSpec = {
                    (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(300)))
                        .togetherWith(
                            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(200)),
                        )
                },
                label = "roadNameTransition",
                modifier = Modifier.weight(1f, fill = false),
            ) { roadText ->
                Text(
                    text = roadText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = SilverWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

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
    isTracking: Boolean,
    vehicleClass: VehicleClass,
    hudMirrorMode: Boolean,
    voiceAlerts: Boolean,
    popupEnabled: Boolean,
    showSpeedInPopup: Boolean,
    showPopupMenu: Boolean,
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
    onPopupMenuOpen: () -> Unit,
    onPopupMenuDismiss: () -> Unit,
    onShowSpeedInPopupChange: (Boolean) -> Unit,
    onLogClick: () -> Unit,
) {
    val popupActive = hasOverlayPermission && popupEnabled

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
                    selectedVehicle = vehicleClass,
                    onSelect = { vc ->
                        onInteract()
                        onVehicleClassChange(vc)
                    },
                    modifier = Modifier.weight(1.22f),
                )

                StartStopPillButton(
                    isTracking = isTracking,
                    permissionMode = permissionMode,
                    onClick = {
                        onInteract()
                        if (isTracking) onStopClick() else onStartClick()
                    },
                    modifier = Modifier.weight(0.68f),
                )

                DockPopupPillWithMenu(
                    active = popupActive,
                    menuExpanded = showPopupMenu,
                    showSpeedInPopup = showSpeedInPopup,
                    onClick = {
                        onInteract()
                        onPopupClick()
                    },
                    onLongClick = onPopupMenuOpen,
                    onDismissMenu = onPopupMenuDismiss,
                    onShowSpeedInPopupChange = onShowSpeedInPopupChange,
                    modifier = Modifier.weight(0.50f),
                )

                DockActionPill(
                    label = "Mirror",
                    icon = Icons.Rounded.Flip,
                    active = hudMirrorMode,
                    onClick = {
                        onInteract()
                        onMirrorToggle(!hudMirrorMode)
                    },
                    modifier = Modifier.weight(0.50f),
                )

                DockActionPill(
                    label = "Voice",
                    icon = if (voiceAlerts) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                    active = voiceAlerts,
                    onClick = {
                        onInteract()
                        onVoiceToggle(!voiceAlerts)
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
                    selectedVehicle = vehicleClass,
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
                        isTracking = isTracking,
                        permissionMode = permissionMode,
                        onClick = {
                            onInteract()
                            if (isTracking) onStopClick() else onStartClick()
                        },
                        modifier = Modifier.weight(1.22f),
                    )

                    DockPopupPillWithMenu(
                        active = popupActive,
                        menuExpanded = showPopupMenu,
                        showSpeedInPopup = showSpeedInPopup,
                        onClick = {
                            onInteract()
                            onPopupClick()
                        },
                        onLongClick = onPopupMenuOpen,
                        onDismissMenu = onPopupMenuDismiss,
                        onShowSpeedInPopupChange = onShowSpeedInPopupChange,
                        modifier = Modifier.weight(0.84f),
                    )

                    DockActionPill(
                        label = "Mirror",
                        icon = Icons.Rounded.Flip,
                        active = hudMirrorMode,
                        onClick = {
                            onInteract()
                            onMirrorToggle(!hudMirrorMode)
                        },
                        modifier = Modifier.weight(0.84f),
                    )

                    DockActionPill(
                        label = "Voice",
                        icon = if (voiceAlerts) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        active = voiceAlerts,
                        onClick = {
                            onInteract()
                            onVoiceToggle(!voiceAlerts)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockPopupPillWithMenu(
    active: Boolean,
    menuExpanded: Boolean,
    showSpeedInPopup: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDismissMenu: () -> Unit,
    onShowSpeedInPopupChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) Color(0xFF1F2433) else ObsidianInner,
        animationSpec = tween(260),
        label = "popupPillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) Color(0xFF47506B) else ObsidianBorder,
        animationSpec = tween(260),
        label = "popupPillBorder",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) SilverWhite else MutedSlate,
        animationSpec = tween(260),
        label = "popupPillContent",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "popupPillScale",
    )
    val haptic = LocalHapticFeedback.current

    Box(modifier = modifier) {
        Surface(
            color = bgColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = "Popup",
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "Popup",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
            offset = DpOffset(x = 0.dp, y = (-8).dp),
            containerColor = Color(0xFF141720),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFF2A2F40)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .width(248.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onShowSpeedInPopupChange(!showSpeedInPopup)
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Show speedometer",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SilverWhite,
                    )
                    Text(
                        text = "Live km/h below speed limit",
                        fontSize = 11.sp,
                        color = MutedSlate,
                    )
                }
                Switch(
                    checked = showSpeedInPopup,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onShowSpeedInPopupChange(enabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF0C0D12),
                        checkedTrackColor = SilverWhite,
                        uncheckedThumbColor = MutedSlate,
                        uncheckedTrackColor = SegmentedTrack,
                        uncheckedBorderColor = ObsidianBorder,
                    ),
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
