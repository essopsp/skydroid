package app.skydroid.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * On-device speech-to-text when the phone supports it, otherwise the phone's
 * default recognizer. Voice is never the only way: anything you can say, you
 * can type (VOICE-9). Speech is turned into text on the phone and SkyDroid
 * never saves audio (VOICE-6).
 */
class SpeechInput(private val context: Context) {

    sealed interface Event {
        data class Partial(val text: String) : Event
        data class Result(val text: String) : Event
        data class Failed(val message: String) : Event
    }

    var onEvent: ((Event) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var activeRequest = false
    private var generation = 0

    /** True from the moment listening is requested until it ends or is stopped. */
    fun isListening(): Boolean = activeRequest || listening

    fun start(languageTag: String, preferOnDevice: Boolean): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onEvent?.invoke(Event.Failed("Allow the microphone so SkyDroid can hear you. You can always type instead."))
            return false
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onEvent?.invoke(Event.Failed("Speech recognition isn't available on this phone. Type instead."))
            return false
        }
        stop()
        val myGeneration = ++generation
        activeRequest = true
        main.post {
            if (myGeneration != generation || !activeRequest) return@post
            val instance = createRecognizer(preferOnDevice)
            if (instance == null) {
                failAndCleanup(myGeneration, "Couldn't start speech recognition. Type instead.")
                return@post
            }
            recognizer = instance
            instance.setRecognitionListener(createListener(myGeneration))
            listening = true
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (preferOnDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                val tag = languageTag.trim()
                if (tag.isNotEmpty() && !tag.equals("auto", ignoreCase = true)) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                }
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            try {
                instance.startListening(intent)
            } catch (_: Exception) {
                failAndCleanup(myGeneration, "Couldn't start listening. Try again or type it.")
            }
        }
        return true
    }

    fun stop() {
        generation++
        activeRequest = false
        listening = false
        val current = recognizer
        recognizer = null
        if (current != null) {
            main.post {
                try {
                    current.cancel()
                } catch (_: Exception) {
                }
                try {
                    current.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun createRecognizer(preferOnDevice: Boolean): SpeechRecognizer? {
        return try {
            if (preferOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseRecognizer(generationAtStart: Int) {
        if (generationAtStart != generation) return
        val current = recognizer
        recognizer = null
        listening = false
        if (current != null) {
            main.post {
                try {
                    current.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun failAndCleanup(generationAtStart: Int, message: String) {
        if (generationAtStart != generation) return
        activeRequest = false
        listening = false
        releaseRecognizer(generationAtStart)
        generation++
        onEvent?.invoke(Event.Failed(message))
    }

    private fun createListener(generationAtStart: Int): android.speech.RecognitionListener =
        object : android.speech.RecognitionListener {
            private fun isCurrent(): Boolean = generationAtStart == generation

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isCurrent()) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) onEvent?.invoke(Event.Partial(text))
            }

            override fun onResults(results: Bundle?) {
                if (!isCurrent()) return
                activeRequest = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isEmpty()) {
                    failAndCleanup(generationAtStart, "Didn't catch that. Try again or type it.")
                } else {
                    releaseRecognizer(generationAtStart)
                    generation++
                    onEvent?.invoke(Event.Result(text))
                }
            }

            override fun onError(error: Int) {
                if (!isCurrent()) return
                val message = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    -> "Didn't catch that. Try again or type it."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Allow the microphone so SkyDroid can hear you. You can always type instead."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    -> "Speech recognition needs a connection or offline speech. Type instead."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        "Speech recognition is busy. Try again."
                    SpeechRecognizer.ERROR_AUDIO ->
                        "Couldn't read the microphone. Check that it isn't in use, or type instead."
                    else -> "Couldn't hear you. Try again or type it."
                }
                failAndCleanup(generationAtStart, message)
            }
        }
}
