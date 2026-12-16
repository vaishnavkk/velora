package com.speedhud.app

import com.speedhud.app.data.OverspeedLogRepository
import com.speedhud.app.domain.LocationPermissionAction
import com.speedhud.app.domain.LocationPermissionMode
import com.speedhud.app.domain.LocationPermissionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HardeningAndPermissionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun permissionRoutingHandlesFirstAskRationalePermanentDenialAndApproximateOnly() {
        // 1. First ask -> system dialog
        val firstAskMode = LocationPermissionPolicy.evaluateMode(
            hasFineLocation = false,
            hasCoarseLocation = false,
            hasRequestedBefore = false,
            shouldShowRationale = false,
        )
        assertEquals(LocationPermissionMode.CAN_REQUEST_DIALOG, firstAskMode)
        assertEquals(LocationPermissionAction.REQUEST_DIALOG, LocationPermissionPolicy.resolveStartAction(firstAskMode))

        // 2. Denied once -> shouldShowRationale == true -> system dialog
        val deniedOnceMode = LocationPermissionPolicy.evaluateMode(
            hasFineLocation = false,
            hasCoarseLocation = false,
            hasRequestedBefore = true,
            shouldShowRationale = true,
        )
        assertEquals(LocationPermissionMode.CAN_REQUEST_DIALOG, deniedOnceMode)
        assertEquals(LocationPermissionAction.REQUEST_DIALOG, LocationPermissionPolicy.resolveStartAction(deniedOnceMode))

        // 3. Permanently denied (e.g. denied twice / closed from Recents & reopened) -> Open App Settings
        val permanentlyDeniedMode = LocationPermissionPolicy.evaluateMode(
            hasFineLocation = false,
            hasCoarseLocation = false,
            hasRequestedBefore = true,
            shouldShowRationale = false,
        )
        assertEquals(LocationPermissionMode.PERMANENTLY_DENIED, permanentlyDeniedMode)
        assertEquals(
            LocationPermissionAction.OPEN_APP_SETTINGS,
            LocationPermissionPolicy.resolveStartAction(permanentlyDeniedMode),
        )

        // 4. Approximate only -> allows basic start AND offers upgrade prompt (dialog or Settings)
        val approxOnlyMode = LocationPermissionPolicy.evaluateMode(
            hasFineLocation = false,
            hasCoarseLocation = true,
            hasRequestedBefore = true,
            shouldShowRationale = true,
        )
        assertEquals(LocationPermissionMode.GRANTED_COARSE_ONLY, approxOnlyMode)
        assertEquals(LocationPermissionAction.START_TRACKING, LocationPermissionPolicy.resolveStartAction(approxOnlyMode))
        assertEquals(
            LocationPermissionAction.REQUEST_DIALOG,
            LocationPermissionPolicy.resolvePreciseUpgradeAction(
                hasRequestedBefore = true,
                shouldShowRationale = true,
            ),
        )
        assertEquals(
            LocationPermissionAction.OPEN_APP_SETTINGS,
            LocationPermissionPolicy.resolvePreciseUpgradeAction(
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        // 5. Fine granted -> starts immediately
        val fineGrantedMode = LocationPermissionPolicy.evaluateMode(
            hasFineLocation = true,
            hasCoarseLocation = true,
            hasRequestedBefore = true,
            shouldShowRationale = false,
        )
        assertEquals(LocationPermissionMode.GRANTED_FINE, fineGrantedMode)
        assertEquals(LocationPermissionAction.START_TRACKING, LocationPermissionPolicy.resolveStartAction(fineGrantedMode))
    }

    @Test
    fun corruptedOverspeedLogResetsCleanlyInsteadOfCrashing() {
        val corruptedFile = tempFolder.newFile("overspeed_log.json")
        corruptedFile.writeText("{corrupt_not_json:::[123")

        val repo = OverspeedLogRepository(corruptedFile)
        val events = repo.loadEvents()

        assertTrue(events.isEmpty())
        assertEquals("[]", corruptedFile.readText())
    }
}
