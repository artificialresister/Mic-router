package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioRouteController
import com.example.service.MicRouteService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MicRouteServiceTest {

    @Before
    fun setUp() {
        AudioRouteController.resetInstanceForTesting()
    }

    @Test
    fun `MicRouteService starts cleanly and ACTION_STOP resets all active flags`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(MicRouteService::class.java).create()
        val service = controller.get()

        val startIntent = Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_START
            putExtra(MicRouteService.EXTRA_MIC_NAME, "Phone Mic")
        }
        service.onStartCommand(startIntent, 0, 1)
        assertTrue(MicRouteService.isRunning.value)

        val stopIntent = Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_STOP
        }
        service.onStartCommand(stopIntent, 0, 2)
        assertFalse(MicRouteService.isRunning.value)
        assertFalse(MicRouteService.isAnyCallActive.value)
        assertEquals("Idle", MicRouteService.otherAppRecordingLabel.value)
        assertEquals("Stopped", MicRouteService.lastEnforcementStatus.value)
    }

    @Test
    fun `MicRouteService ACTION_FORCE_RETRY logs manual retry cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(MicRouteService::class.java).create()
        val service = controller.get()

        service.onStartCommand(Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_START
            putExtra(MicRouteService.EXTRA_MIC_NAME, "Phone Mic")
        }, 0, 1)

        service.onStartCommand(Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_FORCE_RETRY
        }, 0, 2)

        assertTrue(AudioRouteController.getInstance(context).eventLog.value.any { it.contains("Manual retry") })
        controller.destroy()
    }

    @Test
    fun `MicRouteService onDestroy cleans up running and call state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = Robolectric.buildService(MicRouteService::class.java).create()
        val service = controller.get()

        val startIntent = Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_START
        }
        service.onStartCommand(startIntent, 0, 1)
        controller.destroy()

        assertFalse(MicRouteService.isRunning.value)
        assertFalse(MicRouteService.isAnyCallActive.value)
        assertEquals("Idle", MicRouteService.otherAppRecordingLabel.value)
    }

    @Test
    fun `ACTION_STOP followed by onDestroy only decrements listener ref-count once`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val routeController = AudioRouteController.getInstance(context)
        routeController.startListening() // Simulates ViewModel listener
        assertEquals(1, routeController.activeListenerCountForTesting())

        val serviceController = Robolectric.buildService(MicRouteService::class.java).create()
        val service = serviceController.get()
        assertEquals(2, routeController.activeListenerCountForTesting())

        service.onStartCommand(Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_START
            putExtra(MicRouteService.EXTRA_MIC_NAME, "Phone Mic")
        }, 0, 1)
        service.onStartCommand(Intent(context, MicRouteService::class.java).apply {
            action = MicRouteService.ACTION_STOP
        }, 0, 2)
        serviceController.destroy()

        assertEquals(1, routeController.activeListenerCountForTesting())
        routeController.stopListening()
        assertEquals(0, routeController.activeListenerCountForTesting())
    }
}
