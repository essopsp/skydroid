package app.skydroid.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.skydroid.SkyDroidApp
import app.skydroid.UiController
import app.skydroid.agent.Phase
import app.skydroid.data.AppSettings
import app.skydroid.ui.theme.SkyDroidTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_LISTEN = "app.skydroid.extra.LISTEN"
    }

    private val container get() = (application as SkyDroidApp).container
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory(container) }

    private var pendingListen = false
    private var askedNotifications = false
    private var uiController: UiController? = null

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            if (pendingListen) {
                pendingListen = false
                startListeningNow()
            }
        } else {
            pendingListen = false
            viewModel.onSpeechMissed("Allow the microphone so SkyDroid can hear you. You can always type instead.")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = object : UiController {
            override fun minimizeForAgent() {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) moveTaskToBack(true)
                }
            }

            override fun restoreAfterAgent() {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    try {
                        startActivity(
                            Intent(this@MainActivity, MainActivity::class.java).addFlags(
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
                            ),
                        )
                    } catch (_: Exception) {
                    }
                }
            }
        }
        uiController = controller
        container.uiController = controller

        val fresh = savedInstanceState == null
        val explicitListen = intent?.extras?.get(EXTRA_LISTEN)?.toString() == "true"
        if (explicitListen) intent?.removeExtra(EXTRA_LISTEN)

        if (fresh) {
            lifecycleScope.launch {
                val settings = container.settingsRepository.current()
                if (explicitListen || settings.listenOnOpen) {
                    startListening(auto = true, settings = settings)
                }
            }
        }

        setContent {
            SkyDroidTheme {
                SkyDroidRoot(
                    viewModel = viewModel,
                    onSubmit = { text ->
                        askNotificationPermissionOnce()
                        viewModel.submit(text)
                    },
                    onStartListening = {
                        askNotificationPermissionOnce()
                        startListening(auto = false)
                    },
                    onStop = {
                        container.voice.stop()
                        viewModel.stop()
                    },
                    onOpenAccessibility = { openAccessibilitySettings() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val explicit = intent.extras?.get(EXTRA_LISTEN)?.toString() == "true"
        if (explicit) {
            intent.removeExtra(EXTRA_LISTEN)
            askNotificationPermissionOnce()
            startListening(auto = false)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshAccessibility()
    }

    override fun onStop() {
        super.onStop()
        if (viewModel.state.value.phase == Phase.LISTENING) {
            container.voice.stop()
            viewModel.cancelListening()
        }
    }

    override fun onDestroy() {
        if (uiController != null && container.uiController === uiController) {
            container.uiController = null
        }
        uiController = null
        super.onDestroy()
    }

    private fun startListening(auto: Boolean, settings: AppSettings? = null) {
        if (viewModel.state.value.phase == Phase.LISTENING) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            if (auto) return
            pendingListen = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (settings != null) {
            container.voice.start(settings.languageTag, settings.preferOnDeviceSpeech)
        } else {
            startListeningNow()
        }
    }

    private fun startListeningNow() {
        val settings = viewModel.settings.value
        container.voice.start(settings.languageTag, settings.preferOnDeviceSpeech)
    }

    private fun askNotificationPermissionOnce() {
        if (askedNotifications) return
        askedNotifications = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            viewModel.showNotice("Open your phone's Settings → Accessibility and turn on SkyDroid.")
        }
    }
}
