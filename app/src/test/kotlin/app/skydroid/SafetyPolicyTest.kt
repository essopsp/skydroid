package app.skydroid

import app.skydroid.agent.ActionType
import app.skydroid.agent.AgentStep
import app.skydroid.agent.Effect
import app.skydroid.agent.SafetyPolicy
import app.skydroid.data.AskMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPolicyTest {

    private fun tap(effect: Effect = Effect.NONE) = AgentStep(ActionType.TAP, effect, id = 1)
    private fun type(text: String, effect: Effect = Effect.NONE) = AgentStep(ActionType.TYPE, effect, text = text)
    private fun press(key: String, effect: Effect = Effect.NONE) = AgentStep(ActionType.PRESS, effect, text = key)

    @Test
    fun sensitiveNamesInManyLanguages() {
        assertEquals("delete", SafetyPolicy.named("Delete"))
        assertEquals("delete", SafetyPolicy.named("حذف"))
        assertEquals("pay", SafetyPolicy.named("Pay now"))
        assertEquals("send", SafetyPolicy.named("Send"))
        assertEquals("send", SafetyPolicy.named("شارك"))
        assertEquals("agree", SafetyPolicy.named("Install"))
        assertEquals("agree", SafetyPolicy.named("السماح"))
        assertNull(SafetyPolicy.named("Bookmarks"))
        assertNull(SafetyPolicy.named("Order by"))
        assertNull(SafetyPolicy.named("Settings"))
        assertNull(SafetyPolicy.named(null))
    }

    @Test
    fun costUsesLocalFactsFirstAndDeclarationOnlyAdds() {
        assertEquals("pay", SafetyPolicy.cost(tap(), "Pay", "com.shop"))
        assertNull(SafetyPolicy.cost(tap(), "Settings", "com.shop"))
        assertNull(SafetyPolicy.cost(tap(), null, "com.shop"))
        assertEquals("pay", SafetyPolicy.cost(tap(Effect.PAY), null, "com.shop"))
        assertEquals("send", SafetyPolicy.cost(tap(Effect.SEND), "Settings", "com.shop"))
    }

    @Test
    fun ownKeyboardFactsAddQuestions() {
        assertEquals("send", SafetyPolicy.cost(type("hi\nthere"), null, "com.whatsapp"))
        assertEquals("run", SafetyPolicy.cost(type("ls\nrm -rf x"), null, "com.termux"))
        assertNull(SafetyPolicy.cost(type("hello"), null, "com.example.notes"))
        // The model's declared effect is still the most expensive local question.
        assertEquals("agree", SafetyPolicy.cost(type("hi\n", Effect.AGREE), null, "com.example.notes"))
        assertEquals("send", SafetyPolicy.cost(press("enter", Effect.NONE), null, "com.whatsapp"))
        assertEquals("run", SafetyPolicy.cost(press("enter", Effect.NONE), null, "com.termux"))
        assertNull(SafetyPolicy.cost(press("enter", Effect.NONE), null, "com.example.notes"))
        assertNull(SafetyPolicy.cost(press("back", Effect.NONE), null, "com.whatsapp"))
    }

    @Test
    fun askModes() {
        val lowRisk = tap()
        val payment = tap(Effect.PAY)

        assertTrue(SafetyPolicy.asks(payment, "pay", AskMode.MATTERS))
        assertFalse(SafetyPolicy.asks(lowRisk, null, AskMode.MATTERS))

        assertTrue(SafetyPolicy.asks(lowRisk, null, AskMode.ALL))
        assertFalse(SafetyPolicy.asks(AgentStep(ActionType.WAIT), null, AskMode.ALL))
        assertTrue(SafetyPolicy.asks(type("hello"), null, AskMode.ALL))

        assertFalse(SafetyPolicy.asks(payment, "pay", AskMode.NEVER))
        assertTrue(SafetyPolicy.asks(payment, "pay", AskMode.NEVER, numbered = true))
    }

    @Test
    fun someActionsNeedAHand() {
        assertTrue(SafetyPolicy.needsHand(tap(), "pay", hasTarget = true))
        assertTrue(SafetyPolicy.needsHand(tap(), "delete", hasTarget = true))
        assertTrue(SafetyPolicy.needsHand(tap(), "run", hasTarget = true))
        assertTrue(SafetyPolicy.needsHand(tap(), "unknown", hasTarget = true))
        assertTrue(SafetyPolicy.needsHand(tap(), null, hasTarget = false))
        assertFalse(SafetyPolicy.needsHand(tap(), "send", hasTarget = true))
        assertFalse(SafetyPolicy.needsHand(tap(), null, hasTarget = true))
        assertFalse(SafetyPolicy.needsHand(type("hello"), "send", hasTarget = false))
    }
}
