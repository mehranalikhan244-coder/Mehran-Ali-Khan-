package com.example.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class AssistantVoiceManager(
    private val context: Context,
    private val onSpeakStart: () -> Unit,
    private val onSpeakDone: () -> Unit,
    private val onSpeechVolumeChanged: (Float) -> Unit,
    private val onSpeechResult: (String) -> Unit,
    private val onSpeechPartialResult: (String) -> Unit,
    private val onSpeechStateChanged: (VoiceState) -> Unit,
    private val onSpeechError: (String) -> Unit
) : TextToSpeech.OnInitListener {

    enum class VoiceState {
        IDLE, LISTENING, THINKING, SPEAKING
    }

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsInitialized = false
    private var isTtsMuted = false

    init {
        tts = TextToSpeech(context, this)
        initializeSpeechRecognizer()
    }

    private fun initializeSpeechRecognizer() {
        // Run on main thread context checking helper
        try {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            onSpeechStateChanged(VoiceState.LISTENING)
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {
                            // Normalize volume
                            val normalizedVolume = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                            onSpeechVolumeChanged(normalizedVolume)
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            onSpeechStateChanged(VoiceState.THINKING)
                        }

                        override fun onError(error: Int) {
                            val message = when (error) {
                                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                                SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                                SpeechRecognizer.ERROR_NETWORK -> "Network error"
                                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                                SpeechRecognizer.ERROR_NO_MATCH -> "No speech matching"
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer is busy"
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech input timeout"
                                else -> "Speech engine error ($error)"
                            }
                            Log.e("VoiceManager", "Speech error: $message")
                            
                            // Don't flood screens with common match errors
                            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                                onSpeechError(message)
                            }
                            onSpeechStateChanged(VoiceState.IDLE)
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull() ?: ""
                            if (text.isNotEmpty()) {
                                onSpeechResult(text)
                            } else {
                                onSpeechStateChanged(VoiceState.IDLE)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull() ?: ""
                            if (text.isNotEmpty()) {
                                onSpeechPartialResult(text)
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            } else {
                Log.w("VoiceManager", "Speech recognizer is not available.")
            }
        } catch (e: Exception) {
            Log.e("VoiceManager", "SpeechRecognizer error: ${e.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.getAvailableLocales().firstOrNull { it.language == "en" } ?: Locale.getDefault())
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("VoiceManager", "English/Default language not supported.")
            } else {
                isTtsInitialized = true
                Log.d("VoiceManager", "TTS Engine successfully initialized")
            }
        } else {
            Log.e("VoiceManager", "TTS initialization failed.")
        }
    }

    fun startListening() {
        stopSpeaking()
        if (speechRecognizer != null) {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                onSpeechError("Error starting speech: ${e.localizedMessage}")
                onSpeechStateChanged(VoiceState.IDLE)
            }
        } else {
            onSpeechError("Offline Mode: Speech engine not configured on this emulator. Plase use text typing or simulated mic.")
            onSpeechStateChanged(VoiceState.IDLE)
        }
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
    }

    fun cancelListening() {
        speechRecognizer?.cancel()
        onSpeechStateChanged(VoiceState.IDLE)
    }

    fun speak(text: String) {
        if (isTtsMuted || !isTtsInitialized) {
            onSpeakStart()
            onSpeakDone()
            return
        }

        stopSpeaking()
        onSpeakStart()
        onSpeechStateChanged(VoiceState.SPEAKING)

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "siri_utterance")
        }

        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                // UI updates if needed
            }

            override fun onDone(utteranceId: String?) {
                onSpeakDone()
            }

            override fun onError(utteranceId: String?) {
                onSpeakDone()
            }
        })

        // Filter Markdown before speaking
        val speakText = text
            .replace(Regex("\\[(.*?)\\]"), "") // Remove Action Tags
            .replace(Regex("[*#_`]"), "") // Remove markdown characters
            .trim()

        tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, params, "siri_utterance")
    }

    fun stopSpeaking() {
        if (tts?.isSpeaking == true) {
            tts?.stop()
        }
    }

    fun setMuted(muted: Boolean) {
        isTtsMuted = muted
        if (muted) {
            stopSpeaking()
        }
    }

    fun isMuted(): Boolean = isTtsMuted

    fun isListening(): Boolean {
        // Simple indicator
        return speechRecognizer != null
    }

    fun onDestroy() {
        try {
            tts?.shutdown()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e("VoiceManager", "Error in shutdown: ${e.message}")
        }
    }
}
