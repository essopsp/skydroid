package app.skydroid.device

import java.security.MessageDigest

data class NodeBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val isValid: Boolean get() = width > 0 && height > 0

    /** Same bounds in the model's 0-1000 coordinate space (cheaper to reason about, fewer tokens). */
    fun normalized(screenWidth: Int, screenHeight: Int): NodeBounds {
        val w = screenWidth.coerceAtLeast(1)
        val h = screenHeight.coerceAtLeast(1)
        return NodeBounds(
            left = (left * 1000f / w).toInt().coerceIn(0, 1000),
            top = (top * 1000f / h).toInt().coerceIn(0, 1000),
            right = (right * 1000f / w).toInt().coerceIn(0, 1000),
            bottom = (bottom * 1000f / h).toInt().coerceIn(0, 1000),
        )
    }
}

data class ScreenFlags(
    val clickable: Boolean = false,
    val longClickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val checkable: Boolean = false,
    val checked: Boolean? = null,
    val focused: Boolean = false,
    val enabled: Boolean = true,
    val password: Boolean = false,
    val selected: Boolean = false,
)

data class ScreenNode(
    val index: Int,
    val role: String,
    val text: String?,
    val description: String?,
    val viewId: String?,
    val bounds: NodeBounds,
    val flags: ScreenFlags,
    val depth: Int,
) {
    /** What a person would call this control. */
    val label: String? get() = text?.takeIf { it.isNotBlank() } ?: description?.takeIf { it.isNotBlank() }

    fun flagString(): String {
        val parts = mutableListOf<String>()
        if (flags.clickable) parts += "clickable"
        if (flags.longClickable) parts += "long-click"
        if (flags.editable) parts += "editable"
        if (flags.scrollable) parts += "scrollable"
        if (flags.checkable) parts += "checkable"
        if (flags.checked == true) parts += "checked"
        if (flags.checked == false) parts += "unchecked"
        if (flags.focused) parts += "focused"
        if (!flags.enabled) parts += "disabled"
        if (flags.password) parts += "password"
        if (flags.selected) parts += "selected"
        return parts.joinToString(",")
    }
}

data class ScreenFrame(
    val packageName: String,
    val appLabel: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<ScreenNode>,
    val signature: String,
) {
    val focusedNode: ScreenNode? get() = nodes.firstOrNull { it.flags.focused || it.flags.editable }

    /**
     * Compact text form of the screen sent to the model beside the picture.
     * Bounds are normalized to 0-1000 (the same space the model must answer
     * in) and view ids are shortened to `id/name`, which cuts roughly a
     * third of the screen-map tokens on dense screens.
     */
    fun serialize(): String = buildString(nodes.size * 48) {
        append("Screen: ").append(packageName)
        if (appLabel.isNotBlank() && appLabel != packageName) append(" (").append(appLabel).append(')')
        append(" — ").append(screenWidth).append('x').append(screenHeight).append('\n')
        focusedNode?.let { node ->
            append("Focused: [").append(node.index).append("] ")
                .append(node.role).append(' ')
                .append(quote(node.label ?: "(unlabeled)")).append('\n')
        }
        for (node in nodes) {
            append('[').append(node.index).append("] ")
                .append(node.role)
            val label = node.label
            if (!label.isNullOrBlank()) append(' ').append(quote(label))
            node.viewId?.takeIf { it.isNotBlank() }?.let { append(" id=").append(shortViewId(it)) }
            val b = node.bounds.normalized(screenWidth, screenHeight)
            append(" [").append(b.left).append(',').append(b.top)
                .append("][").append(b.right).append(',').append(b.bottom).append(']')
            val flags = node.flagString()
            if (flags.isNotEmpty()) append(" {").append(flags).append('}')
            append('\n')
        }
        if (nodes.isEmpty()) append("(No readable controls on this screen.)\n")
    }

    private fun quote(value: String): String {
        val clean = value.replace("\n", " ").replace("\r", " ").replace("\"", "'")
            .trim().let { if (it.length > 120) it.take(120) + "…" else it }
        return "\"$clean\""
    }

    companion object {
        /** `com.example:id/button0` -> `id/button0`; ids without a package are kept as-is. */
        fun shortViewId(viewId: String): String {
            val colon = viewId.indexOf(':')
            return if (colon >= 0 && colon + 1 < viewId.length) viewId.substring(colon + 1) else viewId
        }
    }
}

/** Pure builder shared by the accessibility reader and unit tests. */
object ScreenFrames {

    fun build(
        packageName: String,
        appLabel: String,
        screenWidth: Int,
        screenHeight: Int,
        nodes: List<ScreenNode>,
    ): ScreenFrame {
        // Capacity hint avoids repeated StringBuilder growth on dense screens.
        val fingerprint = buildString(nodes.size * 32 + 64) {
            append(packageName).append('|').append(screenWidth).append('x').append(screenHeight)
            for (node in nodes) {
                append('|').append(node.index).append(':').append(node.role)
                append(':').append(node.text ?: "").append(':').append(node.description ?: "")
                append(':').append(node.bounds.left).append(',').append(node.bounds.top)
                    .append(',').append(node.bounds.right).append(',').append(node.bounds.bottom)
                append(':').append(node.flagString())
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray(Charsets.UTF_8))
        val signature = digest.joinToString("") { "%02x".format(it) }.take(24)
        return ScreenFrame(
            packageName = packageName,
            appLabel = appLabel,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            nodes = nodes,
            signature = signature,
        )
    }
}
