package com.speedhud.app.domain

enum class LocationPermissionMode {
    GRANTED_FINE,
    GRANTED_COARSE_ONLY,
    CAN_REQUEST_DIALOG,
    PERMANENTLY_DENIED,
}

enum class LocationPermissionAction {
    START_TRACKING,
    REQUEST_DIALOG,
    OPEN_APP_SETTINGS,
}

object LocationPermissionPolicy {

    fun evaluateMode(
        hasFineLocation: Boolean,
        hasCoarseLocation: Boolean,
        hasRequestedBefore: Boolean,
        shouldShowRationale: Boolean,
    ): LocationPermissionMode {
        if (hasFineLocation) return LocationPermissionMode.GRANTED_FINE
        if (hasCoarseLocation) return LocationPermissionMode.GRANTED_COARSE_ONLY
        val permanentlyDenied = hasRequestedBefore && !shouldShowRationale
        return if (permanentlyDenied) {
            LocationPermissionMode.PERMANENTLY_DENIED
        } else {
            LocationPermissionMode.CAN_REQUEST_DIALOG
        }
    }

    fun resolveStartAction(mode: LocationPermissionMode): LocationPermissionAction = when (mode) {
        LocationPermissionMode.GRANTED_FINE,
        LocationPermissionMode.GRANTED_COARSE_ONLY,
        -> LocationPermissionAction.START_TRACKING
        LocationPermissionMode.CAN_REQUEST_DIALOG -> LocationPermissionAction.REQUEST_DIALOG
        LocationPermissionMode.PERMANENTLY_DENIED -> LocationPermissionAction.OPEN_APP_SETTINGS
    }

    fun resolvePreciseUpgradeAction(
        hasRequestedBefore: Boolean,
        shouldShowRationale: Boolean,
    ): LocationPermissionAction {
        return if (hasRequestedBefore && !shouldShowRationale) {
            LocationPermissionAction.OPEN_APP_SETTINGS
        } else {
            LocationPermissionAction.REQUEST_DIALOG
        }
    }
}
