package com.speedhud.app

import com.speedhud.app.data.UserHudPreferences
import com.speedhud.app.data.model.DrivingHudState
import com.speedhud.app.service.OverlayPopupManager
import com.speedhud.app.service.PopupRenderKey
import com.speedhud.app.service.SinglePopupAttachmentGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupOverlayTest {

    @Test
    fun showSpeedInPopupDefaultsToFalse() {
        assertFalse(UserHudPreferences().showSpeedInPopup)
        assertFalse(DrivingHudState().showSpeedInPopup)
    }

    @Test
    fun overlayPopupManagerSingletonAndAttachmentGuardPreventDuplicateViews() {
        assertSame(OverlayPopupManager, OverlayPopupManager)

        val guard = SinglePopupAttachmentGuard()
        assertEquals(0, guard.activeCount)

        // First attach adds 1 view
        assertTrue(guard.onShowOrUpdate(isCurrentlyAttached = false))
        assertEquals(1, guard.activeCount)

        // Rapid repeated showOrUpdate calls while attached NEVER add a second view
        repeat(5) {
            assertFalse(guard.onShowOrUpdate(isCurrentlyAttached = true))
            assertEquals(1, guard.activeCount)
        }

        // Synchronous hide clears activeCount to 0 immediately
        guard.onHideOrDestroy()
        assertEquals(0, guard.activeCount)

        // Next show after hide re-attaches cleanly at count 1
        assertTrue(guard.onShowOrUpdate(isCurrentlyAttached = false))
        assertEquals(1, guard.activeCount)
    }

    @Test
    fun popupRenderKeySkipsRedundantRedrawsWhenSpeedHiddenAndRedrawsWhenShown() {
        val stateAt25 = DrivingHudState(
            isTracking = true,
            currentSpeedKmh = 25,
            speedLimitKmh = 80,
            isOverspeeding = false,
        )
        val stateAt42 = stateAt25.copy(currentSpeedKmh = 42)
        val stateOverspeed = stateAt25.copy(currentSpeedKmh = 95, isOverspeeding = true)

        // With showSpeedInPopup = false, changing speed within safe range keeps the same key (skip redraw)
        assertEquals(
            PopupRenderKey.from(stateAt25, showSpeedInPopup = false),
            PopupRenderKey.from(stateAt42, showSpeedInPopup = false),
        )
        // Overspeed state change produces a new key
        assertNotEquals(
            PopupRenderKey.from(stateAt42, showSpeedInPopup = false),
            PopupRenderKey.from(stateOverspeed, showSpeedInPopup = false),
        )

        // School zone ahead state produces a new key even when speed/limit are unchanged
        val stateSchoolAhead = stateAt42.copy(isSchoolZoneAhead = true)
        assertNotEquals(
            PopupRenderKey.from(stateAt42, showSpeedInPopup = false),
            PopupRenderKey.from(stateSchoolAhead, showSpeedInPopup = false),
        )

        // With showSpeedInPopup = true, 25 -> 42 produces a new key so speedometer redraws
        assertNotEquals(
            PopupRenderKey.from(stateAt25, showSpeedInPopup = true),
            PopupRenderKey.from(stateAt42, showSpeedInPopup = true),
        )
    }
}
