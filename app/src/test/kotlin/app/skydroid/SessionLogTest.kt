package app.skydroid

import app.skydroid.agent.LogEntry
import app.skydroid.agent.LogKind
import app.skydroid.agent.SessionLog
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionLogTest {

    @Test
    fun sessionLogRoundTrips() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val session = SessionLog(
            id = 7,
            request = "open messages and tell me what you see",
            source = "voice",
            startedAt = 1_700_000_000_000,
            finishedAt = 1_700_000_005_000,
            outcome = "Done",
            entries = listOf(
                LogEntry(1_700_000_001_000, LogKind.AI, "Thinking with OpenAI", "model gpt-4o-mini · round 1"),
                LogEntry(1_700_000_002_000, LogKind.TOOL, "Tool call · 1 step(s)", "open messages"),
                LogEntry(1_700_000_003_000, LogKind.APPROVAL, "Asked: Allow this tap?", "Tap “Send” in Messages."),
                LogEntry(1_700_000_004_000, LogKind.RESULT, "Done", "Messages is open."),
            ),
        )
        val encoded = json.encodeToString(listOf(session))
        val decoded = json.decodeFromString<List<SessionLog>>(encoded)
        assertEquals(listOf(session), decoded)
    }

    @Test
    fun logKindsCoverWhatTheAiDoes() {
        val kinds = LogKind.entries.map { it.name }
        assertEquals(
            listOf("COMMAND", "AI", "TOOL", "STEP", "APPROVAL", "SCREEN", "RESULT", "ERROR", "INFO"),
            kinds,
        )
    }
}
