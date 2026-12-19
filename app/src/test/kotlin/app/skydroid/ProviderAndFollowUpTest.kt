package app.skydroid

import app.skydroid.agent.FollowUps
import app.skydroid.data.ProviderCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderAndFollowUpTest {

    @Test
    fun recognizesKeysLocally() {
        assertEquals(listOf("openai"), ProviderCatalog.recognizeKey("sk-proj-abc123").map { it.id })
        assertEquals(listOf("openrouter"), ProviderCatalog.recognizeKey("sk-or-v1-abc").map { it.id })
        assertEquals(listOf("google"), ProviderCatalog.recognizeKey("AIzaSyAbc").map { it.id })
        val ambiguous = ProviderCatalog.recognizeKey("sk-abcdefgh12345678").map { it.id }
        assertTrue(ambiguous.containsAll(listOf("openai", "deepseek")))
        assertTrue(ProviderCatalog.recognizeKey("hello").isEmpty())
        assertTrue(ProviderCatalog.recognizeKey("").isEmpty())
    }

    @Test
    fun httpsRequiredOnTheInternetOnly() {
        assertNull(ProviderCatalog.urlProblem("https://api.openai.com/v1"))
        assertNull(ProviderCatalog.urlProblem("http://192.168.1.5:11434/v1"))
        assertNull(ProviderCatalog.urlProblem("http://10.0.2.2:8080/v1"))
        assertNull(ProviderCatalog.urlProblem("http://localhost:11434/v1"))
        assertNotNull(ProviderCatalog.urlProblem("http://example.com/v1"))
        assertNotNull(ProviderCatalog.urlProblem("ftp://example.com"))
        assertNotNull(ProviderCatalog.urlProblem("not a url"))
        assertNotNull(ProviderCatalog.urlProblem(""))
        assertEquals("https://api.openai.com/v1", ProviderCatalog.normalizeUrl(" https://api.openai.com/v1/ "))
    }

    @Test
    fun followUpsSkipTheScreen() {
        assertTrue(FollowUps.isFollowUp("What did you just say?", hasHistory = true))
        assertTrue(FollowUps.isFollowUp("Can you repeat that answer?", hasHistory = true))
        assertFalse(FollowUps.isFollowUp("What did you just say?", hasHistory = false))
        assertFalse(FollowUps.isFollowUp("What is on the screen?", hasHistory = true))
        assertFalse(FollowUps.isFollowUp("Open the camera", hasHistory = true))
    }
}
