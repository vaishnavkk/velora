package com.speedhud.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.speedhud.app.MainActivity
import com.speedhud.app.R
import com.speedhud.app.data.OfflineSqliteRoadRepository
import com.speedhud.app.data.OverpassRoadLookupRepository
import com.speedhud.app.data.OverspeedEpisodeTracker
import com.speedhud.app.data.OverspeedLogRepository
import com.speedhud.app.data.PreferencesRepository
import com.speedhud.app.data.RoadLookupRepository
import com.speedhud.app.data.RulesRepository
import com.speedhud.app.data.UserHudPreferences
import com.speedhud.app.data.model.DrivingHudState
import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.OverspeedEvent
import com.speedhud.app.data.model.RegionPreference
import com.speedhud.app.data.model.RoadCategory
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.domain.LiveSpeedProcessor
import com.speedhud.app.domain.ParkedStateTracker
import com.speedhud.app.domain.PredictorFix
import com.speedhud.app.domain.RoadChangeDebouncer
import com.speedhud.app.domain.SchoolPrediction
import com.speedhud.app.domain.SchoolZonePredictor
import com.speedhud.app.domain.SpeedFixSample
import com.speedhud.app.domain.SpeedLimitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Locale

class DrivingLocationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var roadRepo: RoadLookupRepository
    private lateinit var engine: SpeedLimitEngine
    private lateinit var overspeedLogRepository: OverspeedLogRepository
    private val isDebug: Boolean by lazy {
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    private val parkedTracker = ParkedStateTracker()
    private val overspeedTracker = OverspeedEpisodeTracker()
    private val speedProcessor = LiveSpeedProcessor()
    private val roadDebouncer = RoadChangeDebouncer()
    private val schoolPredictor = SchoolZonePredictor()

    private var currentPrefs = UserHudPreferences()
    private var lastLocation: Location? = null
    private var lastLiveSpeedLocation: Location? = null
    private var lookupJob: Job? = null
    private var watchdogJob: Job? = null
    private var offlineRoadRepo: OfflineSqliteRoadRepository? = null
    private var lastOsmRoadContext: OsmRoadContext? = null
    private var lastLookupFailed: Boolean = false
    private var currentLiveSpeedKmh: Int = 0
    private var isLocationUpdatesActive: Boolean = false
    private var isFallbackLocationActive: Boolean = false
    private var lastFusedFixElapsedMs: Long = 0L
    private var lastStartId: Int = 0

    @Volatile
    private var isServiceDestroyed: Boolean = false

    private var lastAlertBeepMs: Long = 0L
    private var lastSpokenLimitKmh: Int? = null
    private var lastSpokenSpecialZone: Boolean = false
    private var wasSchoolZoneAhead: Boolean = false
    private var currentSchoolPrediction: SchoolPrediction = SchoolPrediction(isSchoolZoneAhead = false)
    private val spokenSchoolCooldowns = HashMap<Long, Long>()
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var toneGenerator: ToneGenerator? = null
    private var debugSimReceiver: BroadcastReceiver? = null
    private var gpsProviderReceiver: BroadcastReceiver? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (!hasLocationPermission()) {
                stopTrackingAndCleanup("Location permission revoked")
                return
            }
            lastFusedFixElapsedMs = SystemClock.elapsedRealtime()
            stopFallbackLocationUpdates()
            val fixes = result.locations.ifEmpty { listOfNotNull(result.lastLocation) }
            for (location in fixes) {
                handleLocationUpdate(location)
            }
        }
    }

    private val fallbackLocationListener = LocationListener { location ->
        if (!hasLocationPermission()) {
            stopTrackingAndCleanup("Location permission revoked")
            return@LocationListener
        }
        handleLocationUpdate(location)
    }

    override fun onCreate() {
        super.onCreate()
        activeServiceRef = WeakReference(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        preferencesRepository = PreferencesRepository(applicationContext)
        offlineRoadRepo = OfflineSqliteRoadRepository(applicationContext).also {
            roadRepo = it
        }
        val rules = RulesRepository(applicationContext).loadRules()
        engine = SpeedLimitEngine(rules)
        overspeedLogRepository = OverspeedLogRepository(applicationContext)
        serviceScope.launch(Dispatchers.IO) {
            _overspeedEvents.value = overspeedLogRepository.loadEvents()
        }

        initAudioAndTts()
        createNotificationChannel()
        observePreferences()
        observeHudStateForPopup()
        registerGpsProviderReceiver()
        registerDebugSimReceiverIfDebug()
        syncGpsAvailability(this)
    }

    private fun registerGpsProviderReceiver() {
        if (gpsProviderReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                syncGpsAvailability(this@DrivingLocationService)
            }
        }
        gpsProviderReceiver = receiver
        val filter = IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                addAction(LocationManager.MODE_CHANGED_ACTION)
            }
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun observeHudStateForPopup() {
        serviceScope.launch(Dispatchers.Main.immediate) {
            hudState.collect { state ->
                if (!isAppInForeground && state.isTracking && !state.isParked &&
                    currentPrefs.popupEnabled && Settings.canDrawOverlays(this@DrivingLocationService)
                ) {
                    if (isDebug) {
                        Log.d(
                            "VeloraPopup",
                            "bg update: speed=${state.currentSpeedKmh}, limit=${state.speedLimitKmh}, showSpeed=${currentPrefs.showSpeedInPopup}",
                        )
                    }
                    OverlayPopupManager.showOrUpdate(
                        context = this@DrivingLocationService,
                        state = state,
                        showSpeedInPopup = currentPrefs.showSpeedInPopup,
                    )
                } else {
                    OverlayPopupManager.hide(this@DrivingLocationService)
                }
            }
        }
    }

    private fun registerDebugSimReceiverIfDebug() {
        if (!isDebug || debugSimReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == ACTION_SIMULATE_FIX) {
                    handleSimulatedFixIntent(intent)
                }
            }
        }
        debugSimReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(ACTION_SIMULATE_FIX),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        when (intent?.action) {
            ACTION_STOP -> {
                stopTrackingAndCleanup()
                return START_NOT_STICKY
            }
            ACTION_SYNC_POPUP -> {
                syncOverlayPopup()
                return START_STICKY
            }
            ACTION_SIMULATE_FIX -> if (isDebug) {
                handleSimulatedFixIntent(intent)
                return START_NOT_STICKY
            }
        }

        if (!hasLocationPermission()) {
            _hudState.update {
                it.copy(
                    isTracking = false,
                    statusMessage = "Location permission required",
                )
            }
            stopSelfResult(lastStartId)
            return START_NOT_STICKY
        }

        val wasTracking = _hudState.value.isTracking
        parkedTracker.reset()
        if (!wasTracking) {
            lastOsmRoadContext = null
            lastLocation = null
            lastLiveSpeedLocation = null
            lastLookupFailed = false
            currentLiveSpeedKmh = 0
            lastSpokenLimitKmh = null
            lastSpokenSpecialZone = false
            wasSchoolZoneAhead = false
            currentSchoolPrediction = SchoolPrediction(isSchoolZoneAhead = false)
            spokenSchoolCooldowns.clear()
            speedProcessor.reset()
            roadDebouncer.reset()
            schoolPredictor.reset()
        }
        try {
            startInForeground(buildNotification("Monitoring road speed limit"))
        } catch (se: SecurityException) {
            stopTrackingAndCleanup("Location permission required")
            return START_NOT_STICKY
        } catch (e: Exception) {
            stopTrackingAndCleanup("Unable to start HUD service")
            return START_NOT_STICKY
        }

        val gpsEnabled = isLocationServicesEnabled(this)
        _hudState.update {
            it.copy(
                isTracking = true,
                isParked = false,
                isGpsEnabled = gpsEnabled,
                currentSpeedKmh = if (wasTracking) it.currentSpeedKmh else 0,
                speedLimitKmh = if (wasTracking) it.speedLimitKmh else null,
                alertThresholdKmh = if (wasTracking) it.alertThresholdKmh else null,
                isOverspeeding = if (wasTracking) it.isOverspeeding else false,
                isSpecialZone = if (wasTracking) it.isSpecialZone else false,
                activeZoneAlert = if (wasTracking) it.activeZoneAlert else null,
                roadCategory = if (wasTracking) it.roadCategory else RoadCategory.UNKNOWN,
                roadName = if (wasTracking) it.roadName else "Acquiring GPS...",
                statusMessage = if (gpsEnabled) "Acquiring GPS signal..." else "GPS is Off · Enable Location",
            )
        }
        startLocationUpdates(forceRestart = !wasTracking)
        syncOverlayPopup()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        val keepPopupAlive = _hudState.value.isTracking && currentPrefs.popupEnabled
        if (keepPopupAlive) {
            isAppInForeground = false
            syncOverlayPopup()
        } else {
            stopTrackingAndCleanup()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        if (activeServiceRef.get() === this) {
            activeServiceRef = WeakReference(null)
        }
        isLocationUpdatesActive = false
        stopSilenceWatchdog()
        stopFallbackLocationUpdates()
        flushActiveOverspeedEpisodeAsync()
        runCatching { OverlayPopupManager.destroy(this) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        debugSimReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        debugSimReceiver = null
        gpsProviderReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        gpsProviderReceiver = null
        lookupJob?.cancel()
        lookupJob = null
        runCatching { offlineRoadRepo?.close() }
        offlineRoadRepo = null
        lastOsmRoadContext = null
        lastLocation = null
        lastLiveSpeedLocation = null
        currentLiveSpeedKmh = 0
        parkedTracker.reset()
        overspeedTracker.reset()
        speedProcessor.reset()
        roadDebouncer.reset()
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancelAll()
        }
        runCatching {
            tts?.stop()
            tts?.shutdown()
            tts = null
            ttsReady = false
        }
        runCatching {
            toneGenerator?.release()
            toneGenerator = null
        }
        serviceScope.cancel()
        _hudState.update {
            it.copy(
                isTracking = false,
                isParked = false,
                currentSpeedKmh = 0,
                isOverspeeding = false,
                activeZoneAlert = null,
                statusMessage = "Ready",
            )
        }
        super.onDestroy()
    }

    private fun initAudioAndTts() {
        runCatching {
            tts = TextToSpeech(applicationContext) { status ->
                if (isServiceDestroyed) {
                    runCatching { tts?.shutdown() }
                    tts = null
                    ttsReady = false
                    return@TextToSpeech
                }
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale("en", "IN"))
                    ttsReady = result != null &&
                        result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
        }
        runCatching {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
        }
    }

    private fun observePreferences() {
        serviceScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                val vehicleChanged = prefs.vehicleClass != currentPrefs.vehicleClass
                currentPrefs = prefs
                recomputeHudState(
                    location = lastLocation,
                    roadInfo = lastOsmRoadContext,
                    lookupError = null,
                    retainPreviousLimitOnError = lastLookupFailed && lastOsmRoadContext == null,
                )
                if (vehicleChanged && isDebug) {
                    Log.d(
                        "VeloraMode",
                        "Vehicle mode switched to ${prefs.vehicleClass}, limit=${_hudState.value.speedLimitKmh}",
                    )
                }
                syncOverlayPopup()
            }
        }
    }

    private fun startInForeground(notification: Notification) {
        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            foregroundType,
        )
    }

    private fun startLocationUpdates(forceRestart: Boolean = false) {
        if (isLocationUpdatesActive && !forceRestart) return
        if (!hasLocationPermission()) {
            stopTrackingAndCleanup("Location permission required")
            return
        }
        if (forceRestart && isLocationUpdatesActive) {
            runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
            isLocationUpdatesActive = false
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, GPS_INTERVAL_MS)
            .setMinUpdateIntervalMillis(MIN_GPS_INTERVAL_MS)
            .setMaxUpdateDelayMillis(0L)
            .setMinUpdateDistanceMeters(0f)
            .setWaitForAccurateLocation(false)
            .build()

        try {
            lastFusedFixElapsedMs = SystemClock.elapsedRealtime()
            fusedLocationClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper(),
            )
            isLocationUpdatesActive = true
            startSilenceWatchdog()
        } catch (se: SecurityException) {
            isLocationUpdatesActive = false
            stopTrackingAndCleanup("Location permission revoked")
        } catch (err: Exception) {
            isLocationUpdatesActive = false
            stopTrackingAndCleanup("Location error: ${err.message ?: "unavailable"}")
        }
    }

    private fun startSilenceWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive && _hudState.value.isTracking) {
                delay(WATCHDOG_CHECK_INTERVAL_MS)
                if (!_hudState.value.isTracking || parkedTracker.isParked) continue
                val silenceMs = SystemClock.elapsedRealtime() - lastFusedFixElapsedMs
                if (silenceMs > FUSED_SILENCE_TIMEOUT_MS && !isFallbackLocationActive) {
                    startFallbackLocationUpdates()
                }
            }
        }
    }

    private fun stopSilenceWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun startFallbackLocationUpdates() {
        if (isFallbackLocationActive || !hasLocationPermission()) return
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        var registered = false
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (!runCatching { lm.allProviders.contains(provider) }.getOrDefault(false)) continue
            try {
                lm.requestLocationUpdates(
                    provider,
                    GPS_INTERVAL_MS,
                    0f,
                    fallbackLocationListener,
                    Looper.getMainLooper(),
                )
                registered = true
            } catch (_: SecurityException) {
            } catch (_: Throwable) {
            }
        }
        isFallbackLocationActive = registered
    }

    private fun stopFallbackLocationUpdates() {
        if (!isFallbackLocationActive) return
        isFallbackLocationActive = false
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        runCatching { lm.removeUpdates(fallbackLocationListener) }
    }

    private fun handleLocationUpdate(
        location: Location,
        nowMs: Long = System.currentTimeMillis(),
        fastSim: Boolean = false,
    ) {
        if (!_hudState.value.isTracking) return

        val fixTimeMs = if (location.time > 0L) location.time else nowMs
        val fixElapsedNanos = if (location.elapsedRealtimeNanos > 0L) {
            location.elapsedRealtimeNanos
        } else {
            SystemClock.elapsedRealtimeNanos()
        }
        val sample = SpeedFixSample(
            latitude = location.latitude,
            longitude = location.longitude,
            timeMs = fixTimeMs,
            hasSpeed = location.hasSpeed(),
            speedMps = location.speed,
            hasAccuracy = location.hasAccuracy(),
            accuracyMeters = location.accuracy,
            elapsedRealtimeNanos = fixElapsedNanos,
        )
        val prevDistanceMeters = lastLiveSpeedLocation?.distanceTo(location)?.toDouble()
        val speedEval = speedProcessor.process(sample, prevDistanceMeters)

        if (isDebug) {
            Log.d(
                "VeloraSpeed",
                "provider=${location.provider} lat=${location.latitude} lon=${location.longitude} " +
                    "acc=${if (location.hasAccuracy()) location.accuracy else -1f} " +
                    "hasSpeed=${location.hasSpeed()} speed=${location.speed} " +
                    "elapsedMs=${fixElapsedNanos / 1_000_000L} computedKmh=${speedEval.speedKmh} " +
                    "rejected=${speedEval.rejectedReason ?: "none"}",
            )
        }

        if (!speedEval.acceptedForSpeed) {
            return
        }

        if (speedEval.rejectedReason == null) {
            lastLiveSpeedLocation = location
        }
        lastLocation = location
        val speedKmh = speedEval.speedKmh
        currentLiveSpeedKmh = speedKmh
        val justResumedFromPark = parkedTracker.update(
            speedKmh = speedKmh,
            latitude = location.latitude,
            longitude = location.longitude,
            nowMs = nowMs,
        )

        if (parkedTracker.isParked || speedKmh < BEARING_MIN_SPEED_KMH) {
            currentSchoolPrediction = SchoolPrediction(isSchoolZoneAhead = false)
        }

        recomputeHudState(
            location = location,
            roadInfo = lastOsmRoadContext,
            lookupError = if (lastLookupFailed) "Network unavailable" else null,
            retainPreviousLimitOnError = lastLookupFailed,
        )

        // Pause road lookups while parked or when GPS accuracy > 50 m
        if (parkedTracker.isParked || !speedEval.acceptedForRoadMatching) {
            return
        }

        val shouldQuery = fastSim ||
            (lookupJob == null || lookupJob?.isActive == false) ||
            justResumedFromPark
        if (shouldQuery) {
            if (justResumedFromPark) {
                lookupJob?.cancel()
            }
            lookupJob = serviceScope.launch {
                val bearing = if (speedKmh >= BEARING_MIN_SPEED_KMH && location.hasBearing()) {
                    location.bearing
                } else {
                    null
                }
                val roadResult: Result<OsmRoadContext?> = try {
                    var roadContext = if (fastSim && isDebug) {
                        virtualRouteFallback(location.latitude, location.longitude, bearing)
                    } else {
                        roadRepo.lookupRoad(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            bearingDegrees = bearing,
                        )
                    }
                    if (roadContext == null && isDebug && location.provider == VIRTUAL_PROVIDER) {
                        roadContext = virtualRouteFallback(location.latitude, location.longitude, bearing)
                    }
                    Result.success(roadContext)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    Result.failure(err)
                }

                val offlineRepo = roadRepo as? OfflineSqliteRoadRepository
                val lookaheadRadius = schoolPredictor.currentLookaheadMeters(speedKmh / 3.6) + 15.0
                val nearbySchools = if (offlineRepo != null && !parkedTracker.isParked && speedKmh >= BEARING_MIN_SPEED_KMH) {
                    withContext(Dispatchers.IO) {
                        offlineRepo.findNearbySchools(
                            lat = location.latitude,
                            lon = location.longitude,
                            radiusMeters = lookaheadRadius,
                        )
                    }
                } else {
                    emptyList()
                }
                val fixSample = PredictorFix(
                    lat = location.latitude,
                    lon = location.longitude,
                    speedMps = speedKmh / 3.6,
                    bearingDeg = if (location.hasBearing()) location.bearing.toDouble() else null,
                    elapsedMs = fixElapsedNanos / 1_000_000L,
                )
                currentSchoolPrediction = if (parkedTracker.isParked) {
                    SchoolPrediction(isSchoolZoneAhead = false)
                } else {
                    schoolPredictor.evaluate(fixSample, nearbySchools)
                }

                if (!_hudState.value.isTracking) return@launch

                roadResult.onSuccess { roadContext ->
                    lastLookupFailed = false
                    val evalLocation = lastLocation ?: location
                    val debouncedRoad = applyRoadDebounce(evalLocation, roadContext)
                    lastOsmRoadContext = debouncedRoad
                    recomputeHudState(lastLocation, debouncedRoad, null, retainPreviousLimitOnError = false)
                }.onFailure { err ->
                    lastLookupFailed = true
                    recomputeHudState(
                        location = lastLocation,
                        roadInfo = lastOsmRoadContext,
                        lookupError = err.message ?: "Lookup error",
                        retainPreviousLimitOnError = true,
                    )
                }
            }
        }
    }

    private fun applyRoadDebounce(
        location: Location,
        roadInfo: OsmRoadContext?,
    ): OsmRoadContext? {
        val activeState = engine.detectState(
            latitude = location.latitude,
            longitude = location.longitude,
            hintState = roadInfo?.stateCode,
            preference = currentPrefs.regionPreference,
        )
        val cityOverride = engine.detectCityOverride(
            latitude = location.latitude,
            longitude = location.longitude,
            hintCity = roadInfo?.cityName,
        )
        val previewResolution = engine.resolve(
            road = roadInfo,
            state = activeState,
            vehicleClass = currentPrefs.vehicleClass,
            cityOverrideName = cityOverride,
            useToleranceBuffer = currentPrefs.useToleranceBuffer,
        )
        return roadDebouncer.onRoadObserved(roadInfo, previewResolution)
    }

    private fun recomputeHudState(
        location: Location?,
        roadInfo: OsmRoadContext?,
        lookupError: String?,
        retainPreviousLimitOnError: Boolean = lastLookupFailed,
    ) {
        val speedKmh = if (location != null && _hudState.value.isTracking) currentLiveSpeedKmh else 0

        val lat = location?.latitude ?: 10.0
        val lon = location?.longitude ?: 76.3
        val activeState = engine.detectState(
            latitude = lat,
            longitude = lon,
            hintState = roadInfo?.stateCode,
            preference = currentPrefs.regionPreference,
        )

        val cityOverride = if (location != null) {
            engine.detectCityOverride(location.latitude, location.longitude, roadInfo?.cityName)
        } else {
            roadInfo?.cityName
        }

        val resolution = engine.resolve(
            road = roadInfo,
            state = activeState,
            vehicleClass = currentPrefs.vehicleClass,
            cityOverrideName = cityOverride,
            useToleranceBuffer = currentPrefs.useToleranceBuffer,
        )

        val isParked = parkedTracker.isParked
        val prevState = _hudState.value
        val effectiveLimit = if (retainPreviousLimitOnError) {
            resolution.limitKmh ?: prevState.speedLimitKmh
        } else {
            resolution.limitKmh
        }
        val effectiveThreshold = if (retainPreviousLimitOnError) {
            resolution.alertThresholdKmh ?: prevState.alertThresholdKmh
        } else {
            resolution.alertThresholdKmh
        }
        val effectiveSpecialZone = when {
            isParked -> false
            !retainPreviousLimitOnError -> resolution.isSpecialZone
            else -> resolution.isSpecialZone || (prevState.speedLimitKmh != null && prevState.isSpecialZone)
        }
        val effectiveZoneAlert = when {
            isParked -> null
            !retainPreviousLimitOnError -> resolution.activeZoneAlert
            else -> resolution.activeZoneAlert ?: prevState.activeZoneAlert
        }

        val overspeeding = !isParked && engine.isOverspeeding(
            currentSpeedKmh = speedKmh,
            alertThresholdKmh = effectiveThreshold,
        )

        val schoolAheadNow = !isParked && currentSchoolPrediction.isSchoolZoneAhead
        val schoolZoneNameNow = if (schoolAheadNow) currentSchoolPrediction.matchedSchool?.name else null

        if (!isParked) {
            val zoneAlertNow = effectiveZoneAlert
            var spokeLimitThisTick = false
            if (resolution.limitKmh != null && resolution.limitKmh != lastSpokenLimitKmh) {
                lastSpokenLimitKmh = resolution.limitKmh
                if (currentPrefs.voiceAlerts) {
                    speakLimitChange(resolution.limitKmh, zoneAlertNow)
                    spokeLimitThisTick = true
                }
            } else if (zoneAlertNow != null && !lastSpokenSpecialZone) {
                if (currentPrefs.voiceAlerts) {
                    speakZoneAlert(zoneAlertNow)
                    spokeLimitThisTick = true
                }
            }
            lastSpokenSpecialZone = zoneAlertNow != null
            if (resolution.limitKmh == null && !retainPreviousLimitOnError) {
                lastSpokenLimitKmh = null
            }

            val matchedSchoolId = currentSchoolPrediction.matchedSchool?.id
            if (schoolAheadNow && !wasSchoolZoneAhead && currentPrefs.voiceAlerts && matchedSchoolId != null) {
                val now = System.currentTimeMillis()
                val lastSpokenAt = spokenSchoolCooldowns[matchedSchoolId] ?: 0L
                if (now - lastSpokenAt >= SCHOOL_ALERT_COOLDOWN_MS) {
                    spokenSchoolCooldowns[matchedSchoolId] = now
                    speakSchoolZoneAhead(queueAdd = spokeLimitThisTick)
                }
            }
            wasSchoolZoneAhead = schoolAheadNow
        } else {
            wasSchoolZoneAhead = false
        }

        if (overspeeding && currentPrefs.voiceAlerts) {
            maybePlayOverspeedBeep()
        }

        val roadLabelForLog = when {
            roadInfo != null -> resolution.roadRef?.takeIf { it.isNotBlank() } ?: resolution.roadName
            retainPreviousLimitOnError && prevState.speedLimitKmh != null ->
                prevState.roadRef?.takeIf { it.isNotBlank() } ?: prevState.roadName
            else -> resolution.roadName
        }

        if (location != null && prevState.isTracking) {
            val eventToRecord = overspeedTracker.onSample(
                isOverspeeding = !isParked && overspeeding,
                speedKmh = speedKmh,
                limitKmh = effectiveLimit,
                latitude = location.latitude,
                longitude = location.longitude,
                roadLabel = roadLabelForLog,
                vehicleClass = currentPrefs.vehicleClass.name,
            )
            if (eventToRecord != null) {
                serviceScope.launch(Dispatchers.IO) {
                    _overspeedEvents.value = overspeedLogRepository.recordEvent(eventToRecord)
                }
            }
        }

        val status = when {
            isParked -> "Parked"
            location == null && !prevState.isTracking -> "Ready"
            location == null -> "Acquiring GPS signal..."
            else -> resolution.reason
        }

        _hudState.update { prev ->
            val keptRoadName = when {
                roadInfo != null -> resolution.roadName
                retainPreviousLimitOnError && prev.speedLimitKmh != null -> prev.roadName
                else -> "Local Street"
            }
            val keptRoadRef = if (roadInfo != null) {
                resolution.roadRef
            } else if (retainPreviousLimitOnError) {
                prev.roadRef
            } else {
                null
            }
            val keptRoadCategory = if (roadInfo != null) {
                resolution.roadCategory
            } else if (retainPreviousLimitOnError) {
                prev.roadCategory
            } else {
                RoadCategory.UNKNOWN
            }

            prev.copy(
                isParked = isParked,
                currentSpeedKmh = speedKmh,
                speedLimitKmh = effectiveLimit,
                alertThresholdKmh = effectiveThreshold,
                isSpecialZone = effectiveSpecialZone,
                activeZoneAlert = effectiveZoneAlert,
                isSchoolZoneAhead = schoolAheadNow,
                schoolZoneName = schoolZoneNameNow,
                isOverspeeding = overspeeding,
                roadName = keptRoadName,
                roadRef = keptRoadRef,
                roadCategory = keptRoadCategory,
                activeState = activeState,
                regionPreference = currentPrefs.regionPreference,
                vehicleClass = currentPrefs.vehicleClass,
                useToleranceBuffer = currentPrefs.useToleranceBuffer,
                hudMirrorMode = currentPrefs.hudMirrorMode,
                voiceAlerts = currentPrefs.voiceAlerts,
                popupEnabled = currentPrefs.popupEnabled,
                showSpeedInPopup = currentPrefs.showSpeedInPopup,
                isGpsEnabled = isLocationServicesEnabled(this@DrivingLocationService),
                statusMessage = status,
                gpsAccuracyMeters = if (location?.hasAccuracy() == true) location.accuracy else prev.gpsAccuracyMeters,
                bearingDegrees = if (location?.hasBearing() == true) location.bearing else prev.bearingDegrees,
                lastLookupError = lookupError,
                latitude = location?.latitude,
                longitude = location?.longitude,
            )
        }
    }

    private fun syncOverlayPopup() {
        serviceScope.launch(Dispatchers.Main.immediate) {
            val state = _hudState.value
            val shouldShowPopup = !isAppInForeground &&
                state.isTracking &&
                !state.isParked &&
                currentPrefs.popupEnabled &&
                Settings.canDrawOverlays(this@DrivingLocationService)

            runCatching {
                if (shouldShowPopup) {
                    if (isDebug) {
                        Log.d(
                            "VeloraPopup",
                            "bg update: speed=${state.currentSpeedKmh}, limit=${state.speedLimitKmh}, showSpeed=${currentPrefs.showSpeedInPopup}",
                        )
                    }
                    OverlayPopupManager.showOrUpdate(
                        context = this@DrivingLocationService,
                        state = state,
                        showSpeedInPopup = currentPrefs.showSpeedInPopup,
                    )
                } else {
                    OverlayPopupManager.hide(this@DrivingLocationService)
                }
            }
        }
    }

    private fun speakLimitChange(
        limitKmh: Int,
        activeZoneAlert: String?,
    ) {
        if (!ttsReady) return
        val phrase = if (activeZoneAlert != null) {
            "Speed limit $limitKmh. ${activeZoneAlert.replace(" · ", ". ")}."
        } else {
            "Speed limit $limitKmh"
        }
        runCatching {
            tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "limit_$limitKmh")
        }
    }

    private fun speakZoneAlert(activeZoneAlert: String) {
        if (!ttsReady) return
        val phrase = "${activeZoneAlert.replace(" · ", ". ")}."
        runCatching {
            tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "zone_alert")
        }
    }

    private fun speakSchoolZoneAhead(queueAdd: Boolean) {
        if (!ttsReady) return
        val mode = if (queueAdd) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        runCatching {
            tts?.speak("School zone ahead", mode, null, "school_zone_ahead")
        }
    }

    private fun maybePlayOverspeedBeep() {
        val now = System.currentTimeMillis()
        if (now - lastAlertBeepMs < ALERT_BEEP_COOLDOWN_MS) return
        lastAlertBeepMs = now
        runCatching {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 200)
        }
    }

    private fun readDoubleExtra(intent: Intent, key: String): Double {
        intent.getStringExtra(key)?.toDoubleOrNull()?.let { return it }
        val dbl = intent.getDoubleExtra(key, Double.NaN)
        if (!dbl.isNaN()) return dbl
        val flt = intent.getFloatExtra(key, Float.NaN)
        return if (!flt.isNaN()) flt.toDouble() else Double.NaN
    }

    private fun handleSimulatedFixIntent(intent: Intent) {
        val lat = readDoubleExtra(intent, EXTRA_LAT)
        val lon = readDoubleExtra(intent, EXTRA_LON)
        if (lat.isNaN() || lon.isNaN()) return

        val speedKmh = readDoubleExtra(intent, EXTRA_SPEED_KMH).let { if (it.isNaN()) 0f else it.toFloat() }
        val bearing = readDoubleExtra(intent, EXTRA_BEARING).let { if (it.isNaN()) 0f else it.toFloat() }
        val accuracyVal = readDoubleExtra(intent, EXTRA_ACCURACY).let { if (it.isNaN()) 4.5f else it.toFloat() }
        val hasSpeedFlag = intent.getBooleanExtra(EXTRA_HAS_SPEED, true)
        val fastSim = intent.getBooleanExtra(EXTRA_FAST_SIM, false)

        _hudState.update { it.copy(isTracking = true) }

        val simLocation = Location(VIRTUAL_PROVIDER).apply {
            latitude = lat
            longitude = lon
            if (hasSpeedFlag) {
                speed = (speedKmh / 3.6f).coerceAtLeast(0f)
            }
            this.bearing = bearing
            accuracy = accuracyVal
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        Log.d("SpeedHud", "Simulated fix lat=$lat lon=$lon speed=$speedKmh fastSim=$fastSim")
        handleLocationUpdate(simLocation, fastSim = fastSim)
    }

    private fun virtualRouteFallback(
        lat: Double,
        lon: Double,
        bearing: Float?,
    ): OsmRoadContext? {
        val payload = when {
            lat < 10.04 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 24952963,
                      "tags": {"highway":"trunk","lanes":"2","maxspeed":"70","name":"Salem - Kochi - Kanyakumari Highway","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.0242,"lon":76.3078},{"lat":10.0252,"lon":76.3081}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            lat < 10.085 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 180899764,
                      "tags": {"highway":"trunk","lanes":"2","maxspeed":"90","dual_carriageway":"yes","name":"Kalamassery NH 544","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.0550,"lon":76.3218},{"lat":10.0710,"lon":76.3320}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            lat < 10.120 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 180905086,
                      "tags": {"highway":"trunk","lanes":"2","dual_carriageway":"yes","name":"Aluva Bypass NH 544","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.0950,"lon":76.3450},{"lat":10.1150,"lon":76.3530}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            lat < 10.138 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 180905087,
                      "tags": {"highway":"trunk","lanes":"2","dual_carriageway":"yes","name":"Athani NH 544","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.1250,"lon":76.3540},{"lat":10.1320,"lon":76.3560}]
                    },
                    {"type":"node","id":902,"lat":10.1285,"lon":76.3550,"tags":{"amenity":"school","name":"Athani School"}},
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            lat < 10.160 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 180905088,
                      "tags": {"highway":"primary","lanes":"2","name":"Angamaly Town Road","ref":"SH 1"},
                      "geometry": [{"lat":10.1400,"lon":76.3575},{"lat":10.1480,"lon":76.3595}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}},
                    {"type":"area","id":2,"tags":{"boundary":"administrative","admin_level":"8","name":"Angamaly Municipality"}}
                  ]
                }
            """.trimIndent()
            lat < 10.40 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 100646358,
                      "tags": {"highway":"trunk","lanes":"3","dual_carriageway":"yes","name":"Salem - Kochi - Kanyakumari Highway","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.2960,"lon":76.3373},{"lat":10.2975,"lon":76.3370}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            lat < 10.48 -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 235997890,
                      "tags": {"highway":"trunk","lanes":"2","name":"NH 544 Paliyekkara","oneway":"yes","ref":"NH544"},
                      "geometry": [{"lat":10.4300,"lon":76.2655},{"lat":10.4315,"lon":76.2650}]
                    },
                    {"type":"node","id":901,"lat":10.4307,"lon":76.2652,"tags":{"amenity":"school","name":"St. George School"}},
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}}
                  ]
                }
            """.trimIndent()
            else -> """
                {
                  "elements": [
                    {
                      "type": "way",
                      "id": 3001,
                      "tags": {"highway":"secondary","name":"Mahatma Gandhi Road","oneway":"yes"},
                      "geometry": [{"lat":10.5234,"lon":76.2110},{"lat":10.5238,"lon":76.2104}]
                    },
                    {"type":"area","id":1,"tags":{"boundary":"administrative","admin_level":"4","name":"Kerala","ISO3166-2":"IN-KL"}},
                    {"type":"area","id":2,"tags":{"boundary":"administrative","admin_level":"6","name":"Thrissur"}}
                  ]
                }
            """.trimIndent()
        }
        return OverpassRoadLookupRepository.parseOverpassResponse(
            jsonBody = payload,
            queryLat = lat,
            queryLon = lon,
            bearingDegrees = bearing,
            sourceLabel = "virtual_osm_corridor",
        )
    }

    private fun hasLocationPermission(): Boolean {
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

    private fun flushActiveOverspeedEpisodeAsync() {
        val pending = overspeedTracker.flush() ?: return
        if (::overspeedLogRepository.isInitialized) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO + NonCancellable).launch {
                runCatching {
                    _overspeedEvents.value = overspeedLogRepository.recordEvent(pending)
                }
            }
        }
    }

    private fun stopTracking(reason: String = "Ready") {
        flushActiveOverspeedEpisodeAsync()
        stopSilenceWatchdog()
        stopFallbackLocationUpdates()
        runCatching { OverlayPopupManager.hide(this) }
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        isLocationUpdatesActive = false
        lookupJob?.cancel()
        lookupJob = null
        lastOsmRoadContext = null
        lastLocation = null
        lastLiveSpeedLocation = null
        lastLookupFailed = false
        currentLiveSpeedKmh = 0
        lastSpokenLimitKmh = null
        lastSpokenSpecialZone = false
        wasSchoolZoneAhead = false
        currentSchoolPrediction = SchoolPrediction(isSchoolZoneAhead = false)
        spokenSchoolCooldowns.clear()
        speedProcessor.reset()
        roadDebouncer.reset()
        schoolPredictor.reset()
        _hudState.update {
            it.copy(
                isTracking = false,
                isParked = false,
                currentSpeedKmh = 0,
                speedLimitKmh = null,
                alertThresholdKmh = null,
                isSpecialZone = false,
                activeZoneAlert = null,
                isSchoolZoneAhead = false,
                schoolZoneName = null,
                isOverspeeding = false,
                bearingDegrees = null,
                roadCategory = RoadCategory.UNKNOWN,
                statusMessage = reason,
            )
        }
    }

    private fun stopTrackingAndCleanup(reason: String = "Ready") {
        stopTracking(reason)
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancelAll()
        }
        if (lastStartId > 0) {
            stopSelfResult(lastStartId)
        } else {
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            getString(R.string.notification_channel_id),
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active GPS speed limit monitoring"
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, DrivingLocationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, getString(R.string.notification_channel_id))
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.speedhud.app.action.START"
        const val ACTION_STOP = "com.speedhud.app.action.STOP"
        const val ACTION_SYNC_POPUP = "com.speedhud.app.action.SYNC_POPUP"
        const val ACTION_SIMULATE_FIX = "com.speedhud.app.action.SIMULATE_FIX"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_SPEED_KMH = "speed_kmh"
        const val EXTRA_BEARING = "bearing"
        const val EXTRA_ACCURACY = "accuracy"
        const val EXTRA_HAS_SPEED = "has_speed"
        const val EXTRA_FAST_SIM = "fast_sim"

        private const val NOTIFICATION_ID = 1001
        private const val GPS_INTERVAL_MS = 500L
        private const val MIN_GPS_INTERVAL_MS = 250L
        private const val WATCHDOG_CHECK_INTERVAL_MS = 2_000L
        private const val FUSED_SILENCE_TIMEOUT_MS = 4_000L
        private const val ALERT_BEEP_COOLDOWN_MS = 10_000L
        private const val SCHOOL_ALERT_COOLDOWN_MS = 60_000L
        private const val BEARING_MIN_SPEED_KMH = 8
        private const val VIRTUAL_PROVIDER = "virtual_route"

        @Volatile
        var isAppInForeground: Boolean = true
            private set

        private var activeServiceRef = WeakReference<DrivingLocationService>(null)

        private val _hudState = MutableStateFlow(DrivingHudState())
        val hudState: StateFlow<DrivingHudState> = _hudState.asStateFlow()

        private val _overspeedEvents = MutableStateFlow<List<OverspeedEvent>>(emptyList())
        val overspeedEvents: StateFlow<List<OverspeedEvent>> = _overspeedEvents.asStateFlow()

        fun refreshLogs(context: Context) {
            _overspeedEvents.value = OverspeedLogRepository(context).loadEvents()
        }

        fun clearLogs(context: Context) {
            OverspeedLogRepository(context).clearAll()
            _overspeedEvents.value = emptyList()
        }

        fun notifyForegroundChanged(context: Context, inForeground: Boolean) {
            isAppInForeground = inForeground
            val activeService = activeServiceRef.get()
            if (activeService != null) {
                activeService.syncOverlayPopup()
            } else if (_hudState.value.isTracking) {
                val intent = Intent(context, DrivingLocationService::class.java).apply {
                    action = ACTION_SYNC_POPUP
                }
                runCatching { context.startService(intent) }
            }
        }

        fun isLocationServicesEnabled(context: Context): Boolean {
            return runCatching {
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    ?: return@runCatching false
                LocationManagerCompat.isLocationEnabled(lm)
            }.getOrDefault(false)
        }

        fun syncGpsAvailability(context: Context) {
            val enabled = isLocationServicesEnabled(context)
            _hudState.update { prev ->
                prev.copy(isGpsEnabled = enabled)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, DrivingLocationService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { err ->
                _hudState.update {
                    it.copy(
                        isTracking = false,
                        statusMessage = err.message ?: "Unable to start HUD",
                    )
                }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DrivingLocationService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun syncPreferencesPreview(prefs: UserHudPreferences, engine: SpeedLimitEngine) {
            if (activeServiceRef.get() != null) return
            _hudState.update { prev ->
                val state = when (prefs.regionPreference) {
                    RegionPreference.KL -> StateCode.KL
                    RegionPreference.TN -> StateCode.TN
                    RegionPreference.AUTO -> prev.activeState
                }
                val overspeeding = !prev.isParked && engine.isOverspeeding(
                    currentSpeedKmh = prev.currentSpeedKmh,
                    alertThresholdKmh = prev.alertThresholdKmh,
                )
                prev.copy(
                    activeState = state,
                    regionPreference = prefs.regionPreference,
                    vehicleClass = prefs.vehicleClass,
                    useToleranceBuffer = prefs.useToleranceBuffer,
                    hudMirrorMode = prefs.hudMirrorMode,
                    voiceAlerts = prefs.voiceAlerts,
                    popupEnabled = prefs.popupEnabled,
                    showSpeedInPopup = prefs.showSpeedInPopup,
                    isOverspeeding = overspeeding,
                )
            }
            activeServiceRef.get()?.syncOverlayPopup()
        }
    }
}
