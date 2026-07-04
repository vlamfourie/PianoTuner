package com.example

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TunerViewModel : ViewModel() {
    private val engine = TunerEngine()
    
    val tunerState: StateFlow<TunerState> = engine.tunerState
    val pianoNotes = engine.pianoNotes
    
    // Tracks microphone permission status
    private val _hasMicPermission = MutableStateFlow(false)
    val hasMicPermission: StateFlow<Boolean> = _hasMicPermission
    
    fun setMicPermissionGranted(granted: Boolean) {
        _hasMicPermission.value = granted
        if (granted) {
            startTuning()
        } else {
            stopTuning()
        }
    }
    
    fun startTuning() {
        if (_hasMicPermission.value) {
            engine.startListening()
        }
    }
    
    fun stopTuning() {
        engine.stopListening()
    }
    
    fun selectTargetNote(note: PianoNote?) {
        engine.setTargetNote(note)
    }
    
    fun playReferencePitch(note: PianoNote) {
        engine.playReferenceTone(note.frequency)
    }
    
    fun stopReferencePitch() {
        engine.stopReferenceTone()
    }
    
    override fun onCleared() {
        super.onCleared()
        engine.stopListening()
        engine.stopReferenceTone()
    }
}
