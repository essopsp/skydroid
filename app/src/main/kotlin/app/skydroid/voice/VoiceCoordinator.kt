package app.skydroid.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.skydroid.agent.AgentEngine
import app.skydroid.agent.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * One shared voice input for both the app screen and the floating overlay.
 * Speech becomes text on the phone and is never saved.
 */
class VoiceCoordinator(private val context: Context, private val engine: AgentEngine) {

    private val speechInput = SpeechInput(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        speechInput.onEvent = { event ->
            when (event) {
                is SpeechInput.Event.Partial -> engine.updatePartialTranscript(event.text)
                is SpeechInput.Event.Result -> engine.submitText(event.text, fromVoice = true)
                is SpeechInput.Event.Failed -> {
                    if (engine.state.value.phase == Phase.LISTENING) {
                        engine.onSpeechMissed(event.message)
                    } else {
                        engine.showNotice(event.message)
                    }
                }
            }
        }
        scope.launch {
            engine.state.collect { state ->
                if (state.phase != Phase.LISTENING && speechInput.isListening()) {
                    speechInput.stop()
                }
            }
        }
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun start(languageTag: String, preferOnDevice: Boolean): Boolean {
        if (!hasMicPermission()) {
            engine.showNotice("Allow the microphone in the SkyDroid app first. You can always type instead.")
            return false
        }
        val started = speechInput.start(languageTag, preferOnDevice)
        if (started) engine.beginListening()
        return started
    }

    fun stop() {
        speechInput.stop()
    }

    fun isListening(): Boolean = speechInput.isListening()
}
