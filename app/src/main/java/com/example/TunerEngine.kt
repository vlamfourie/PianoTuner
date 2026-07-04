package com.example

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class PianoNote(
    val midiNumber: Int,
    val name: String,
    val frequency: Double
)

data class TunerState(
    val detectedFrequency: Double = 0.0,
    val closestNote: PianoNote? = null,
    val centsDeviation: Float = 0f,
    val rmsAmplitude: Float = 0f,
    val isQuiet: Boolean = true,
    val waveform: FloatArray = FloatArray(0),
    val targetNote: PianoNote? = null, // null means Auto Mode
    val isRecording: Boolean = false
)

class TunerEngine {
    private val sampleRate = 16000
    private val bufferSize = 2048 // 128ms buffer at 16kHz
    
    private val _tunerState = MutableStateFlow(TunerState())
    val tunerState: StateFlow<TunerState> = _tunerState
    
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val engineScope = CoroutineScope(Dispatchers.Default)
    
    private var activeAudioTrack: AudioTrack? = null
    private var toneJob: Job? = null

    // Generate MIDI notes mapping (A0 is key 1/MIDI 21, C8 is key 88/MIDI 108)
    val pianoNotes: List<PianoNote> = (21..108).map { midi ->
        val freq = 440.0 * 2.0.pow((midi - 69).toDouble() / 12.0)
        val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val name = noteNames[midi % 12] + (midi / 12 - 1)
        PianoNote(midi, name, freq)
    }

