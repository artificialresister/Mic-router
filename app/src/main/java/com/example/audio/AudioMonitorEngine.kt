package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import com.example.model.AudioCaptureProfile
import com.example.model.EchoCaptureSummary
import com.example.model.EchoTestState
import com.example.model.MeterSnapshot
import com.example.model.MicDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class AudioMonitorEngine(
    private val context: Context,
    private val routeController: AudioRouteController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _meter = MutableStateFlow(MeterSnapshot())
    val meter: StateFlow<MeterSnapshot> = _meter.asStateFlow()

    private val _isMonitoring = MutableStateFlow(false)
    val isMonitoring: StateFlow<Boolean> = _isMonitoring.asStateFlow()

    private val _echoState = MutableStateFlow(EchoTestState.IDLE)
    val echoState: StateFlow<EchoTestState> = _echoState.asStateFlow()

    private val _echoProgress = MutableStateFlow(0f)
    val echoProgress: StateFlow<Float> = _echoProgress.asStateFlow()

    private val _echoDurationSec = MutableStateFlow(0f)
    val echoDurationSec: StateFlow<Float> = _echoDurationSec.asStateFlow()

    private val _hasRecordedClip = MutableStateFlow(false)
    val hasRecordedClip: StateFlow<Boolean> = _hasRecordedClip.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var captureJob: Job? = null
    private var playbackJob: Job? = null
    private var peakHoldDb: Float = -60f
    private var lastSampleRate: Int = DEFAULT_SAMPLE_RATE
    private var recordedClipSampleRate: Int = DEFAULT_SAMPLE_RATE
    private var lastMuted: Boolean = false
    private var currentClipFile: File = File(context.cacheDir, "mic_switch_echo_test.pcm")

    @Volatile
    private var activeSessionToken: Long = 0L

    private var onEchoCompleted: ((EchoCaptureSummary) -> Unit)? = null

    fun setEchoCompletedListener(listener: (EchoCaptureSummary) -> Unit) {
        onEchoCompleted = listener
    }

    fun setMutedFlag(muted: Boolean) {
        lastMuted = muted
    }

    fun resetPeakHold() {
        peakHoldDb = _meter.value.peakDb
        _meter.value = _meter.value.copy(peakHoldDb = peakHoldDb)
    }

    fun clearError() {
        _lastError.value = null
    }

    fun startMonitoring(
        targetDevice: MicDevice?,
        profile: AudioCaptureProfile
    ) {
        stopPlayback()
        val previousJob = captureJob
        val token = ++activeSessionToken
        _lastError.value = null

        captureJob = scope.launch {
            previousJob?.cancel()
            previousJob?.join()
            if (token != activeSessionToken) return@launch
            runCaptureLoop(
                targetDevice = targetDevice,
                profile = profile,
                recordEcho = false,
                sessionToken = token
            )
        }
    }

    fun stopMonitoring() {
        activeSessionToken++
        if (_echoState.value == EchoTestState.RECORDING) {
            _echoState.value = EchoTestState.IDLE
        }
        captureJob?.cancel()
        captureJob = null
        isCapturingInApp = false
        activeAudioSessionId = null
        _isMonitoring.value = false
        _meter.value = MeterSnapshot(
            waveform = List(WAVEFORM_BARS) { 0f },
            activeSampleRateHz = lastSampleRate
        )
    }

    fun startEchoRecording(
        targetDevice: MicDevice?,
        profile: AudioCaptureProfile
    ) {
        stopPlayback()
        val previousJob = captureJob
        val token = ++activeSessionToken
        _lastError.value = null
        _echoProgress.value = 0f
        _echoState.value = EchoTestState.RECORDING

        captureJob = scope.launch {
            previousJob?.cancel()
            previousJob?.join()
            if (token != activeSessionToken) return@launch
            runCaptureLoop(
                targetDevice = targetDevice,
                profile = profile,
                recordEcho = true,
                sessionToken = token
            )
        }
    }

    fun stopEchoRecording() {
        if (_echoState.value == EchoTestState.RECORDING) {
            captureJob?.cancel()
            captureJob = null
        }
    }

    fun startEchoPlayback() {
        if (!currentClipFile.exists() || currentClipFile.length() == 0L) {
            _lastError.value = "Record an Echo Test clip first."
            return
        }
        val previousCapture = captureJob
        activeSessionToken++
        captureJob = null
        if (_echoState.value == EchoTestState.RECORDING) {
            _echoState.value = EchoTestState.IDLE
        }
        _isMonitoring.value = false
        val previousPlayback = playbackJob
        _echoState.value = EchoTestState.PLAYING
        _echoProgress.value = 0f

        playbackJob = scope.launch {
            previousCapture?.cancel()
            previousCapture?.join()
            previousPlayback?.cancel()
            previousPlayback?.join()
            val totalBytes = currentClipFile.length()
            if (totalBytes <= 0L) {
                _lastError.value = "Record an Echo Test clip first."
                _echoState.value = EchoTestState.IDLE
                return@launch
            }
            val sampleRate = recordedClipSampleRate
            val channelMask = AudioFormat.CHANNEL_OUT_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = max(
                AudioTrack.getMinBufferSize(sampleRate, channelMask, encoding),
                4096
            )

            var track: AudioTrack? = null
            var fis: FileInputStream? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(encoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelMask)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                fis = FileInputStream(currentClipFile)
                val buffer = ByteArray(2048)
                var playedBytes = 0L

                while (isActive) {
                    val read = fis.read(buffer)
                    if (read <= 0) break
                    val written = track.write(buffer, 0, read)
                    if (written > 0) {
                        playedBytes += written
                        _echoProgress.value = (playedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    }
                }
                _echoProgress.value = 1f
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _lastError.value = "Playback error: ${ex.message ?: ex.javaClass.simpleName}"
            } finally {
                runCatching { fis?.close() }
                runCatching { track?.stop() }
                runCatching { track?.release() }
                _echoState.value = EchoTestState.IDLE
            }
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        if (_echoState.value == EchoTestState.PLAYING) {
            _echoState.value = EchoTestState.IDLE
        }
    }

    fun clearEchoClip() {
        stopPlayback()
        runCatching { if (currentClipFile.exists()) currentClipFile.delete() }
        _hasRecordedClip.value = false
        _echoProgress.value = 0f
        _echoDurationSec.value = 0f
    }

    fun release() {
        stopPlayback()
        stopMonitoring()
        scope.cancel()
    }

    @SuppressLint("MissingPermission")
    private suspend fun runCaptureLoop(
        targetDevice: MicDevice?,
        profile: AudioCaptureProfile,
        recordEcho: Boolean,
        sessionToken: Long
    ) {
        val sampleRate = chooseSampleRate(targetDevice)
        lastSampleRate = sampleRate
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
        if (minBuffer <= 0) {
            if (sessionToken == activeSessionToken) {
                _lastError.value = "Audio input format not supported on this device."
                _isMonitoring.value = false
                if (recordEcho) _echoState.value = EchoTestState.IDLE
            }
            return
        }

        val bufferSizeBytes = max(minBuffer * 2, 4096)
        var recorder: AudioRecord? = null
        var fos: FileOutputStream? = null

        val waveform = ArrayDeque<Float>(WAVEFORM_BARS).apply {
            repeat(WAVEFORM_BARS) { addLast(0f) }
        }
        val maxEchoBytes = (sampleRate * 2 * MAX_ECHO_SECONDS)
        var recordedBytes = 0L
        var sumDb = 0.0
        var dbSampleCount = 0
        var maxPeakDb = -60f
        var verifiedHardwareName = targetDevice?.name ?: "Default Mic"
        var verifiedHardwareType: Int? = targetDevice?.type

        try {
            recorder = AudioRecord(
                profile.audioSource,
                sampleRate,
                channelConfig,
                encoding,
                bufferSizeBytes
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                // Retry with standard MIC source if UNPROCESSED/CAMCORDER isn't supported
                recorder.release()
                recorder = AudioRecord(
                    android.media.MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    channelConfig,
                    encoding,
                    bufferSizeBytes
                )
            }
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                if (sessionToken == activeSessionToken) {
                    _lastError.value = "Unable to initialize microphone capture."
                }
                return
            }

            if (targetDevice != null) {
                val applied = runCatching { recorder.setPreferredDevice(targetDevice.deviceInfo) }
                    .getOrDefault(false)
                if (!applied) {
                    routeController.recordEvent("setPreferredDevice(${targetDevice.name}) declined by OS")
                }
            }

            if (recordEcho) {
                currentClipFile = File(context.cacheDir, "mic_switch_echo_test.pcm")
                fos = FileOutputStream(currentClipFile)
                recordedClipSampleRate = sampleRate
            }

            recorder.startRecording()
            if (sessionToken == activeSessionToken) {
                activeAudioSessionId = runCatching { recorder.audioSessionId }.getOrNull()
                isCapturingInApp = true
                _isMonitoring.value = true
                peakHoldDb = -60f
            }

            val shortBuffer = ShortArray(1024)
            val byteBuffer = ByteArray(shortBuffer.size * 2)
            var frameCount = 0

            while (coroutineScopeActive()) {
                val readCount = recorder.read(shortBuffer, 0, shortBuffer.size)
                if (readCount <= 0) {
                    if (readCount == AudioRecord.ERROR_INVALID_OPERATION ||
                        readCount == AudioRecord.ERROR_BAD_VALUE
                    ) {
                        _lastError.value = "Microphone read interrupted."
                        break
                    }
                    continue
                }

                // Periodically inspect actual OS routed device for truthful feedback
                if (frameCount % 12 == 0) {
                    val routed: AudioDeviceInfo? = runCatching { recorder.routedDevice }.getOrNull()
                    if (routed != null) {
                        verifiedHardwareType = routed.type
                        val product = routed.productName?.toString()?.trim().orEmpty()
                        verifiedHardwareName = if (product.isNotBlank() &&
                            !product.lowercase().startsWith("sdk_gphone") &&
                            product.lowercase() != "unknown"
                        ) {
                            product
                        } else {
                            routeController.friendlyNameForDeviceType(routed.type)
                        }
                    }
                }
                frameCount++

                var sumSq = 0.0
                var maxAbs = 0
                for (i in 0 until readCount) {
                    val sample = if (lastMuted) 0 else shortBuffer[i].toInt()
                    sumSq += (sample * sample).toDouble()
                    val a = abs(sample)
                    if (a > maxAbs) maxAbs = a

                    if (recordEcho) {
                        byteBuffer[i * 2] = (sample and 0xFF).toByte()
                        byteBuffer[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
                    }
                }

                val rms = sqrt(sumSq / readCount)
                val rmsDb = if (rms < 1.0) -60f else (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-60f, 0f)
                val peakDb = if (maxAbs < 1) -60f else (20.0 * log10(maxAbs / 32768.0)).toFloat().coerceIn(-60f, 0f)
                peakHoldDb = if (peakDb >= peakHoldDb) peakDb else (peakHoldDb - 0.35f).coerceAtLeast(peakDb)

                val normalized = ((rmsDb + 56f) / 56f).coerceIn(0f, 1f)
                waveform.removeFirst()
                waveform.addLast(normalized)

                if (sessionToken == activeSessionToken) {
                    _meter.value = MeterSnapshot(
                        rmsDb = rmsDb,
                        peakDb = peakDb,
                        peakHoldDb = peakHoldDb,
                        normalizedLevel = normalized,
                        waveform = waveform.toList(),
                        isClipping = peakDb >= -1.0f,
                        routedDeviceName = verifiedHardwareName,
                        routedDeviceType = verifiedHardwareType,
                        activeSampleRateHz = sampleRate
                    )
                }

                if (recordEcho && fos != null) {
                    val bytesToWrite = readCount * 2
                    fos.write(byteBuffer, 0, bytesToWrite)
                    recordedBytes += bytesToWrite
                    sumDb += rmsDb
                    dbSampleCount++
                    if (peakDb > maxPeakDb) maxPeakDb = peakDb

                    val progress = (recordedBytes.toFloat() / maxEchoBytes.toFloat()).coerceIn(0f, 1f)
                    if (sessionToken == activeSessionToken) {
                        _echoProgress.value = progress
                        _echoDurationSec.value = recordedBytes.toFloat() / (sampleRate * 2f)
                    }

                    if (recordedBytes >= maxEchoBytes) {
                        break
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (sec: SecurityException) {
            if (sessionToken == activeSessionToken) {
                _lastError.value = "Microphone permission is required to monitor input levels."
            }
        } catch (ex: Exception) {
            if (sessionToken == activeSessionToken) {
                _lastError.value = "Audio engine error: ${ex.message ?: ex.javaClass.simpleName}"
            }
        } finally {
            runCatching { fos?.flush() }
            runCatching { fos?.close() }
            runCatching {
                if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            }
            runCatching { recorder?.release() }

            if (sessionToken == activeSessionToken) {
                isCapturingInApp = false
                activeAudioSessionId = null
                _isMonitoring.value = false

                if (recordEcho) {
                    val duration = recordedBytes.toFloat() / (sampleRate * 2f)
                    _hasRecordedClip.value = recordedBytes > 0L
                    _echoDurationSec.value = duration
                    _echoState.value = EchoTestState.IDLE
                    _echoProgress.value = 0f

                    if (duration >= 0.3f && dbSampleCount > 0) {
                        val avgDb = (sumDb / dbSampleCount).toFloat()
                        val summary = EchoCaptureSummary(
                            id = System.currentTimeMillis(),
                            micName = targetDevice?.name ?: "Default Mic",
                            category = targetDevice?.category ?: com.example.model.MicCategory.BUILT_IN,
                            verifiedHardwareName = verifiedHardwareName,
                            durationSec = duration,
                            avgDb = avgDb,
                            peakDb = maxPeakDb,
                            sampleRateHz = sampleRate,
                            profileLabel = profile.shortLabel,
                            timestampLabel = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                        )
                        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                            onEchoCompleted?.invoke(summary)
                        }
                    }
                }
            } else if (recordEcho && recordedBytes > 0L) {
                _hasRecordedClip.value = true
                _echoDurationSec.value = recordedBytes.toFloat() / (sampleRate * 2f)
            }
        }
    }

    private suspend fun coroutineScopeActive(): Boolean {
        return kotlinx.coroutines.currentCoroutineContext().isActive
    }

    private fun chooseSampleRate(device: MicDevice?): Int {
        val supported = device?.sampleRatesHz.orEmpty()
        return when {
            supported.contains(48000) -> 48000
            supported.contains(44100) -> 44100
            supported.contains(16000) -> 16000
            supported.isNotEmpty() -> supported.max().coerceAtMost(48000)
            else -> DEFAULT_SAMPLE_RATE
        }
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE = 44100
        const val WAVEFORM_BARS = 44
        const val MAX_ECHO_SECONDS = 10

        @Volatile
        var isCapturingInApp: Boolean = false

        @Volatile
        var activeAudioSessionId: Int? = null
    }
}
