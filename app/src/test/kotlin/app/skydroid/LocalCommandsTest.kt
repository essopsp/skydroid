package app.skydroid

import app.skydroid.agent.LastScroll
import app.skydroid.agent.LocalCommand
import app.skydroid.agent.LocalCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandsTest {

    @Test
    fun scrollCommands() {
        assertEquals(LocalCommand.Scroll("down", 600), LocalCommands.parse("scroll down"))
        assertEquals(LocalCommand.Scroll("up", 600), LocalCommands.parse("scroll up"))
        assertEquals(LocalCommand.Scroll("down", 400), LocalCommands.parse("scroll down 400"))
        assertEquals(LocalCommand.Scroll("up", 200), LocalCommands.parse("scroll up a little"))
        assertEquals(
            LocalCommand.Scroll("up", 600, toEdge = true),
            LocalCommands.parse("scroll to the top"),
        )
        assertEquals(
            LocalCommand.Scroll("down", 600, toEdge = true),
            LocalCommands.parse("scroll to the bottom"),
        )
    }

    @Test
    fun wakeWordsAndPolitenessAreOptional() {
        assertEquals(
            LocalCommand.Scroll("up", 200),
            LocalCommands.parse("Hey SkyDroid, can you scroll up a little, please?"),
        )
        assertEquals(LocalCommand.OpenApp("whatsapp"), LocalCommands.parse("Open WhatsApp"))
        assertEquals(LocalCommand.OpenApp("calculator"), LocalCommands.parse("open up the calculator app"))
    }

    @Test
    fun typeTakesEverythingLiterally() {
        assertEquals(LocalCommand.TypeText("Hello, world!"), LocalCommands.parse("type Hello, world!"))
        assertEquals(LocalCommand.TypeText("scroll down"), LocalCommands.parse("type scroll down"))
    }

    @Test
    fun labelIsBuiltIn() {
        assertEquals(LocalCommand.Label("Look here"), LocalCommands.parse("label Look here"))
    }

    @Test
    fun navigationAndScreenCommands() {
        assertEquals(LocalCommand.Press("back"), LocalCommands.parse("go back"))
        assertEquals(LocalCommand.Press("back"), LocalCommands.parse("back"))
        assertEquals(LocalCommand.Press("home"), LocalCommands.parse("home"))
        assertEquals(LocalCommand.Press("recents"), LocalCommands.parse("switch apps"))
        assertEquals(LocalCommand.Press("notifications"), LocalCommands.parse("show notifications"))
        assertEquals(LocalCommand.Screenshot, LocalCommands.parse("take a screenshot"))
        assertEquals(LocalCommand.ShowNumbers, LocalCommands.parse("show numbers"))
        assertEquals(LocalCommand.Wait(400), LocalCommands.parse("wait"))
        assertEquals(LocalCommand.TapNumber(7), LocalCommands.parse("tap 7"))
        assertEquals(LocalCommand.TapNumber(12), LocalCommands.parse("click number 12"))
    }

    @Test
    fun wholeSentenceMustMatch() {
        assertNull(LocalCommands.parse("scroll down and then send it"))
        assertNull(LocalCommands.parse("open the camera and take a photo"))
        assertNull(LocalCommands.parse("tap 100"))
        assertNull(LocalCommands.parse(""))
    }

    @Test
    fun littleMoreOnlyAfterRecentScroll() {
        val recent = LastScroll(at = 5_000, direction = 1)
        assertEquals(LocalCommand.More, LocalCommands.parse("a little more", now = 16_000, lastScroll = recent))
        assertNull(LocalCommands.parse("a little more", now = 20_001, lastScroll = recent))
        assertNull(LocalCommands.parse("a little more", now = 6_000, lastScroll = null))
    }

    @Test
    fun arabicAndChineseQuickPhrases() {
        assertEquals(LocalCommand.Scroll("down", 600), LocalCommands.parse("مرر للأسفل"))
        assertEquals(LocalCommand.Scroll("up", 600), LocalCommands.parse("مرر للأعلى"))
        assertEquals(LocalCommand.Press("back"), LocalCommands.parse("ارجع"))
        assertEquals(LocalCommand.OpenApp("واتساب"), LocalCommands.parse("افتح واتساب"))
        assertEquals(LocalCommand.Scroll("down", 600), LocalCommands.parse("向下滚动"))
        assertEquals(LocalCommand.Press("back"), LocalCommands.parse("返回"))
        assertEquals(LocalCommand.Screenshot, LocalCommands.parse("لقطة شاشة"))
    }

    @Test
    fun compoundCommandsSplitIntoSafeLocalSteps() {
        assertEquals(
            listOf(LocalCommand.OpenApp("whatsapp"), LocalCommand.OpenApp("facebook")),
            LocalCommands.parseAll("open WhatsApp, open Facebook"),
        )
        // Speech often arrives without punctuation.
        assertEquals(
            listOf(LocalCommand.OpenApp("whatsapp"), LocalCommand.OpenApp("facebook")),
            LocalCommands.parseAll("open whatsapp open facebook"),
        )
        assertEquals(
            listOf(LocalCommand.OpenApp("camera"), LocalCommand.OpenApp("settings")),
            LocalCommands.parseAll("open camera then open settings"),
        )
        assertEquals(
            listOf(LocalCommand.OpenApp("واتساب"), LocalCommand.OpenApp("فيسبوك")),
            LocalCommands.parseAll("افتح واتساب، افتح فيسبوك"),
        )
        assertEquals(
            listOf(LocalCommand.Press("back"), LocalCommand.Scroll("down", 600)),
            LocalCommands.parseAll("go back and scroll down"),
        )
        // A literal type command still swallows commas and is never split.
        assertEquals(
            listOf(LocalCommand.TypeText("hello, world")),
            LocalCommands.parseAll("type hello, world"),
        )
        // If any part needs the AI, the whole sentence goes to the AI.
        assertNull(LocalCommands.parseAll("open the camera and take a photo"))
        assertNull(LocalCommands.parseAll("open whatsapp and tell Sam hi"))
    }

    @Test
    fun trailingPunctuationDoesNotBreakCommands() {
        assertTrue(LocalCommands.parse("Scroll down.") is LocalCommand.Scroll)
        assertEquals(LocalCommand.Press("home"), LocalCommands.parse("Home!"))
    }
}
