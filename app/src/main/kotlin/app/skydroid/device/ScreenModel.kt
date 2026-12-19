package app.skydroid.device

import java.security.MessageDigest

data class NodeBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val isValid: Boolean get() = width > 0 && height > 0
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

    /** Compact text form of the screen sent to the model beside the picture. */
    fun serialize(): String = buildString {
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
            node.viewId?.takeIf { it.isNotBlank() }?.let { append(" id=").append(it) }
            append(" [").append(node.bounds.left).append(',').append(node.bounds.top)
                .append("][").append(node.bounds.right).append(',').append(node.bounds.bottom).append(']')
            val flags = node.flagString()
            if (flags.isNotEmpty()) append(" {").append(flags).append('}')
            append('\n')
        }
        if (nodes.isEmpty()) append("(No readable controls on this screen.)\n")
    }

    private fun quote(value: String): String {
        val clean = value.replace("\n", " ").replace("\r", " ").replace("\"", "'")
            .trim().let { if (it.length > 200) it.take(200) + "…" else it }
        return "\"$clean\""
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
        val fingerprint = buildString {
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
