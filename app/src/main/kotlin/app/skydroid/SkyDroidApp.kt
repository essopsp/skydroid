package app.skydroid

import android.app.Application
import android.content.Context
import app.skydroid.agent.AgentEngine
import app.skydroid.agent.LogRepository
import app.skydroid.data.SecretStore
import app.skydroid.data.SettingsRepository
import app.skydroid.device.AppLauncher
import app.skydroid.device.DeviceActions
import app.skydroid.device.FloatingOverlayController
import app.skydroid.device.OverlayController
import app.skydroid.llm.OpenAiCompatClient
import app.skydroid.voice.VoiceCoordinator
import kotlinx.serialization.json.Json

/** Lets the agent step aside to the app behind SkyDroid and come back with the answer. */
interface UiController {
    fun minimizeForAgent()
    fun restoreAfterAgent()
}

/** Manual dependency graph — small, explicit and fast to construct. */
class AppContainer(application: Context) {
    private val appContext = application.applicationContext

    @Volatile
    var uiController: UiController? = null

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }

    val settingsRepository: SettingsRepository = SettingsRepository(appContext, SecretStore())
    val logs: LogRepository = LogRepository(appContext, json)
    val appLauncher: AppLauncher = AppLauncher(appContext)
    val deviceActions: DeviceActions = DeviceActions(appContext, appLauncher)
    val overlay: OverlayController = OverlayController(appContext)
    val llm: OpenAiCompatClient = OpenAiCompatClient(json)
    val engine: AgentEngine = AgentEngine(
        context = appContext,
        settingsRepository = settingsRepository,
        llm = llm,
        json = json,
        appLauncher = appLauncher,
        deviceActions = deviceActions,
        overlay = overlay,
        logs = logs,
    )
    val voice: VoiceCoordinator = VoiceCoordinator(appContext, engine)
    val floatingOverlay: FloatingOverlayController = FloatingOverlayController(
        context = appContext,
        engine = engine,
        logs = logs,
        settingsRepository = settingsRepository,
        voice = voice,
    )
}

class SkyDroidApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
