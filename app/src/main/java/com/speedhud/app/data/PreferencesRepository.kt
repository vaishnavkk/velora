package com.speedhud.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.speedhud.app.data.model.RegionPreference
import com.speedhud.app.data.model.VehicleClass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.hudDataStore: DataStore<Preferences> by preferencesDataStore(name = "hud_preferences")

data class UserHudPreferences(
    val vehicleClass: VehicleClass = VehicleClass.M1_CAR,
    val regionPreference: RegionPreference = RegionPreference.AUTO,
    val useToleranceBuffer: Boolean = true,
    val hudMirrorMode: Boolean = false,
    val voiceAlerts: Boolean = true,
    val popupEnabled: Boolean = true,
    val showSpeedInPopup: Boolean = false,
    val hasRequestedLocationPermission: Boolean = false,
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val VEHICLE_CLASS = stringPreferencesKey("vehicle_class")
        val REGION_PREF = stringPreferencesKey("region_preference")
        val USE_TOLERANCE_BUFFER = booleanPreferencesKey("use_tolerance_buffer")
        val HUD_MIRROR_MODE = booleanPreferencesKey("hud_mirror_mode")
        val VOICE_ALERTS = booleanPreferencesKey("voice_alerts")
        val POPUP_ENABLED = booleanPreferencesKey("popup_enabled")
        val SHOW_SPEED_IN_POPUP = booleanPreferencesKey("show_speed_in_popup")
        val HAS_REQUESTED_LOCATION_PERMISSION = booleanPreferencesKey("has_requested_location_permission")
    }

    val preferencesFlow: Flow<UserHudPreferences> = context.hudDataStore.data.map { prefs ->
        val vehicle = prefs[Keys.VEHICLE_CLASS]
            ?.let { raw -> VehicleClass.entries.firstOrNull { it.name == raw } }
            ?: VehicleClass.M1_CAR
        val region = prefs[Keys.REGION_PREF]
            ?.let { raw -> RegionPreference.entries.firstOrNull { it.name == raw } }
            ?: RegionPreference.AUTO
        val useTolerance = prefs[Keys.USE_TOLERANCE_BUFFER] ?: true
        val mirror = prefs[Keys.HUD_MIRROR_MODE] ?: false
        val voice = prefs[Keys.VOICE_ALERTS] ?: true
        val popup = prefs[Keys.POPUP_ENABLED] ?: true
        val showSpeedInPopup = prefs[Keys.SHOW_SPEED_IN_POPUP] ?: false
        val requestedLocation = prefs[Keys.HAS_REQUESTED_LOCATION_PERMISSION] ?: false
        UserHudPreferences(
            vehicleClass = vehicle,
            regionPreference = region,
            useToleranceBuffer = useTolerance,
            hudMirrorMode = mirror,
            voiceAlerts = voice,
            popupEnabled = popup,
            showSpeedInPopup = showSpeedInPopup,
            hasRequestedLocationPermission = requestedLocation,
        )
    }

    suspend fun setVehicleClass(vehicleClass: VehicleClass) {
        context.hudDataStore.edit { it[Keys.VEHICLE_CLASS] = vehicleClass.name }
    }

    suspend fun setHudMirrorMode(enabled: Boolean) {
        context.hudDataStore.edit { it[Keys.HUD_MIRROR_MODE] = enabled }
    }

    suspend fun setVoiceAlerts(enabled: Boolean) {
        context.hudDataStore.edit { it[Keys.VOICE_ALERTS] = enabled }
    }

    suspend fun setPopupEnabled(enabled: Boolean) {
        context.hudDataStore.edit { it[Keys.POPUP_ENABLED] = enabled }
    }

    suspend fun setShowSpeedInPopup(enabled: Boolean) {
        context.hudDataStore.edit { it[Keys.SHOW_SPEED_IN_POPUP] = enabled }
    }

    suspend fun setHasRequestedLocationPermission(requested: Boolean) {
        context.hudDataStore.edit { it[Keys.HAS_REQUESTED_LOCATION_PERMISSION] = requested }
    }
}
