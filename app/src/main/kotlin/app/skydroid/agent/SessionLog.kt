package app.skydroid.agent

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
enum class LogKind { COMMAND, AI, TOOL, STEP, APPROVAL, SCREEN, RESULT, ERROR, INFO }

@Serializable
data class LogEntry(
    val at: Long,
    val kind: LogKind,
    val title: String,
    val detail: String = "",
)

@Serializable
data class SessionLog(
    val id: Long,
    val request: String,
    val source: String = "typed",
    val startedAt: Long,
    val finishedAt: Long? = null,
    val outcome: String = "Running",
    val entries: List<LogEntry> = emptyList(),
)

/**
 * Keeps a local-only log of every request: the built-in command or each AI
 * round, tool call, step, approval question and answer, screen-change checks
 * and the final result. Nothing is uploaded. At most the last 40 sessions and
 * 120 entries per session are kept, stored as plain JSON in app storage.
 */
class LogRepository(context: Context, private val json: Json) {

    private val file = File(context.filesDir, "session_logs.json")
    private val writer = Executors.newSingleThreadExecutor()
    private val persistScheduled = AtomicBoolean(false)
    private val lock = Any()
    private var nextId: Long = 1

    private val _logs = MutableStateFlow<List<SessionLog>>(emptyList())
    val logs: StateFlow<List<SessionLog>> = _logs.asStateFlow()

    init {
        load()
    }

    private fun load() {
        val loaded = runCatching {
            if (file.exists()) json.decodeFromString<List<SessionLog>>(file.readText()) else emptyList()
        }.getOrDefault(emptyList())
        _logs.value = loaded
        nextId = (loaded.maxOfOrNull { it.id } ?: 0L) + 1
    }

    fun startSession(request: String, source: String): Long {
        val id: Long
        synchronized(lock) {
            id = nextId++
            val session = SessionLog(
                id = id,
                request = request.trim().take(240),
                source = source,
                startedAt = System.currentTimeMillis(),
            )
            _logs.value = (listOf(session) + _logs.value).take(MAX_SESSIONS)
        }
        persist()
        return id
    }

    fun addEntry(id: Long, kind: LogKind, title: String, detail: String = "") {
        synchronized(lock) {
            _logs.value = _logs.value.map { session ->
                if (session.id == id) {
                    session.copy(
                        entries = (session.entries + LogEntry(
                            at = System.currentTimeMillis(),
                            kind = kind,
                            title = title.trim().take(160),
                            detail = detail.trim().take(500),
                        )).takeLast(MAX_ENTRIES),
                    )
                } else {
                    session
                }
            }
        }
        persist()
    }

    fun finish(id: Long, outcome: String) {
        synchronized(lock) {
            _logs.value = _logs.value.map { session ->
                if (session.id == id && session.finishedAt == null) {
                    session.copy(
                        finishedAt = System.currentTimeMillis(),
                        outcome = outcome,
                    )
                } else {
                    session
                }
            }
        }
        persist()
    }

    fun clearAll() {
        synchronized(lock) { _logs.value = emptyList() }
        persist()
    }

    /**
     * Coalesced persist: encoding all 40 sessions to JSON on the caller's
     * thread for every log entry was a major source of jank. Now at most
     * one encode+write is queued at a time, encoding happens on the writer
     * thread, and it always writes the latest snapshot.
     */
    private fun persist() {
        if (!persistScheduled.compareAndSet(false, true)) return
        writer.execute {
            val snapshot = _logs.value
            try {
                val text = runCatching { json.encodeToString(snapshot) }.getOrNull()
                if (text != null) {
                    runCatching {
                        val tmp = File(file.parentFile, "session_logs.tmp")
                        tmp.writeText(text)
                        if (!tmp.renameTo(file)) {
                            file.writeText(text)
                            tmp.delete()
                        }
                    }
                }
            } finally {
                persistScheduled.set(false)
                // A change arrived while writing; write the newest state too.
                if (_logs.value !== snapshot) persist()
            }
        }
    }

    private companion object {
        const val MAX_SESSIONS = 40
        const val MAX_ENTRIES = 120
    }
}
