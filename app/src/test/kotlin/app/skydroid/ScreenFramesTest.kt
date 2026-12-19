package app.skydroid

import app.skydroid.device.NodeBounds
import app.skydroid.device.ScreenFrames
import app.skydroid.device.ScreenNode
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFramesTest {

    private fun node(index: Int, text: String?, clickable: Boolean = true) = ScreenNode(
        index = index,
        role = "Button",
        text = text,
        description = null,
        viewId = "com.example:id/button$index",
        bounds = NodeBounds(0, 100 * index, 500, 100 * index + 80),
        flags = app.skydroid.device.ScreenFlags(clickable = clickable),
        depth = 1,
    )

    @Test
    fun serializesForTheModel() {
        val frame = ScreenFrames.build(
            packageName = "com.example.app",
            appLabel = "Example",
            screenWidth = 1080,
            screenHeight = 2400,
            nodes = listOf(node(0, "Delete"), node(1, "Settings")),
        )
        val text = frame.serialize()
        assertTrue(text.contains("Screen: com.example.app (Example) — 1080x2400"))
        assertTrue(text.contains("[0] Button \"Delete\" id=com.example:id/button0 [0,0][500,80] {clickable}"))
        assertTrue(text.contains("[1] Button \"Settings\""))
    }

    @Test
    fun signatureChangesWhenTheScreenChanges() {
        val a = ScreenFrames.build("p", "P", 100, 100, listOf(node(0, "Send")))
        val b = ScreenFrames.build("p", "P", 100, 100, listOf(node(0, "Send")))
        val c = ScreenFrames.build("p", "P", 100, 100, listOf(node(0, "Delete")))
        val d = ScreenFrames.build("q", "Q", 100, 100, listOf(node(0, "Send")))
        assertTrue(a.signature == b.signature)
        assertNotEquals(a.signature, c.signature)
        assertNotEquals(a.signature, d.signature)
        assertTrue(a.signature.length == 24)
    }

    @Test
    fun emptyScreenIsStillReadable() {
        val frame = ScreenFrames.build("p", "p", 100, 100, emptyList())
        assertTrue(frame.serialize().contains("No readable controls"))
    }
}