    @SuppressLint("MissingPermission")
    fun startListening() {
        if (_tunerState.value.isRecording) return
        
        val minBufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        
        val recordBufferSize = maxOf(minBufferSize, bufferSize * 2)
        
        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                recordBufferSize
            )
            
            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e("TunerEngine", "AudioRecord initialization failed")
                return
            }
            
            audioRecord?.startRecording()
            _tunerState.value = _tunerState.value.copy(isRecording = true)
            
            recordingJob = engineScope.launch {
                val audioBuffer = ShortArray(bufferSize)
                val floatBuffer = FloatArray(bufferSize)
                
                while (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val readResult = audioRecord?.read(audioBuffer, 0, bufferSize) ?: -1
                    if (readResult > 0) {
                        // Normalize samples to float between -1.0 and 1.0
                        for (i in 0 until readResult) {
                            floatBuffer[i] = audioBuffer[i] / 32768f
                        }
                        processAudio(floatBuffer, readResult)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("TunerEngine", "Error starting AudioRecord", e)
        }
    }

    fun stopListening() {
        recordingJob?.cancel()
        recordingJob = null
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (e: Exception) {
            Log.e("TunerEngine", "Error stopping AudioRecord", e)
        }
        audioRecord = null
        _tunerState.value = _tunerState.value.copy(
            isRecording = false,
            detectedFrequency = 0.0,
            closestNote = null,
            centsDeviation = 0f,
            isQuiet = true,
            waveform = FloatArray(0)
        )
    }

    private fun processAudio(buffer: FloatArray, size: Int) {
        // 1. Compute RMS to determine volume
        var sumSquares = 0f
        for (i in 0 until size) {
            sumSquares += buffer[i] * buffer[i]
        }
        val rms = sqrt(sumSquares / size)
        
        // Threshold to ignore background noise / silence
        val rmsThreshold = 0.006f 
        if (rms < rmsThreshold) {
            _tunerState.value = _tunerState.value.copy(
                rmsAmplitude = rms,
                isQuiet = true,
                waveform = buffer.copyOf(minOf(size, 256)) // pass a portion of the wave for visuals
            )
            return
        }
        
        // 2. Center Clipping (30% threshold) - significantly improves pitch detection accuracy
        var maxVal = 0f
        for (i in 0 until size) {
            val absVal = Math.abs(buffer[i])
            if (absVal > maxVal) maxVal = absVal
        }
        val clipThreshold = maxVal * 0.3f
        val clipped = FloatArray(size)
        for (i in 0 until size) {
            val v = buffer[i]
            clipped[i] = if (Math.abs(v) > clipThreshold) {
                if (v > 0) v - clipThreshold else v + clipThreshold
            } else {
                0f
            }
        }

        // 3. Autocorrelation Pitch Detection
        // Target frequency range: 50 Hz to 1200 Hz
        // At 16000 Hz sample rate:
        // Max lag (50 Hz) = 16000 / 50 = 320
        // Min lag (1200 Hz) = 16000 / 1200 = 13 (approx)
        val minLag = 13
        val maxLag = 320
        
        val r = FloatArray(maxLag + 1)
        var globalMaxCorr = 0f
        
        for (lag in minLag..maxLag) {
            var sum = 0f
            for (i in 0 until (size - lag)) {
                sum += clipped[i] * clipped[i + lag]
            }
            r[lag] = sum
            if (sum > globalMaxCorr) {
                globalMaxCorr = sum
            }
        }
        
        if (globalMaxCorr <= 0f) {
            return
        }

        // 4. Peak picking (find the first peak that is a high percentage of the absolute max to avoid octave errors)
        var peakLag = -1
        val peakThreshold = globalMaxCorr * 0.85f
        
        for (lag in minLag..(maxLag - 1)) {
            // Check if it is a local maximum
            if (r[lag] > r[lag - 1] && r[lag] > r[lag + 1]) {
                if (r[lag] >= peakThreshold) {
                    peakLag = lag
                    break
                }
            }
        }
        
        // Fallback to absolute max lag if no local peak found above threshold
        if (peakLag == -1) {
            var maxIndex = minLag
            var tempMax = r[minLag]
            for (lag in minLag..maxLag) {
                if (r[lag] > tempMax) {
                    tempMax = r[lag]
                    maxIndex = lag
                }
            }
            peakLag = maxIndex
        }

        // 5. Quadratic Interpolation for sub-sample accuracy
        var finalFrequency = 0.0
        if (peakLag > minLag && peakLag < maxLag) {
            val alpha = r[peakLag - 1]
            val beta = r[peakLag]
            val gamma = r[peakLag + 1]
            val denom = alpha - 2f * beta + gamma
            if (Math.abs(denom) > 1e-5) {
                val shift = (alpha - gamma) / (2f * denom)
                val refinedLag = peakLag + shift
                finalFrequency = sampleRate.toDouble() / refinedLag
            } else {
                finalFrequency = sampleRate.toDouble() / peakLag
            }
        } else {
            finalFrequency = sampleRate.toDouble() / peakLag
        }

        // Validate frequency is in a reasonable range
        if (finalFrequency < 40.0 || finalFrequency > 1500.0) {
            _tunerState.value = _tunerState.value.copy(
                rmsAmplitude = rms,
                isQuiet = true,
                waveform = buffer.copyOf(minOf(size, 256))
            )
            return
        }

        // 6. Map to closest note
        val targetNote = _tunerState.value.targetNote
        val closestNote: PianoNote
        
        if (targetNote != null) {
            closestNote = targetNote
        } else {
            // Find mathematically closest MIDI note
            val d = 69.0 + 12.0 * log2(finalFrequency / 440.0)
            val noteMidi = d.roundToInt().coerceIn(21, 108)
            closestNote = pianoNotes.firstOrNull { it.midiNumber == noteMidi } ?: pianoNotes[48] // default A4
        }
        
        // Calculate deviation in cents from the identified closestNote
        // cents = 1200 * log2(f_actual / f_target)
        val cents = 1200.0 * log2(finalFrequency / closestNote.frequency)
        
        // Limit cents deviation display to +/- 50 cents
        val displayCents = cents.toFloat().coerceIn(-50f, 50f)
        
        _tunerState.value = _tunerState.value.copy(
            detectedFrequency = finalFrequency,
            closestNote = closestNote,
            centsDeviation = displayCents,
            rmsAmplitude = rms,
            isQuiet = false,
            waveform = buffer.copyOf(minOf(size, 256))
        )
    }

    fun setTargetNote(note: PianoNote?) {
        _tunerState.value = _tunerState.value.copy(targetNote = note)
    }

    fun playReferenceTone(frequency: Double) {
        stopReferenceTone()
        
        toneJob = engineScope.launch {
            val sampleRate = 44100
            val numSamples = sampleRate * 2 // Play for 2 seconds
            val samples = ShortArray(numSamples)
            
            // Generate standard sine wave with smooth attack/decay envelope to prevent clicking
            for (i in 0 until numSamples) {
                val angle = 2.0 * Math.PI * i / (sampleRate / frequency)
                val rawSine = sin(angle)
                
                // Envelope
                val envelope = when {
                    i < 2000 -> i / 2000.0 // attack
                    i > numSamples - 8000 -> (numSamples - i) / 8000.0 // decay
                    else -> 1.0
                }
                
                samples[i] = (rawSine * Short.MAX_VALUE * 0.45 * envelope).toInt().toShort()
            }
            
            try {
                val track = AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    numSamples * 2,
                    AudioTrack.MODE_STATIC
                )
                
                activeAudioTrack = track
                track.write(samples, 0, numSamples)
                track.play()
            } catch (e: Exception) {
                Log.e("TunerEngine", "Error playing tone", e)
            }
        }
    }

    fun stopReferenceTone() {
        toneJob?.cancel()
        toneJob = null
        try {
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        } catch (e: Exception) {
            Log.e("TunerEngine", "Error releasing AudioTrack", e)
        }
        activeAudioTrack = null
    }
}
