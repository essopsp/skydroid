package app.skydroid.device

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.skydroid.agent.AgentEngine
import app.skydroid.agent.LogRepository
import app.skydroid.agent.Phase
import app.skydroid.data.AppSettings
import app.skydroid.data.SettingsRepository
import app.skydroid.ui.MainActivity
import app.skydroid.ui.overlay.AgentOverlayPanel
import app.skydroid.ui.overlay.FloatingBubble
import app.skydroid.ui.theme.SkyDroidTheme
import app.skydroid.voice.VoiceCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Minimal lifecycle for Compose inside a WindowManager overlay window. */
class OverlayComposeHost : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun start() {
        savedState.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/**
 * A glowing floating button (with a small status pill) that lives over other
 * apps while Accessibility is on. Tap it to open a compact ask panel; drag to
 * move it. It never takes over the screen unless opened.
 */
class FloatingOverlayController(
    private val context: Context,
    private val engine: AgentEngine,
    private val logs: LogRepository,
    private val settingsRepository: SettingsRepository,
    private val voice: VoiceCoordinator,
) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("skydroid_overlay", Context.MODE_PRIVATE)

    private var scope: CoroutineScope? = null
    private var service: AgentAccessibilityService? = null
    private var bubbleView: ComposeView? = null
    private var bubbleHost: OverlayComposeHost? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleVisible = false
    private var panelView: ComposeView? = null
    private var panelHost: OverlayComposeHost? = null
    private var panelShowing = false
    private var bubbleX = 0
    private var bubbleY = 0

    fun attach(service: AgentAccessibilityService) {
        main.post { attachOnMain(service) }
    }

    fun detach() {
        main.post { detachOnMain() }
    }

    private fun attachOnMain(service: AgentAccessibilityService) {
        if (this.service === service && bubbleHost != null) return
        detachOnMain()
        this.service = service
        val dm = service.resources.displayMetrics
        bubbleX = prefs.getInt("x", dm.widthPixels - dp(78)).coerceIn(0, (dm.widthPixels - dp(72)).coerceAtLeast(0))
        bubbleY = prefs.getInt("y", (dm.heightPixels * 0.42f).toInt()).coerceIn(0, (dm.heightPixels - dp(80)).coerceAtLeast(0))

        val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = coroutineScope
        createBubble(service)

        coroutineScope.launch {
            settingsRepository.settings.collect { settings ->
                setBubbleVisible(settings.floatingButton)
            }
        }
        coroutineScope.launch {
            engine.state.collect { state ->
                clampBubbleForState(state.phase != Phase.IDLE)
            }
        }
    }

    private fun detachOnMain() {
        scope?.cancel()
        scope = null
        hidePanel()
        val currentService = service
        if (bubbleVisible && bubbleView != null && currentService != null) {
            runCatching { windowManager(currentService).removeView(bubbleView) }
        }
        bubbleHost?.destroy()
        bubbleHost = null
        bubbleView = null
        bubbleParams = null
        bubbleVisible = false
        service = null
    }

