package app.skydroid.device

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import app.skydroid.SkyDroidApp

/**
 * The single component that can read the screen and act on it. Everything
 * else asks this service through [instance]; the system owns its lifecycle.
 */
class AgentAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AgentAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        (application as SkyDroidApp).container.floatingOverlay.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // The tree is read on demand, so no event bookkeeping is needed.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        (application as SkyDroidApp).container.floatingOverlay.detach()
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        (application as SkyDroidApp).container.floatingOverlay.detach()
        if (instance === this) instance = null
        super.onDestroy()
    }
}
