package com.example

import android.media.AudioManager
import com.example.audio.CallRoutingGuard
import com.example.audio.EnforcementDecision
import com.example.model.AutoSwitchPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class CallRoutingGuardTest {

    @Test
    fun `idle mode never enforces`() {
        val guard = CallRoutingGuard()
        val decision = guard.evaluate(
            mode = AudioManager.MODE_NORMAL,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = true,
            allowExperimentalCellularOverride = false,
            nowMs = 10_000L
        )
        assertEquals(EnforcementDecision.SKIP_IDLE, decision)
    }

    @Test
    fun `ringtone mode never enforces`() {
        val guard = CallRoutingGuard()
        val decision = guard.evaluate(
            mode = AudioManager.MODE_RINGTONE,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = true,
            allowExperimentalCellularOverride = true,
            nowMs = 10_000L
        )
        assertEquals(EnforcementDecision.SKIP_IDLE, decision)
    }

    @Test
    fun `cellular call protected in safe mode by default`() {
        val guard = CallRoutingGuard()
        val decision = guard.evaluate(
            mode = AudioManager.MODE_IN_CALL,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = true,
            allowExperimentalCellularOverride = false,
            nowMs = 10_000L
        )
        assertEquals(EnforcementDecision.SKIP_CELLULAR_SAFE_MODE, decision)
        assertEquals(0, guard.remainingAttempts(AudioManager.MODE_IN_CALL, allowExperimentalCellularOverride = false))
    }

    @Test
    fun `experimental cellular override allows strictly ONE try per call`() {
        val guard = CallRoutingGuard()
        val first = guard.evaluate(
            mode = AudioManager.MODE_IN_CALL,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = true,
            allowExperimentalCellularOverride = true,
            nowMs = 10_000L
        )
        assertEquals(EnforcementDecision.APPLY, first)
        assertEquals(1, guard.remainingAttempts(AudioManager.MODE_IN_CALL, allowExperimentalCellularOverride = true))
        guard.recordAttempt(10_000L)
        assertEquals(0, guard.remainingAttempts(AudioManager.MODE_IN_CALL, allowExperimentalCellularOverride = true))

        // Even long after cooldown, cellular calls NEVER get a second fighting attempt
        val second = guard.evaluate(
            mode = AudioManager.MODE_IN_CALL,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = true,
            allowExperimentalCellularOverride = true,
            nowMs = 25_000L
        )
        assertEquals(EnforcementDecision.SKIP_MAX_ATTEMPTS, second)
    }

    @Test
    fun `voip call enforces 1200ms cooldown and allows up to 4 calm retries`() {
        val guard = CallRoutingGuard(voipCooldownMs = 1_200L, maxVoipAttemptsPerSession = 4)
        var t = 1_000L

        for (attempt in 1..4) {
            assertEquals(
                EnforcementDecision.APPLY,
                guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, t)
            )
            guard.recordAttempt(t)

            if (attempt < 4) {
                // 350ms and 900ms storms must be blocked by cooldown
                assertEquals(
                    EnforcementDecision.SKIP_COOLDOWN,
                    guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, t + 350L)
                )
                assertEquals(
                    EnforcementDecision.SKIP_COOLDOWN,
                    guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, t + 900L)
                )
            }
            t += 1_300L
        }

        // 5th attempt in same session must be blocked to prevent audio dropouts
        assertEquals(
            EnforcementDecision.SKIP_MAX_ATTEMPTS,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, t + 10_000L)
        )
        assertEquals(0, guard.remainingAttempts(AudioManager.MODE_IN_COMMUNICATION, false))
    }

    @Test
    fun `allowManualRetry grants fresh attempt after reaching max attempts`() {
        val guard = CallRoutingGuard(voipCooldownMs = 1_200L, maxVoipAttemptsPerSession = 2)
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 1_000L)
        )
        guard.recordAttempt(1_000L)
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 3_000L)
        )
        guard.recordAttempt(3_000L)
        assertEquals(
            EnforcementDecision.SKIP_MAX_ATTEMPTS,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 6_000L)
        )

        guard.allowManualRetry()
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 6_100L)
        )
    }

    @Test
    fun `switching between IN_COMMUNICATION and IN_CALL starts fresh session`() {
        val guard = CallRoutingGuard()
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, true, 1_000L)
        )
        guard.recordAttempt(1_000L)
        assertEquals(1, guard.currentAttempts)

        // Cellular call interrupts a game/VoIP session
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_CALL, AutoSwitchPolicy.FORCE_PHONE, true, true, true, true, 1_200L)
        )
        assertEquals(0, guard.currentAttempts)
    }

    @Test
    fun `returning to MODE_NORMAL resets session for next call`() {
        val guard = CallRoutingGuard()
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 1_000L)
        )
        guard.recordAttempt(1_000L)
        guard.onModeChanged(AudioManager.MODE_NORMAL)

        assertEquals(0, guard.currentAttempts)
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, true, true, true, false, 1_500L)
        )
    }

    @Test
    fun `no earphones plugged in disables enforcement when earphone-only is enabled`() {
        val guard = CallRoutingGuard()
        val decision = guard.evaluate(
            mode = AudioManager.MODE_IN_COMMUNICATION,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = true,
            hasExternalConnected = false,
            allowExperimentalCellularOverride = true,
            nowMs = 10_000L
        )
        assertEquals(EnforcementDecision.SKIP_DISABLED, decision)
    }

    @Test
    fun `prefer external or manual policy disables phone-mic enforcement`() {
        val guard = CallRoutingGuard()
        assertEquals(
            EnforcementDecision.SKIP_DISABLED,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.PREFER_EXTERNAL, true, true, true, true, 10_000L)
        )
        assertEquals(
            EnforcementDecision.SKIP_DISABLED,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.MANUAL, true, true, true, true, 10_000L)
        )
    }

    @Test
    fun `lockCommRoute false disables enforcement`() {
        val guard = CallRoutingGuard()
        assertEquals(
            EnforcementDecision.SKIP_DISABLED,
            guard.evaluate(AudioManager.MODE_IN_COMMUNICATION, AutoSwitchPolicy.FORCE_PHONE, false, true, true, true, 10_000L)
        )
    }

    @Test
    fun `ringtone transitioning to cellular call starts fresh session`() {
        val guard = CallRoutingGuard()
        assertEquals(
            EnforcementDecision.SKIP_IDLE,
            guard.evaluate(AudioManager.MODE_RINGTONE, AutoSwitchPolicy.FORCE_PHONE, true, true, true, true, 1_000L)
        )
        assertEquals(
            EnforcementDecision.APPLY,
            guard.evaluate(AudioManager.MODE_IN_CALL, AutoSwitchPolicy.FORCE_PHONE, true, true, true, true, 2_000L)
        )
    }

    @Test
    fun `earphone-only disabled allows enforcement without external device`() {
        val guard = CallRoutingGuard()
        val decision = guard.evaluate(
            mode = AudioManager.MODE_IN_COMMUNICATION,
            policy = AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = true,
            onlyWhenEarphonesConnected = false,
            hasExternalConnected = false,
            allowExperimentalCellularOverride = false,
            nowMs = 5_000L
        )
        assertEquals(EnforcementDecision.APPLY, decision)
    }

    @Test
    fun `manual resetSession clears attempts counter`() {
        val guard = CallRoutingGuard()
        guard.recordAttempt(5_000L)
        assertEquals(1, guard.currentAttempts)
        guard.resetSession()
        assertEquals(0, guard.currentAttempts)
    }
}
