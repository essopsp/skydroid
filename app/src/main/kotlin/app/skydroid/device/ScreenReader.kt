package app.skydroid.device

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

class CapturedNode(
    val node: ScreenNode,
    internal val info: AccessibilityNodeInfo,
    internal val clickTarget: AccessibilityNodeInfo?,
    internal val longClickTarget: AccessibilityNodeInfo?,
)

class ScreenSnapshot(
    val frame: ScreenFrame,
    val capturedNodes: List<CapturedNode>,
) {
    // Built once per snapshot so step lookups are O(1) instead of a linear
    // scan repeated for every step, signature and approval check.
    private val byId: Map<Int, CapturedNode> = capturedNodes.associateBy { it.node.index }

    fun node(id: Int): CapturedNode? = byId[id]

    fun labelOf(id: Int): String? = node(id)?.node?.label

    fun isPointable(id: Int): Boolean = node(id) != null
}

/**
 * Reads the active window's accessibility tree into a compact, untrusted
 * screen map. Password fields are masked and never read. Only the active
 * window is captured (SEE-1 equivalent for Android).
 *
 * Efficiency notes: app labels are cached (PackageManager IPC is slow and
 * was called on every capture), node lookups are indexed, one [Rect] is
 * reused for the whole walk, and every [AccessibilityNodeInfo] that is not
 * kept for a later tap is recycled so native node objects do not leak.
 */
object ScreenReader {

    private const val MAX_NODES = 160
    private const val MAX_VISITED = 900
    private const val MAX_LABEL_CACHE = 200

    private val labelCache = ConcurrentHashMap<String, String>()

    private fun recycleQuietly(node: AccessibilityNodeInfo?) {
        try {
            node?.recycle()
        } catch (_: Exception) {
        }
    }

    private fun selectWindow(service: AccessibilityService): Pair<AccessibilityNodeInfo, String>? {
        val ownPackage = service.packageName

        fun usable(node: AccessibilityNodeInfo?): Pair<AccessibilityNodeInfo, String>? {
            if (node == null) return null
            val pkg = node.packageName?.toString()
            if (pkg == null || pkg == ownPackage) {
                recycleQuietly(node)
                return null
            }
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
            val selected = selectWindow(service) ?: return@withContext null
            val pkg = selected.second
            // Only the package name is needed here; recycle the root so
            // polling loops do not leak a node object per check.
            recycleQuietly(selected.first)
            pkg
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
            val visitedNodes = mutableListOf<AccessibilityNodeInfo>()
            // AccessibilityNodeInfo equality can identify separate wrapper
            // instances for the same source node; ownership is per wrapper.
            val heldNodes = Collections.newSetFromMap(
                IdentityHashMap<AccessibilityNodeInfo, Boolean>(),
            )
            val boundsRect = Rect()
            var visited = 0

            fun findAncestor(node: AccessibilityNodeInfo, clickable: Boolean): AccessibilityNodeInfo? {
                var current = node
                var steps = 0
                val traversed = mutableListOf<AccessibilityNodeInfo>()
                while (steps < 5) {
                    val matches = if (clickable) current.isClickable else current.isLongClickable
                    if (matches) {
                        // Intermediate parents are not kept; recycle them.
                        for (extra in traversed) {
                            if (extra !== node && extra !== current) recycleQuietly(extra)
                        }
                        return current
                    }
                    val parent = current.parent ?: break
                    traversed += parent
                    current = parent
                    steps++
                }
                for (extra in traversed) {
                    if (extra !== node) recycleQuietly(extra)
                }
                return null
            }

            fun walk(node: AccessibilityNodeInfo, depth: Int) {
                // Track before applying caps: callers have already acquired
                // this AccessibilityNodeInfo via getChild(), and it still
                // must be recycled even when the cap is reached.
                visitedNodes += node
                visited++
                if (frameNodes.size >= MAX_NODES || visited > MAX_VISITED) return

                node.getBoundsInScreen(boundsRect)
                val visible = node.isVisibleToUser &&
                    !boundsRect.isEmpty &&
                    boundsRect.right > 0 && boundsRect.bottom > 0 &&
                    boundsRect.left < screenWidth && boundsRect.top < screenHeight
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
                    val nodeBounds = NodeBounds(boundsRect.left, boundsRect.top, boundsRect.right, boundsRect.bottom)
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
                    frameNodes += frameNode
                    captured += CapturedNode(
                        node = frameNode,
                        info = node,
                        clickTarget = clickTarget,
                        longClickTarget = longTarget,
                    )
                    heldNodes += node
                    if (clickTarget != null) heldNodes += clickTarget
                    if (longTarget != null) heldNodes += longTarget
                }

                val childCount = node.childCount
                for (i in 0 until childCount) {
                    if (frameNodes.size >= MAX_NODES || visited >= MAX_VISITED) break
                    val child = node.getChild(i) ?: continue
                    walk(child, depth + 1)
                }
            }

            walk(root, 0)

            // Recycle every node that is not kept for a later tap/long-press.
            for (node in visitedNodes) {
                if (node !in heldNodes) recycleQuietly(node)
            }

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
        labelCache[packageName]?.let { return it }
        val label = try {
            val pm = service.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
        if (labelCache.size >= MAX_LABEL_CACHE) labelCache.clear()
        labelCache[packageName] = label
        return label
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
