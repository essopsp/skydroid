package app.skydroid.device

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CapturedNode(
    val node: ScreenNode,
    internal val info: AccessibilityNodeInfo,
    internal val clickTarget: AccessibilityNodeInfo?,
    internal val clickBounds: Rect?,
    internal val longClickTarget: AccessibilityNodeInfo?,
    internal val longClickBounds: Rect?,
    internal val bounds: Rect,
)

class ScreenSnapshot(
    val frame: ScreenFrame,
    val capturedNodes: List<CapturedNode>,
) {
    fun node(id: Int): CapturedNode? = capturedNodes.firstOrNull { it.node.index == id }

    fun labelOf(id: Int): String? = node(id)?.node?.label

    fun isPointable(id: Int): Boolean = node(id) != null
}

/**
 * Reads the active window's accessibility tree into a compact, untrusted
 * screen map. Password fields are masked and never read. Only the active
 * window is captured (SEE-1 equivalent for Android).
 */
object ScreenReader {

    private const val MAX_NODES = 160
    private const val MAX_VISITED = 900

    private fun selectWindow(service: AccessibilityService): Pair<AccessibilityNodeInfo, String>? {
        val ownPackage = service.packageName

        fun usable(node: AccessibilityNodeInfo?): Pair<AccessibilityNodeInfo, String>? {
            if (node == null) return null
            val pkg = node.packageName?.toString() ?: return null
            if (pkg == ownPackage) return null
            return node to pkg
        }

        val windows = try {
            service.windows
        } catch (_: Exception) {
            emptyList()
        }.sortedByDescending { it.layer }

        // 1. The active/focused application or system window (shade, dialog, app).
        windows.firstOrNull { window ->
            (window.isActive || window.isFocused) &&
                (window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    window.type == AccessibilityWindowInfo.TYPE_SYSTEM)
        }?.let { window -> usable(window.root)?.let { return it } }

        // 2. The system's active window.
        usable(service.rootInActiveWindow)?.let { return it }

        // 3. The topmost application window that isn't SkyDroid.
        windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.let { window -> usable(window.root)?.let { return it } }

        // 4. Any other readable window that isn't SkyDroid.
        for (window in windows) {
            usable(window.root)?.let { return it }
        }
        return null
    }

    suspend fun activePackage(service: AccessibilityService): String? =
        withContext(Dispatchers.Main.immediate) {
            selectWindow(service)?.second
        }

    suspend fun capture(service: AccessibilityService): ScreenSnapshot? =
        withContext(Dispatchers.Main.immediate) {
            val selected = selectWindow(service) ?: return@withContext null
            val root = selected.first
            val packageName = selected.second
            val metrics = service.resources.displayMetrics
            val screenWidth = metrics.widthPixels
            val screenHeight = metrics.heightPixels

            val frameNodes = mutableListOf<ScreenNode>()
            val captured = mutableListOf<CapturedNode>()
            var visited = 0

            fun findAncestor(node: AccessibilityNodeInfo, clickable: Boolean): AccessibilityNodeInfo? {
                var current = node
                var steps = 0
                while (steps < 5) {
                    val matches = if (clickable) current.isClickable else current.isLongClickable
                    if (matches) return current
                    current = current.parent ?: return null
                    steps++
                }
                return null
            }

            fun walk(node: AccessibilityNodeInfo, depth: Int) {
                if (frameNodes.size >= MAX_NODES) return
                visited++
                if (visited > MAX_VISITED) return

                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val visible = node.isVisibleToUser &&
                    !bounds.isEmpty &&
                    bounds.right > 0 && bounds.bottom > 0 &&
                    bounds.left < screenWidth && bounds.top < screenHeight
                if (!visible) return

                val nodePackage = node.packageName?.toString()
                if (nodePackage == service.packageName) return

                val password = node.isPassword
                val rawText = node.text?.toString()?.trim().orEmpty()
                val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
                val text = if (password) "••••" else rawText.takeIf { it.isNotEmpty() }
                val description = if (password) null else rawDesc.takeIf { it.isNotEmpty() }

                val clickable = node.isClickable
                val longClickable = node.isLongClickable
                val editable = node.isEditable
                val scrollable = node.isScrollable
                val checkable = node.isCheckable
                val focused = node.isFocused

                val interesting = text != null || description != null || clickable || longClickable ||
                    editable || scrollable || checkable || focused || node.isFocusable

                if (interesting && (text != null || description != null || clickable || longClickable || editable || scrollable || checkable)) {
                    val index = frameNodes.size
                    val className = node.className?.toString().orEmpty()
                    val role = roleOf(className)
                    val nodeBounds = NodeBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    val flags = ScreenFlags(
                        clickable = clickable,
                        longClickable = longClickable,
                        editable = editable,
                        scrollable = scrollable,
                        checkable = checkable,
                        checked = if (checkable) node.isChecked else null,
                        focused = focused,
                        enabled = node.isEnabled,
                        password = password,
                        selected = node.isSelected,
                    )
                    val frameNode = ScreenNode(
                        index = index,
                        role = role,
                        text = text,
                        description = description,
                        viewId = node.viewIdResourceName,
                        bounds = nodeBounds,
                        flags = flags,
                        depth = depth,
                    )
                    val clickTarget = if (clickable) node else findAncestor(node, clickable = true)
                    val longTarget = if (longClickable) node else findAncestor(node, clickable = false)
                    val clickBounds = clickTarget?.let { target ->
                        Rect().also { target.getBoundsInScreen(it) }
                    }
                    val longBounds = longTarget?.let { target ->
                        Rect().also { target.getBoundsInScreen(it) }
                    }
                    frameNodes += frameNode
                    captured += CapturedNode(
                        node = frameNode,
                        info = node,
                        clickTarget = clickTarget,
                        clickBounds = clickBounds,
                        longClickTarget = longTarget,
                        longClickBounds = longBounds,
                        bounds = Rect(bounds),
                    )
                }

                val childCount = node.childCount
                for (i in 0 until childCount) {
                    if (frameNodes.size >= MAX_NODES) break
                    val child = node.getChild(i) ?: continue
                    walk(child, depth + 1)
                }
            }

            walk(root, 0)

            val appLabel = appLabelOf(service, packageName)
            val frame = ScreenFrames.build(
                packageName = packageName,
                appLabel = appLabel,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                nodes = frameNodes,
            )
            ScreenSnapshot(frame = frame, capturedNodes = captured)
        }

    private fun appLabelOf(service: AccessibilityService, packageName: String): String {
        return try {
            val pm = service.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    private fun roleOf(className: String): String {
        val simple = className.substringAfterLast('.')
        return when {
            simple.isBlank() -> "View"
            simple.endsWith("Button") -> "Button"
            simple.endsWith("EditText") || simple == "TextField" -> "EditText"
            simple.endsWith("TextView") -> "TextView"
            simple.endsWith("ImageView") -> "ImageView"
            simple.endsWith("CheckBox") -> "CheckBox"
            simple.endsWith("Switch") || simple == "SwitchCompat" -> "Switch"
            simple.endsWith("RecyclerView") || simple.endsWith("ListView") -> "List"
            simple.endsWith("ScrollView") -> "ScrollView"
            simple.endsWith("WebView") -> "WebView"
            else -> simple.take(24)
        }
    }
}
