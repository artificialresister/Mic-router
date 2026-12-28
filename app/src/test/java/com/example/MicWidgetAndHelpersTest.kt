package com.example

import com.example.model.AutoSwitchPolicy
import com.example.model.MicCategory
import com.example.util.BatteryOptimizationHelper
import com.example.widget.MicWidgetUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MicWidgetAndHelpersTest {

    @Test
    fun `shortLabelForCategory maps every mic category accurately`() {
        assertEquals("PHONE", MicWidgetUpdater.shortLabelForCategory(MicCategory.BUILT_IN))
        assertEquals("WIRED", MicWidgetUpdater.shortLabelForCategory(MicCategory.WIRED_HEADSET))
        assertEquals("BT", MicWidgetUpdater.shortLabelForCategory(MicCategory.BLUETOOTH_SCO))
        assertEquals("BT", MicWidgetUpdater.shortLabelForCategory(MicCategory.BLE_HEADSET))
        assertEquals("USB", MicWidgetUpdater.shortLabelForCategory(MicCategory.USB))
        assertEquals("MIC", MicWidgetUpdater.shortLabelForCategory(MicCategory.OTHER))
    }

    @Test
    fun `buildSnapshot reflects unlocked phone mic when no device is passed`() {
        val snap = MicWidgetUpdater.buildSnapshot(
            selectedDevice = null,
            autoSwitchPolicy = AutoSwitchPolicy.PREFER_EXTERNAL,
            isKeeperRunning = false
        )
        assertEquals("Phone Mic", snap.routeName)
        assertFalse(snap.isLockedToPhone)
        assertFalse(snap.isExternalActive)
        assertEquals("Built-in · Ready", snap.subtitle)
    }

    @Test
    fun `buildSnapshot reflects locked phone mic with Route Keeper active`() {
        val snap = MicWidgetUpdater.buildSnapshot(
            selectedDevice = null,
            autoSwitchPolicy = AutoSwitchPolicy.FORCE_PHONE,
            isKeeperRunning = true
        )
        assertTrue(snap.isLockedToPhone)
        assertEquals("Locked · Keeper ON", snap.subtitle)
    }

    @Test
    fun `buildSnapshot reflects locked phone mic without Route Keeper`() {
        val snap = MicWidgetUpdater.buildSnapshot(
            selectedDevice = null,
            autoSwitchPolicy = AutoSwitchPolicy.FORCE_PHONE,
            isKeeperRunning = false
        )
        assertTrue(snap.isLockedToPhone)
        assertEquals("Locked · Tap to unlock", snap.subtitle)
    }

    @Test
    fun `buildSnapshot displays live dB reading when monitoring phone mic`() {
        val snap = MicWidgetUpdater.buildSnapshot(
            selectedDevice = null,
            autoSwitchPolicy = AutoSwitchPolicy.MANUAL,
            isKeeperRunning = false,
            liveDb = -18.4f
        )
        assertEquals("Built-in · -18 dB", snap.subtitle)
    }

    @Test
    fun `checklistSteps always returns 3 actionable steps`() {
        val steps = BatteryOptimizationHelper.checklistSteps()
        assertEquals(3, steps.size)
        assertTrue(steps.all { it.isNotBlank() })
    }

    @Test
    fun `manufacturerGuide returns non-empty guidance`() {
        assertTrue(BatteryOptimizationHelper.manufacturerGuide().isNotBlank())
    }
}
