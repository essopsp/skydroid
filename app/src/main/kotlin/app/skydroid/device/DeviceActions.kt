package app.skydroid.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import app.skydroid.agent.ActionException
import app.skydroid.agent.AgentStep
import app.skydroid.agent.PausedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class OpenedApp(val summary: String, val packageName: String)

class DeviceActions(
    private val appContext: Context,
    private val appLauncher: AppLauncher,
) {

    suspend fun tap(service: AccessibilityService, snapshot: ScreenSnapshot, step: AgentStep): String {
        val captured = step.id?.let { snapshot.node(it) }
        if (captured != null) {
            return withContext(Dispatchers.Main.immediate) {
                checkScreenStillThere(service, snapshot)
                verifyNodeIdentity(captured)
                val target = captured.clickTarget
                if (target != null) {
                    val targetAlive = target.refresh()
                    if (targetAlive && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return@withContext "Tapped ${describeCaptured(captured)}."
                    }
                }
                // Gesture fallback at the control's current position, not the old one.
                val center = currentCenterOf(captured.clickTarget, captured.info)
                    ?: throw PausedException("The target changed. Ask again.")
                val ok = dispatchTap(center.first, center.second)
                if (!ok) throw ActionException("The tap didn't go through.")
                "Tapped ${describeCaptured(captured)}."
            }
        }
        val x = step.x ?: throw ActionException("Tap needs a position.")
        val y = step.y ?: throw ActionException("Tap needs a position.")
        return withContext(Dispatchers.Main.immediate) {
            val (width, height) = screenSize(service)
            val px = normToPx(x, width)
            val py = normToPx(y, height)
            val ok = dispatchTap(px, py)
            if (!ok) throw ActionException("The tap didn't go through.")
            "Tapped at ($px, $py)."
        }
    }

    suspend fun longPress(service: AccessibilityService, snapshot: ScreenSnapshot, step: AgentStep): String {
        val captured = step.id?.let { snapshot.node(it) }
        if (captured != null) {
            return withContext(Dispatchers.Main.immediate) {
                checkScreenStillThere(service, snapshot)
                verifyNodeIdentity(captured)
                val target = captured.longClickTarget
                if (target != null) {
                    val targetAlive = target.refresh()
                    if (targetAlive && target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                        return@withContext "Long-pressed ${describeCaptured(captured)}."
                    }
                }
                val center = currentCenterOf(captured.longClickTarget, captured.info)
                    ?: throw PausedException("The target changed. Ask again.")
                val ok = dispatchLongPress(center.first, center.second)
                if (!ok) throw ActionException("The long press didn't go through.")
                "Long-pressed ${describeCaptured(captured)}."
            }
        }
        val x = step.x ?: throw ActionException("Long press needs a position.")
        val y = step.y ?: throw ActionException("Long press needs a position.")
        return withContext(Dispatchers.Main.immediate) {
            val (width, height) = screenSize(service)
            val px = normToPx(x, width)
            val py = normToPx(y, height)
            val ok = dispatchLongPress(px, py)
            if (!ok) throw ActionException("The long press didn't go through.")
            "Long-pressed at ($px, $py)."
        }
    }

    suspend fun swipe(service: AccessibilityService, step: AgentStep): String {
        val x1 = step.x ?: throw ActionException("Swipe needs a start position.")
        val y1 = step.y ?: throw ActionException("Swipe needs a start position.")
        val x2 = step.x2 ?: throw ActionException("Swipe needs an end position.")
        val y2 = step.y2 ?: throw ActionException("Swipe needs an end position.")
        return withContext(Dispatchers.Main.immediate) {
            val (width, height) = screenSize(service)
            val ok = dispatchSwipe(
                normToPx(x1, width), normToPx(y1, height),
                normToPx(x2, width), normToPx(y2, height),
                durationMs = 300,
            )
            if (!ok) throw ActionException("The swipe didn't go through.")
            "Swiped from ($x1, $y1) to ($x2, $y2)."
        }
    }

    suspend fun scroll(
        service: AccessibilityService,
        snapshot: ScreenSnapshot?,
        direction: String,
        amount: Int,
    ): String {
        return withContext(Dispatchers.Main.immediate) {
            val (width, height) = screenSize(service)
            val scrollable = snapshot?.capturedNodes
                ?.map { it.node }
                ?.filter { it.flags.scrollable && it.bounds.isValid }
                ?.maxByOrNull { it.bounds.width.toLong() * it.bounds.height }
            val area = scrollable?.bounds ?: NodeBounds(0, 0, width, height)
            val fraction = 0.12f + 0.5f * (amount.coerceIn(1, 3000) / 3000f)
            val cx = area.centerX.toFloat()
            val cy = area.centerY.toFloat()
            val inset = 8f
            val ok = when (direction) {
                "down" -> {
                    // Finger moves up, so the page moves down.
                    val half = area.height * fraction * 0.5f
                    val startY = (cy + half).coerceAtMost(area.bottom - inset)
                    val endY = (cy - half).coerceAtLeast(area.top + inset)
                    dispatchSwipe(cx, startY, cx, endY, 280)
                }
                "up" -> {
                    val half = area.height * fraction * 0.5f
                    val startY = (cy - half).coerceAtLeast(area.top + inset)
                    val endY = (cy + half).coerceAtMost(area.bottom - inset)
                    dispatchSwipe(cx, startY, cx, endY, 280)
                }
                "right" -> {
                    val half = area.width * fraction * 0.5f
                    val startX = (cx + half).coerceAtMost(area.right - inset)
                    val endX = (cx - half).coerceAtLeast(area.left + inset)
                    dispatchSwipe(startX, cy, endX, cy, 280)
                }
                "left" -> {
                    val half = area.width * fraction * 0.5f
                    val startX = (cx - half).coerceAtLeast(area.left + inset)
                    val endX = (cx + half).coerceAtMost(area.right - inset)
                    dispatchSwipe(startX, cy, endX, cy, 280)
                }
                else -> throw ActionException("Unknown scroll direction.")
            }
            if (!ok) throw ActionException("The scroll didn't go through.")
            "Scrolled $direction."
        }
    }

    suspend fun typeText(
        service: AccessibilityService,
        snapshot: ScreenSnapshot,
        text: String,
        fromAi: Boolean,
    ): String {
        return withContext(Dispatchers.Main.immediate) {
            checkScreenStillThere(service, snapshot)
            val root = service.rootInActiveWindow ?: throw ActionException("No screen to type on.")
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused == null || !focused.isEditable) {
                throw ActionException("No text field is focused. Tap a text field first.")
            }
            if (fromAi && focused.isPassword) {
                throw ActionException("SkyDroid won't enter passwords or credentials. Type them yourself.")
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (!focused.isFocused) focused.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (!ok) {
                throw ActionException("This text field didn't accept the text. Nothing was typed.")
            }
            if (text.length <= 40) "Typed “${visibleText(text)}”." else "Typed ${text.length} characters."
        }
    }

    suspend fun press(service: AccessibilityService, key: String): String {
        return withContext(Dispatchers.Main.immediate) {
            val action = when (key) {
                "back" -> AccessibilityService.GLOBAL_ACTION_BACK
                "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                "quicksettings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                "enter" -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        throw ActionException("Enter isn't supported on this Android version.")
                    }
                    val root = service.rootInActiveWindow
                    val focused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    if (focused == null || !focused.isEditable) {
                        throw ActionException("No text field is focused.")
                    }
                    val ok = focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    if (!ok) throw ActionException("Enter didn't go through.")
                    return@withContext "Pressed enter."
                }
                else -> throw ActionException("Unsupported key.")
            }
            val ok = service.performGlobalAction(action)
            if (!ok) throw ActionException("The $key button didn't respond.")
            "Pressed $key."
        }
    }

    suspend fun openApp(query: String): OpenedApp {
        return when (val result = appLauncher.launch(query)) {
            is AppLaunchResult.Launched -> OpenedApp("Opened ${result.appLabel}.", result.packageName)
            is AppLaunchResult.Failed -> throw ActionException(result.message)
        }
    }

    suspend fun screenshot(service: AccessibilityService): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        var bitmap = takeScreenshot(service)
        if (bitmap == null) {
            delay(380)
            bitmap = takeScreenshot(service)
        }
        return bitmap
    }

    private suspend fun takeScreenshot(service: AccessibilityService): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                try {
                    service.takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        service.mainExecutor,
                        object : AccessibilityService.TakeScreenshotCallback {
                            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                                val bitmap = try {
                                    val wrapped = Bitmap.wrapHardwareBuffer(
                                        screenshot.hardwareBuffer,
                                        screenshot.colorSpace,
                                    )
                                    wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                } catch (_: Throwable) {
                                    null
                                } finally {
                                    screenshot.hardwareBuffer.close()
                                }
                                if (cont.isActive) cont.resume(bitmap)
                            }

                            override fun onFailure(errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        },
                    )
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private suspend fun checkScreenStillThere(service: AccessibilityService, snapshot: ScreenSnapshot) {
        val currentPackage = ScreenReader.activePackage(service)
        if (currentPackage != null && currentPackage != snapshot.frame.packageName) {
            throw PausedException("The screen changed. Ask again.")
        }
    }

    /**
     * The same control may shift a few pixels while a layout settles, so
     * identity is verified by refreshing the node and comparing its label.
     * A control whose label changed is a different target and stops.
     */
    private fun verifyNodeIdentity(captured: CapturedNode) {
        if (!captured.info.refresh()) throw PausedException("The target changed. Ask again.")
        val node = captured.info
        val password = node.isPassword
        val rawText = node.text?.toString()?.trim().orEmpty()
        val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
        val currentLabel = if (password) "••••" else rawText.takeIf { it.isNotEmpty() } ?: rawDesc.takeIf { it.isNotEmpty() }
        if (currentLabel != captured.node.label) {
            throw PausedException("The target changed. Ask again.")
        }
    }

    private fun currentCenterOf(preferred: AccessibilityNodeInfo?, fallback: AccessibilityNodeInfo): Pair<Float, Float>? {
        val candidates = listOfNotNull(preferred, fallback)
        for (candidate in candidates) {
            val rect = Rect()
            candidate.getBoundsInScreen(rect)
            if (!rect.isEmpty) return rect.exactCenterX() to rect.exactCenterY()
        }
        return null
    }

    private fun describeCaptured(captured: CapturedNode): String {
        val label = captured.node.label
        return if (label.isNullOrBlank()) "the control" else "“${visibleText(label)}”"
    }

    private fun visibleText(text: String): String {
        val clean = text.replace("\n", " ").replace("\r", " ").trim()
        return if (clean.length > 60) clean.take(60) + "…" else clean
    }

    private fun sameBounds(a: Rect, b: Rect): Boolean =
        kotlin.math.abs(a.left - b.left) <= 2 &&
            kotlin.math.abs(a.top - b.top) <= 2 &&
            kotlin.math.abs(a.right - b.right) <= 2 &&
            kotlin.math.abs(a.bottom - b.bottom) <= 2

    private fun screenSize(service: AccessibilityService): Pair<Int, Int> {
        val metrics = service.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun normToPx(value: Float, size: Int): Float =
        (value / 1000f * size).coerceIn(0f, (size - 1).toFloat())

    private suspend fun dispatchTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 60)
        return dispatch(createGesture(stroke))
    }

    private suspend fun dispatchLongPress(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 650)
        return dispatch(createGesture(stroke))
    }

    private suspend fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        return dispatch(createGesture(stroke))
    }

    private fun createGesture(stroke: GestureDescription.StrokeDescription): GestureDescription =
        GestureDescription.Builder().addStroke(stroke).build()

    private suspend fun dispatch(gesture: GestureDescription): Boolean {
        val service = AgentAccessibilityService.instance ?: throw ActionException(
            "Turn on Accessibility for SkyDroid in Settings so it can act on the screen.",
        )
        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { cont ->
                val callback = object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
                val accepted = try {
                    service.dispatchGesture(gesture, callback, null)
                } catch (_: Exception) {
                    false
                }
                if (!accepted && cont.isActive) cont.resume(false)
            }
        }
    }
}
