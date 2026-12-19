package app.skydroid

import app.skydroid.agent.ActionType
import app.skydroid.agent.AndroidTool
import app.skydroid.agent.Effect
import app.skydroid.agent.ToolValidationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolValidationTest {

    private fun steps(vararg step: String): String = """{"steps":[${step.joinToString(",")}]}"""

    @Test
    fun parsesTapById() {
        val parsed = AndroidTool.validateArguments(
            steps("""{"action":"tap","effect":"none","id":3}"""),
        )
        assertEquals(1, parsed.size)
        assertEquals(ActionType.TAP, parsed[0].action)
        assertEquals(Effect.NONE, parsed[0].effect)
        assertEquals(3, parsed[0].id)
    }

    @Test
    fun parsesCoordinateTap() {
        val parsed = AndroidTool.validateArguments(
            steps("""{"action":"tap","effect":"none","x":500,"y":250.5}"""),
        )
        assertEquals(500f, parsed[0].x)
        assertEquals(250.5f, parsed[0].y)
    }

    @Test
    fun missingOrUnknownEffectDefaultsToNone() {
        // Weak models often omit effect; local safety facts still ask when needed.
        val missing = AndroidTool.validateArguments(steps("""{"action":"tap","id":1}"""))
        assertEquals(Effect.NONE, missing[0].effect)
        val unknown = AndroidTool.validateArguments(steps("""{"action":"tap","effect":"bribe","id":1}"""))
        assertEquals(Effect.NONE, unknown[0].effect)
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"explode","effect":"none"}"""))
        }
    }

    @Test
    fun acceptsCommonModelQuirks() {
        // Single step without the steps wrapper.
        val single = AndroidTool.validateArguments("""{"action":"tap","x":"500","y":"250"}""")
        assertEquals(1, single.size)
        assertEquals(500f, single[0].x)
        assertTrue(single[0].y == 250f)

        // SkyDroid desktop naming: click, dy, double-encoded steps string.
        val click = AndroidTool.validateArguments("""{"steps":[{"action":"click","x":10,"y":20}]}""")
        assertEquals(ActionType.TAP, click[0].action)

        val scroll = AndroidTool.validateArguments("""{"steps":[{"action":"scroll","dy":-450}]}""")
        assertEquals("up", scroll[0].direction)
        assertEquals(450, scroll[0].amount)

        val wrapped = AndroidTool.validateArguments("""{"steps":"[{\"action\":\"press\",\"text\":\"go back\"}]"}""")
        assertEquals("back", wrapped[0].text)

        val open = AndroidTool.validateArguments("""{"steps":[{"action":"open","app":"Settings"}]}""")
        assertEquals(ActionType.OPEN_APP, open[0].action)
        assertEquals("Settings", open[0].text)
    }

    @Test
    fun clampsOutOfRangeNumbersInsteadOfFailing() {
        val tap = AndroidTool.validateArguments("""{"steps":[{"action":"tap","x":1200,"y":-5}]}""")
        assertEquals(1000f, tap[0].x)
        assertEquals(0f, tap[0].y)

        val scroll = AndroidTool.validateArguments("""{"steps":[{"action":"scroll","direction":"down","amount":99999}]}""")
        assertEquals(3000, scroll[0].amount)
    }

    @Test
    fun validatesBatchSize() {
        val none = """{"action":"wait","effect":"none"}"""
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments("""{"steps":[]}""")
        }
        val nine = (1..9).joinToString(",") { none }
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments("""{"steps":[$nine]}""")
        }
        val eight = (1..8).joinToString(",") { none }
        assertEquals(8, AndroidTool.validateArguments("""{"steps":[$eight]}""").size)
    }

    @Test
    fun rejectsMissingTargetsAndBadSwipe() {
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"swipe","effect":"none","x":10,"y":10,"x2":5}"""))
        }
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"tap","effect":"none"}"""))
        }
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments("not json at all")
        }
    }

    @Test
    fun normalizesKeysAndDefaults() {
        val parsed = AndroidTool.validateArguments(
            steps(
                """{"action":"press","effect":"none","text":"Go Back"}""",
                """{"action":"scroll","effect":"none","direction":"DOWN"}""",
                """{"action":"wait","effect":"none"}""",
            ),
        )
        assertEquals("back", parsed[0].text)
        assertEquals("down", parsed[1].direction)
        assertEquals(600, parsed[1].amount)
        assertEquals(0.4f, parsed[2].seconds!!, 0.0001f)
    }

    @Test
    fun rejectsUnsupportedKeyAndBadText() {
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"press","effect":"none","text":"ctrl+z"}"""))
        }
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"type","effect":"none","text":""}"""))
        }
        val longText = "a".repeat(5001)
        assertThrows(ToolValidationException::class.java) {
            AndroidTool.validateArguments(steps("""{"action":"type","effect":"none","text":"$longText"}"""))
        }
    }

    @Test
    fun toolSchemaAdvertisesAllActionsAndEffects() {
        val schema = AndroidTool.functionJson()
        assertEquals(AndroidTool.NAME, schema["name"]?.toString()?.trim('"'))
        val text = schema.toString()
        assert(text.contains("\"tap\""))
        assert(text.contains("\"pay\""))
        assert(text.contains("\"agree\""))
    }
}