    private fun createBubble(service: AgentAccessibilityService) {
        val host = OverlayComposeHost().also { it.start() }
        val view = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(host)
            setViewTreeViewModelStoreOwner(host)
            setViewTreeSavedStateRegistryOwner(host)
            setContent {
                SkyDroidTheme {
                    val state by engine.state.collectAsState()
                    FloatingBubble(
                        state = state,
                        onOpen = { showPanel() },
                        onDrag = { dx, dy -> moveBubble(dx, dy) },
                        onDragEnd = { saveBubblePosition() },
                    )
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bubbleX
            y = bubbleY
        }
        bubbleHost = host
        bubbleView = view
        bubbleParams = params
    }

    private fun setBubbleVisible(visible: Boolean) {
        val service = service ?: return
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        if (visible == bubbleVisible) return
        if (visible) {
            val added = runCatching {
                windowManager(service).addView(view, params)
                true
            }.getOrDefault(false)
            bubbleVisible = added
        } else {
            hidePanel()
            runCatching { windowManager(service).removeView(view) }
            bubbleVisible = false
        }
    }

    private fun moveBubble(dx: Float, dy: Float) {
        val service = service ?: return
        val params = bubbleParams ?: return
        val dm = service.resources.displayMetrics
        val widthBudget = if (engine.state.value.phase != Phase.IDLE) dp(255) else dp(72)
        params.x = (params.x + dx.toInt()).coerceIn(0, (dm.widthPixels - widthBudget).coerceAtLeast(0))
        params.y = (params.y + dy.toInt()).coerceIn(0, (dm.heightPixels - dp(84)).coerceAtLeast(0))
        bubbleX = params.x
        bubbleY = params.y
        if (bubbleVisible) {
            runCatching { windowManager(service).updateViewLayout(bubbleView, params) }
        }
    }

    private fun clampBubbleForState(active: Boolean) {
        val service = service ?: return
        val params = bubbleParams ?: return
        val dm = service.resources.displayMetrics
        val widthBudget = if (active) dp(255) else dp(72)
        val maxX = (dm.widthPixels - widthBudget).coerceAtLeast(0)
        val newX = params.x.coerceIn(0, maxX)
        if (newX != params.x) {
            params.x = newX
            bubbleX = newX
            if (bubbleVisible) {
                runCatching { windowManager(service).updateViewLayout(bubbleView, params) }
            }
        }
    }

    private fun saveBubblePosition() {
        prefs.edit().putInt("x", bubbleX).putInt("y", bubbleY).apply()
    }

    private fun showPanel() {
        if (panelShowing) return
        val service = service ?: return
        panelShowing = true
        val host = OverlayComposeHost().also { it.start() }
        val view = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(host)
            setViewTreeViewModelStoreOwner(host)
            setViewTreeSavedStateRegistryOwner(host)
            setContent {
                SkyDroidTheme {
                    val state by engine.state.collectAsState()
                    val settings by settingsRepository.settings.collectAsState(initial = AppSettings())
                    val allLogs by logs.logs.collectAsState()
                    val session = allLogs.firstOrNull { it.finishedAt == null } ?: allLogs.firstOrNull()
                    AgentOverlayPanel(
                        state = state,
                        settings = settings,
                        session = session,
                        onSubmit = { text ->
                            hidePanel()
                            engine.submitText(text)
                        },
                        onMic = {
                            hidePanel()
                            if (voice.hasMicPermission()) {
                                voice.start(settings.languageTag, settings.preferOnDeviceSpeech)
                            } else {
                                engine.showNotice("Allow the microphone in the SkyDroid app first. You can always type instead.")
                            }
                        },
                        onStop = {
                            voice.stop()
                            engine.stop()
                        },
                        onOpenApp = {
                            hidePanel()
                            openMainApp()
                        },
                        onDismiss = { hidePanel() },
                    )
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
        }
        panelHost = host
        panelView = view
        val added = runCatching {
            windowManager(service).addView(view, params)
            true
        }.getOrDefault(false)
        if (!added) {
            panelShowing = false
            cleanupPanel()
        }
    }

    private fun hidePanel() {
        if (!panelShowing && panelView == null) return
        panelShowing = false
        cleanupPanel()
    }

    private fun cleanupPanel() {
        val currentService = service
        if (currentService != null) {
            panelView?.let { view -> runCatching { windowManager(currentService).removeView(view) } }
        }
        panelHost?.destroy()
        panelHost = null
        panelView = null
    }

    private fun openMainApp() {
        val intent = Intent(context, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        val launchedFromService = service?.let { svc ->
            runCatching { svc.startActivity(intent) }
                .isSuccess
        } ?: false
        if (!launchedFromService) {
            runCatching { context.startActivity(intent) }
        }
    }

    private fun windowManager(service: AgentAccessibilityService): WindowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
