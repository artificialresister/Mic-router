package com.example

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioRouteController
import com.example.model.CommFallbackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioRouteControllerTest {

    @Before
    fun setUp() {
        AudioRouteController.resetInstanceForTesting()
    }

    @Test
    fun `getInstance returns shared singleton across service, viewmodel, and widget`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = AudioRouteController.getInstance(context)
        val second = AudioRouteController.getInstance(context)
        assertSame(first, second)

        first.setMicrophoneMute(true)
        assertTrue(second.isMuted.value)
        second.clearCommunicationRoute()
        assertFalse(first.isMuted.value)
    }

    @Test
    fun `recordEvent keeps newest entries first and caps at 10`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AudioRouteController(context)
        for (i in 1..14) {
            controller.recordEvent("Event $i")
        }
        val log = controller.eventLog.value
        assertEquals(10, log.size)
        assertTrue(log.first().endsWith("Event 14"))
        assertTrue(log.last().endsWith("Event 5"))
    }

    @Test
    fun `enforcePhoneMicDuringCall returns false in MODE_NORMAL`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_NORMAL
        val controller = AudioRouteController(context)
        assertFalse(controller.enforcePhoneMicDuringCall(CommFallbackMode.SPEAKER_FIRST, allowCellularOverride = false))
    }

    @Test
    fun `enforcePhoneMicDuringCall blocks cellular MODE_IN_CALL in safe mode and logs event`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_CALL
        val controller = AudioRouteController(context)
        assertFalse(controller.enforcePhoneMicDuringCall(CommFallbackMode.SPEAKER_FIRST, allowCellularOverride = false))
        assertTrue(controller.eventLog.value.any { it.contains("Safe mode ON") })
        am.mode = AudioManager.MODE_NORMAL
    }

    @Test
    fun `runLiveRouteSelfTest handles idle and cellular modes safely without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val controller = AudioRouteController(context)

        am.mode = AudioManager.MODE_NORMAL
        val idleResult = controller.runLiveRouteSelfTest(CommFallbackMode.SPEAKER_FIRST, allowCellularOverride = false)
        assertTrue(idleResult.summary.isNotBlank())
        assertTrue(idleResult.details.any { it.contains("Audio mode: NORMAL") })

        am.mode = AudioManager.MODE_IN_CALL
        val callResult = controller.runLiveRouteSelfTest(CommFallbackMode.SPEAKER_FIRST, allowCellularOverride = false)
        assertTrue(callResult.summary.contains("Safe mode"))
        assertTrue(callResult.details.any { it.contains("IN_CALL") })

        am.mode = AudioManager.MODE_NORMAL
    }

    @Test
    fun `isInActiveCall accurately reflects call modes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val controller = AudioRouteController(context)

        am.mode = AudioManager.MODE_NORMAL
        assertFalse(controller.isInActiveCall())

        am.mode = AudioManager.MODE_RINGTONE
        assertFalse(controller.isInActiveCall())

        am.mode = AudioManager.MODE_IN_CALL
        assertTrue(controller.isInActiveCall())

        am.mode = AudioManager.MODE_IN_COMMUNICATION
        assertTrue(controller.isInActiveCall())

        am.mode = AudioManager.MODE_NORMAL
    }

    @Test
    fun `friendlyModeName maps all Android audio modes clearly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AudioRouteController(context)
        assertEquals("NORMAL (Idle)", controller.friendlyModeName(AudioManager.MODE_NORMAL))
        assertEquals("RINGTONE", controller.friendlyModeName(AudioManager.MODE_RINGTONE))
        assertEquals("IN_CALL (Cellular)", controller.friendlyModeName(AudioManager.MODE_IN_CALL))
        assertEquals("IN_COMMUNICATION (VoIP/Game)", controller.friendlyModeName(AudioManager.MODE_IN_COMMUNICATION))
    }

    @Test
    fun `friendlyNameForDeviceType covers Type-C, wired, BT, and built-in mics`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AudioRouteController(context)
        assertEquals("Phone Mic", controller.friendlyNameForDeviceType(AudioDeviceInfo.TYPE_BUILTIN_MIC))
        assertEquals("Wired Earphones", controller.friendlyNameForDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertEquals("USB Headset Mic", controller.friendlyNameForDeviceType(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals("Bluetooth Headset", controller.friendlyNameForDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertEquals("LE Audio Headset", controller.friendlyNameForDeviceType(AudioDeviceInfo.TYPE_BLE_HEADSET))
    }

    @Test
    fun `buildDiagnostics includes mode, recording state, enforcement status, and event log`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        val controller = AudioRouteController(context)
        controller.recordEvent("Mode → IN_COMMUNICATION (VoIP/Game)")
        val diag = controller.buildDiagnostics(
            otherAppRecordingLabel = "VoIP/Game · USB Headset Mic",
            isOtherAppRecordingExternal = true,
            lastEnforcementStatus = "Safe mode (dialer protected)"
        )
        assertEquals("IN_COMMUNICATION (VoIP/Game)", diag.audioModeLabel)
        assertEquals("VoIP/Game · USB Headset Mic", diag.otherAppRecordingLabel)
        assertTrue(diag.isOtherAppRecordingExternal)
        assertEquals("Safe mode (dialer protected)", diag.lastEnforcementStatus)
        assertTrue(diag.deviceSummary.isNotBlank())
        assertTrue(diag.voipSupportSummary.isNotBlank())
        assertEquals(1, diag.eventLog.size)
        am.mode = AudioManager.MODE_NORMAL
    }

    @Test
    fun `clearCommunicationRoute resets app-applied microphone mute safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val controller = AudioRouteController(context)
        controller.setMicrophoneMute(true)
        assertTrue(am.isMicrophoneMute)
        controller.clearCommunicationRoute()
        assertFalse(am.isMicrophoneMute)
        assertFalse(controller.isMuted.value)
    }

    @Test
    fun `clearCommunicationRoute with resetMute false preserves app-applied mute`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val controller = AudioRouteController(context)
        controller.setMicrophoneMute(true)
        assertTrue(am.isMicrophoneMute)
        controller.clearCommunicationRoute(resetMute = false)
        assertTrue(am.isMicrophoneMute)
        assertTrue(controller.isMuted.value)
        controller.clearCommunicationRoute(resetMute = true)
        assertFalse(am.isMicrophoneMute)
    }

    @Test
    fun `isExternalInputType rejects built-in devices and accepts wired, USB, and BT`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AudioRouteController(context)
        assertFalse(controller.isExternalInputType(AudioDeviceInfo.TYPE_BUILTIN_MIC))
        assertFalse(controller.isExternalInputType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
        assertFalse(controller.isExternalInputType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(controller.isExternalInputType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(controller.isExternalInputType(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertTrue(controller.isExternalInputType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
    }
}
