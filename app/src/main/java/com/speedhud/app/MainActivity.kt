package com.speedhud.app

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.speedhud.app.data.PreferencesRepository
import com.speedhud.app.data.RulesRepository
import com.speedhud.app.domain.SpeedLimitEngine
import com.speedhud.app.service.DrivingLocationService
import com.speedhud.app.ui.HudScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var engine: SpeedLimitEngine
    private var overlayPermissionState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureHudWindow()

        preferencesRepository = PreferencesRepository(applicationContext)
        val rules = RulesRepository(applicationContext).loadRules()
        engine = SpeedLimitEngine(rules)
        overlayPermissionState.value = Settings.canDrawOverlays(this)
        maybeDispatchDebugSim(intent)

        setContent {
            val hudState by DrivingLocationService.hudState.collectAsState()
            val overspeedEvents by DrivingLocationService.overspeedEvents.collectAsState()
            val prefs by preferencesRepository.preferencesFlow.collectAsState(initial = null)
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                scope.launch(Dispatchers.IO) {
                    DrivingLocationService.refreshLogs(applicationContext)
                }
            }

            var hasLocationPermission by remember {
                mutableStateOf(checkLocationPermission())
            }
            val hasOverlayPermission by overlayPermissionState

            LaunchedEffect(prefs) {
                prefs?.let { DrivingLocationService.syncPreferencesPreview(it, engine) }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) { results ->
                val fineGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
                val coarseGranted = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                hasLocationPermission = fineGranted || coarseGranted || checkLocationPermission()
                if (hasLocationPermission) {
                    DrivingLocationService.start(this@MainActivity)
                }
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                HudScreen(
                    state = hudState,
                    overspeedEvents = overspeedEvents,
                    hasLocationPermission = hasLocationPermission,
                    hasOverlayPermission = hasOverlayPermission,
                    onStartClick = {
                        hasLocationPermission = checkLocationPermission()
                        if (hasLocationPermission) {
                            DrivingLocationService.start(this@MainActivity)
                        } else {
                            permissionLauncher.launch(requiredPermissions())
                        }
                    },
                    onStopClick = {
                        DrivingLocationService.stop(this@MainActivity)
                    },
                    onVehicleClassChange = { vc ->
                        scope.launch { preferencesRepository.setVehicleClass(vc) }
                    },
                    onMirrorToggle = { enabled ->
                        scope.launch { preferencesRepository.setHudMirrorMode(enabled) }
                    },
                    onVoiceToggle = { enabled ->
                        scope.launch { preferencesRepository.setVoiceAlerts(enabled) }
                    },
                    onPopupClick = {
                        if (!Settings.canDrawOverlays(this@MainActivity)) {
                            val settingsIntent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName"),
                            )
                            startActivity(settingsIntent)
                        } else {
                            scope.launch {
                                preferencesRepository.setPopupEnabled(!hudState.popupEnabled)
                            }
                        }
                    },
                    onOpenLogs = {
                        scope.launch(Dispatchers.IO) {
                            DrivingLocationService.refreshLogs(applicationContext)
                        }
                    },
                    onClearLogs = {
                        scope.launch(Dispatchers.IO) {
                            DrivingLocationService.clearLogs(applicationContext)
                        }
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        DrivingLocationService.notifyForegroundChanged(applicationContext, true)
    }

    override fun onResume() {
        super.onResume()
        overlayPermissionState.value = Settings.canDrawOverlays(this)
    }

    override fun onStop() {
        DrivingLocationService.notifyForegroundChanged(applicationContext, false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        maybeDispatchDebugSim(intent)
    }

    private fun maybeDispatchDebugSim(intent: Intent?) {
        val isDebug = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebug || intent?.action != DrivingLocationService.ACTION_SIMULATE_FIX) return
        val serviceIntent = Intent(this, DrivingLocationService::class.java).apply {
            action = DrivingLocationService.ACTION_SIMULATE_FIX
            intent.extras?.let(::putExtras)
        }
        startService(serviceIntent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    @Suppress("DEPRECATION")
    private fun configureHudWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun checkLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requiredPermissions(): Array<String> {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }
        return perms.toTypedArray()
    }
}
