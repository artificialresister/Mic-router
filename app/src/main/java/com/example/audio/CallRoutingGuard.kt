package com.example.audio

import android.media.AudioManager
import com.example.model.AutoSwitchPolicy

enum class EnforcementDecision(val statusLabel: String) {
    APPLY("Applying route"),
    SKIP_DISABLED("Disabled (Standby)"),
    SKIP_IDLE("Idle (waiting for call)"),
    SKIP_CELLULAR_SAFE_MODE("Safe mode (dialer protected)"),
    SKIP_MAX_ATTEMPTS("Limit reached (prevents audio drop)"),
    SKIP_COOLDOWN("Cooldown active")
}

/**
 * Prevents the audio HAL tear-down / 0.3s dropout loop caused by calling
 * AudioManager.setCommunicationDevice() repeatedly while the system dialer
 * or VoIP app is establishing its voice uplink.
 *
 * - Cellular (MODE_IN_CALL): Protected by safe mode by default. Even with
 *   experimental override enabled, allows at most 1 gentle try per call.
 * - VoIP & Games (MODE_IN_COMMUNICATION): WhatsApp, BGMI, and Free Fire often
 *   reclaim the headset route ~0.5–1.5s after connecting, so allows up to
 *   4 calm retries spaced at least 1.2s apart.
 */
class CallRoutingGuard(
    private val voipCooldownMs: Long = 1_200L,
    private val cellularCooldownMs: Long = 3_000L,
    private val maxVoipAttemptsPerSession: Int = 4,
    private val maxCellularAttemptsPerSession: Int = 1
) {
    private var lastMode: Int = AudioManager.MODE_NORMAL
    private var attemptsInSession: Int = 0
    private var lastAttemptMs: Long = 0L

    val currentAttempts: Int
        get() = attemptsInSession

    fun onModeChanged(mode: Int) {
        if (mode == AudioManager.MODE_NORMAL) {
            resetSession()
        } else if (mode != lastMode) {
            // Switching between RINGTONE -> IN_CALL or IN_COMMUNICATION starts a fresh session
            if (lastMode == AudioManager.MODE_NORMAL || lastMode == AudioManager.MODE_RINGTONE) {
                attemptsInSession = 0
                lastAttemptMs = 0L
            } else {
                // Mode switched directly between IN_CALL and IN_COMMUNICATION (e.g., call during game)
                attemptsInSession = 0
                lastAttemptMs = 0L
            }
            lastMode = mode
        }
    }

    fun resetSession() {
        lastMode = AudioManager.MODE_NORMAL
        attemptsInSession = 0
        lastAttemptMs = 0L
    }

    /**
     * Grants a fresh attempt when the user explicitly taps "Force Phone Mic"
     * from the app, widget, notification, or Quick Settings tile.
     */
    fun allowManualRetry() {
        attemptsInSession = 0
        lastAttemptMs = 0L
    }

    fun evaluate(
        mode: Int,
        policy: AutoSwitchPolicy,
        lockCommRoute: Boolean,
        onlyWhenEarphonesConnected: Boolean,
        hasExternalConnected: Boolean,
        allowExperimentalCellularOverride: Boolean,
        nowMs: Long
    ): EnforcementDecision {
        onModeChanged(mode)

        val armed = lockCommRoute &&
            policy == AutoSwitchPolicy.FORCE_PHONE &&
            (!onlyWhenEarphonesConnected || hasExternalConnected)
        if (!armed) return EnforcementDecision.SKIP_DISABLED

        return when (mode) {
            AudioManager.MODE_IN_COMMUNICATION -> {
                if (attemptsInSession >= maxVoipAttemptsPerSession) {
                    return EnforcementDecision.SKIP_MAX_ATTEMPTS
                }
                if (lastAttemptMs > 0L && (nowMs - lastAttemptMs) < voipCooldownMs) {
                    return EnforcementDecision.SKIP_COOLDOWN
                }
                EnforcementDecision.APPLY
            }
            AudioManager.MODE_IN_CALL -> {
                if (!allowExperimentalCellularOverride) {
                    return EnforcementDecision.SKIP_CELLULAR_SAFE_MODE
                }
                if (attemptsInSession >= maxCellularAttemptsPerSession) {
                    return EnforcementDecision.SKIP_MAX_ATTEMPTS
                }
                if (lastAttemptMs > 0L && (nowMs - lastAttemptMs) < cellularCooldownMs) {
                    return EnforcementDecision.SKIP_COOLDOWN
                }
                EnforcementDecision.APPLY
            }
            else -> EnforcementDecision.SKIP_IDLE
        }
    }

    fun recordAttempt(nowMs: Long) {
        attemptsInSession++
        lastAttemptMs = nowMs
    }

    fun remainingAttempts(
        mode: Int,
        allowExperimentalCellularOverride: Boolean
    ): Int = when (mode) {
        AudioManager.MODE_IN_COMMUNICATION -> (maxVoipAttemptsPerSession - attemptsInSession).coerceAtLeast(0)
        AudioManager.MODE_IN_CALL -> if (allowExperimentalCellularOverride) {
            (maxCellularAttemptsPerSession - attemptsInSession).coerceAtLeast(0)
        } else {
            0
        }
        else -> 0
    }
}
