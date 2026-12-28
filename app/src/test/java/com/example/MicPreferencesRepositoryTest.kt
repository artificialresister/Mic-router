package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.MicPreferencesRepository
import com.example.model.AutoSwitchPolicy
import com.example.model.CommFallbackMode
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MicPreferencesRepositoryTest {

    @Test
    fun `default preferences are safe for Type-C earphones and cellular calls`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MicPreferencesRepository(context)
        val prefs = repo.preferences.first()
        assertEquals(AutoSwitchPolicy.FORCE_PHONE, prefs.autoSwitchPolicy)
        assertTrue(prefs.onlyWhenEarphonesConnected)
        assertFalse(prefs.experimentalCellularOverride)
        assertEquals(CommFallbackMode.SPEAKER_FIRST, prefs.commFallbackMode)
        assertTrue(prefs.recordingAlertEnabled)
        assertEquals(ThemePreference.DARK, prefs.themePreference)
    }

    @Test
    fun `updating fallback, alert, and cellular override persists correctly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MicPreferencesRepository(context)
        repo.setCommFallbackMode(CommFallbackMode.EARPIECE_FIRST)
        repo.setRecordingAlertEnabled(false)
        repo.setExperimentalCellularOverride(true)
        repo.setOnlyWhenEarphonesConnected(false)

        val prefs = repo.preferences.first()
        assertEquals(CommFallbackMode.EARPIECE_FIRST, prefs.commFallbackMode)
        assertFalse(prefs.recordingAlertEnabled)
        assertTrue(prefs.experimentalCellularOverride)
        assertFalse(prefs.onlyWhenEarphonesConnected)

        // Restore safe defaults for other tests sharing Robolectric app context
        repo.setCommFallbackMode(CommFallbackMode.SPEAKER_FIRST)
        repo.setRecordingAlertEnabled(true)
        repo.setExperimentalCellularOverride(false)
        repo.setOnlyWhenEarphonesConnected(true)
    }
}
