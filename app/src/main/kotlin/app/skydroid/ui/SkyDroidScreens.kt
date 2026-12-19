package app.skydroid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.skydroid.BuildConfig
import app.skydroid.agent.AgentUiState
import app.skydroid.agent.LogEntry
import app.skydroid.agent.LogKind
import app.skydroid.agent.Phase
import app.skydroid.agent.SessionLog
import app.skydroid.data.AppSettings
import app.skydroid.data.AskMode
import app.skydroid.data.ProviderCatalog
import app.skydroid.ui.overlay.logKindColor
import app.skydroid.ui.theme.GlowOrb
import app.skydroid.ui.theme.MiniGlowDot
import app.skydroid.ui.theme.SkySoft
import app.skydroid.ui.theme.glowColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SuccessGreen = Color(0xFF5CE6A0)
private val CardBackground = Color(0xD914213B)
private val CardBorder = Color(0x552C416B)
private val ErrorBackground = Color(0xD92A1414)
private val ErrorBorder = Color(0x996B2A2A)

@Composable
fun SkyDroidRoot(
    viewModel: MainViewModel,
    onSubmit: (String) -> Unit,
    onStartListening: () -> Unit,
    onStop: () -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val accessibilityOn by viewModel.accessibilityOn.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val testResult by viewModel.testResult.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }

    val accent = glowColor(state.phase)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF060B16), Color(0xFF0D1730), Color(0xFF070C18)),
                ),
            ),
    ) {
        // Soft glowing atmosphere behind the content.
        Canvas(Modifier.fillMaxSize()) {
            val topCenter = Offset(size.width * 0.15f, size.height * 0.05f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                    center = topCenter,
                    radius = size.width * 0.85f,
                ),
                radius = size.width * 0.85f,
                center = topCenter,
            )
            val sideCenter = Offset(size.width * 0.95f, size.height * 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF6B4CFF).copy(alpha = 0.10f), Color.Transparent),
                    center = sideCenter,
                    radius = size.width * 0.7f,
                ),
                radius = size.width * 0.7f,
                center = sideCenter,
            )
        }

        if (showSettings) {
            SettingsScreen(
                settings = settings,
                accessibilityOn = accessibilityOn,
                testing = testing,
                testResult = testResult,
                onBack = {
                    viewModel.clearTestResult()
                    showSettings = false
                },
                onSave = { updated, result -> viewModel.saveSettings(updated, result) },
                onTest = { baseUrl, apiKey, model, providerId ->
                    viewModel.testConnection(baseUrl, apiKey, model, providerId)
                },
                onClearTest = { viewModel.clearTestResult() },
                onOpenAccessibility = onOpenAccessibility,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TopHeader(
                    state = state,
                    onStop = onStop,
                    onOpenSettings = { showSettings = true },
                )
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(
                    selected = tab,
                    logCount = logs.size,
                    accent = accent,
                    onSelect = { tab = it },
                )
                Spacer(Modifier.height(12.dp))
                if (tab == 0) {
                    AskScreen(
                        state = state,
                        settings = settings,
                        accessibilityOn = accessibilityOn,
                        logs = logs,
                        onSubmit = onSubmit,
                        onStartListening = onStartListening,
                        onStop = onStop,
                        onRetry = { viewModel.retry() },
                        onOpenSettings = { showSettings = true },
                        onOpenAccessibility = onOpenAccessibility,
                    )
                } else {
                    SessionLogList(logs)
                }
            }
        }
    }
}

@Composable
private fun TopHeader(
    state: AgentUiState,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlowOrb(phase = state.phase, size = 46.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "SkyDroid",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF2F6FF),
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniGlowDot(state.phase, size = 5.dp)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = statusLine(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = glowColor(state.phase),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.busy) {
            IconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = "Stop",
                    tint = Color(0xFFFF6B7A),
                )
            }
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = SkySoft)
        }
    }
}

private fun statusLine(state: AgentUiState): String = when (state.phase) {
    Phase.LISTENING -> state.transcript.ifBlank { "Listening…" }
    Phase.THINKING, Phase.ACTING -> state.status
    else -> state.status
}.replace("\n", " ").take(60)

@Composable
private fun SegmentedTabs(selected: Int, logCount: Int, accent: Color, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color(0xB30E1930))
            .padding(4.dp),
    ) {
        listOf("Ask", if (logCount > 0) "Session log · $logCount" else "Session log").forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) accent.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) Color(0xFFF2F6FF) else SkySoft,
                )
            }
        }
    }
}

@Composable
private fun AskScreen(
    state: AgentUiState,
    settings: AppSettings,
    accessibilityOn: Boolean,
    logs: List<SessionLog>,
    onSubmit: (String) -> Unit,
    onStartListening: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val activeSession = logs.firstOrNull { it.finishedAt == null } ?: logs.firstOrNull()

    fun send() {
        val text = input.trim()
        if (text.isNotEmpty()) {
            input = ""
            onSubmit(text)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            if (!accessibilityOn) {
                WarningCard(
                    title = "Accessibility is off",
                    body = "SkyDroid needs Accessibility to read the screen, float over apps and tap, swipe and type for you.",
                    actionLabel = "Turn on Accessibility",
                    onAction = onOpenAccessibility,
                )
            }
            if (!settings.isConfigured) {
                WarningCard(
                    title = "Choose your AI",
                    body = "Add an API key or connect your own server in Settings. Built-in commands like “scroll down” or “open camera” work without one.",
                    actionLabel = "Open Settings",
                    onAction = onOpenSettings,
                )
            }

            if (state.phase == Phase.IDLE && state.reply.isBlank() && state.error == null &&
                settings.isConfigured && accessibilityOn
            ) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = CardBackground,
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, glowColor(state.phase).copy(alpha = 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GlowOrb(Phase.IDLE, size = 74.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "What should I do?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFF2F6FF),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap the glowing button and talk, type below, or use the floating button over any app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkySoft,
                        )
                        Spacer(Modifier.height(12.dp))
                        val suggestions = listOf(
                            "What's on my screen?",
                            "Show numbers",
                            "Scroll down",
                            "Open Settings",
                        )
                        suggestions.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { suggestion ->
                                    Surface(
                                        color = Color(0xFF162644),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, Color(0xFF2C416B)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .clickable { onSubmit(suggestion) },
                                    ) {
                                        Text(
                                            text = suggestion,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFFDCE8FF),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.phase == Phase.LISTENING) {
                ReplyCard(
                    text = if (state.transcript.isNotBlank()) state.transcript else "Listening… say what you want.",
                    muted = state.transcript.isBlank(),
                    borderColor = glowColor(Phase.LISTENING).copy(alpha = 0.55f),
                )
            }
            if (state.phase == Phase.THINKING && state.thinking.isNotBlank()) {
                ReplyCard(text = state.thinking, muted = true, borderColor = glowColor(Phase.THINKING).copy(alpha = 0.5f))
            }
            if (state.reply.isNotBlank()) {
                ReplyCard(
                    text = state.reply,
                    borderColor = glowColor(Phase.DONE).copy(alpha = 0.45f),
                )
            }
            state.error?.let { errorText ->
                Surface(
                    color = ErrorBackground,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ErrorBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFFFDAD6),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!state.lastRequest.isNullOrBlank()) {
                                Button(onClick = onRetry) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Try again")
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            TextButton(onClick = onOpenSettings) { Text("Settings") }
                        }
                    }
                }
            }

            if (activeSession != null && activeSession.entries.isNotEmpty()) {
                Surface(
                    color = Color(0x99101A30),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "LATEST ACTIVITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = SkySoft,
                            letterSpacing = 1.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        activeSession.entries.takeLast(4).forEach { entry ->
                            MainLogRow(entry)
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(if (state.phase == Phase.LISTENING) "Listening… or type instead" else "Ask SkyDroid…")
            },
            maxLines = 4,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val micColor = glowColor(Phase.LISTENING)
            Box(contentAlignment = Alignment.Center) {
                if (state.phase == Phase.LISTENING) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .background(micColor.copy(alpha = 0.18f), CircleShape),
                    )
                }
                FilledIconButton(
                    onClick = onStartListening,
                    enabled = state.phase != Phase.LISTENING,
                    modifier = Modifier.size(54.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFF132846),
                        contentColor = micColor,
                        disabledContainerColor = Color(0xFF132846),
                        disabledContentColor = micColor.copy(alpha = 0.5f),
                    ),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Talk to SkyDroid")
                }
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = { send() },
                enabled = input.isNotBlank(),
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                shape = RoundedCornerShape(20.dp),
            ) {
                Icon(Icons.Default.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Send")
            }
            if (state.busy) {
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Built-in commands run on your phone. Other requests go to the AI you chose.",
            style = MaterialTheme.typography.labelSmall,
            color = SkySoft,
        )
    }
}

@Composable
private fun SessionLogList(logs: List<SessionLog>) {
    var expandedId by rememberSaveable { mutableStateOf<Long?>(logs.firstOrNull()?.id) }

    if (logs.isEmpty()) {
        Surface(
            color = CardBackground,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, CardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(
                    "No requests yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF2F6FF),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Every request you make will appear here with what happened, what the AI did and every step it took. Logs stay on this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkySoft,
                )
            }
        }
        return
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(logs, key = { it.id }) { session ->
            val expanded = expandedId == session.id
            val running = session.finishedAt == null
            val outcomeColor = when {
                running -> glowColor(Phase.THINKING)
                session.outcome.equals("Done", true) -> SuccessGreen
                session.outcome.equals("Error", true) -> Color(0xFFFF6B7A)
                session.outcome.equals("Paused", true) -> Color(0xFFFFB454)
                else -> SkySoft
            }
            Surface(
                color = CardBackground,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    1.dp,
                    if (expanded) outcomeColor.copy(alpha = 0.45f) else CardBorder,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { expandedId = if (expanded) null else session.id },
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(outcomeColor, CircleShape),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = session.request.ifBlank { "(empty request)" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFEAF2FF),
                                maxLines = if (expanded) 4 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            val whenText = if (running) "Now" else dateFormat.format(Date(session.startedAt))
                            Text(
                                text = "${session.source} · $whenText · ${session.entries.size} events",
                                style = MaterialTheme.typography.labelSmall,
                                color = SkySoft,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = outcomeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, outcomeColor.copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = session.outcome,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = outcomeColor,
                                maxLines = 1,
                            )
                        }
                    }
                    AnimatedVisibility(visible = expanded) {
                        Column(Modifier.padding(top = 10.dp)) {
                            session.entries.forEach { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        text = timeFormat.format(Date(entry.at)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF6F82A6),
                                        modifier = Modifier.width(58.dp),
                                    )
                                    Box(
                                        Modifier
                                            .padding(top = 5.dp, end = 8.dp)
                                            .size(6.dp)
                                            .background(logKindColor(entry.kind), CircleShape),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFFE8EEFA),
                                        )
                                        if (entry.detail.isNotBlank()) {
                                            Text(
                                                text = entry.detail,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SkySoft,
                                            )
                                        }
                                    }
                                }
                            }
                            if (session.entries.isEmpty()) {
                                Text(
                                    "Waiting for the first step…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SkySoft,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainLogRow(entry: LogEntry) {
    val color = logKindColor(entry.kind)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFE8EEFA),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = SkySoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WarningCard(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
    Surface(
        color = Color(0xD91A2238),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Color(0xFF33456B)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniGlowDot(Phase.ASKING, size = 6.dp)
                Spacer(Modifier.width(6.dp))
                Text(title, fontWeight = FontWeight.SemiBold, color = Color(0xFFF2F6FF))
            }
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = SkySoft)
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ReplyCard(text: String, muted: Boolean = false, borderColor: Color = CardBorder) {
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
    ) {
        SelectionContainer {
            Text(
                text = text,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = if (muted) SkySoft else Color(0xFFE8EEFA),
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    settings: AppSettings,
    accessibilityOn: Boolean,
    testing: Boolean,
    testResult: String?,
    onBack: () -> Unit,
    onSave: (AppSettings, (String?) -> Unit) -> Unit,
    onTest: (String, String, String, String) -> Unit,
    onClearTest: () -> Unit,
    onOpenAccessibility: () -> Unit,
) {
    var providerId by remember(settings) { mutableStateOf(settings.providerId) }
    var baseUrl by remember(settings) { mutableStateOf(settings.baseUrl) }
    var model by remember(settings) { mutableStateOf(settings.model) }
    var apiKey by remember(settings) { mutableStateOf(settings.apiKey) }
    var askMode by remember(settings) { mutableStateOf(settings.askMode) }
    var instructions by remember(settings) { mutableStateOf(settings.instructions) }
    var preferOnDevice by remember(settings) { mutableStateOf(settings.preferOnDeviceSpeech) }
    var listenOnOpen by remember(settings) { mutableStateOf(settings.listenOnOpen) }
    var floatingButton by remember(settings) { mutableStateOf(settings.floatingButton) }
    var languageTag by remember(settings) { mutableStateOf(settings.languageTag) }
    var providerMenu by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val preset = ProviderCatalog.preset(providerId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color(0xFFEAF2FF))
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF2F6FF),
            )
        }
        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionCard("Your AI") {
                Box {
                    OutlinedButton(
                        onClick = { providerMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(preset.name, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = providerMenu,
                        onDismissRequest = { providerMenu = false },
                    ) {
                        ProviderCatalog.presets.forEach { candidate ->
                            DropdownMenuItem(
                                text = { Text(candidate.name) },
                                onClick = {
                                    if (candidate.id != providerId) {
                                        providerId = candidate.id
                                        baseUrl = candidate.baseUrl
                                        model = candidate.defaultModel
                                        apiKey = ""
                                        saveMessage = null
                                        saveError = null
                                        onClearTest()
                                    }
                                    providerMenu = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it; saveMessage = null; saveError = null },
                    label = { Text("Server address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it; saveMessage = null; saveError = null },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (preset.models.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Suggestions: " + preset.models.joinToString(", "),
                        style = MaterialTheme.typography.labelSmall,
                        color = SkySoft,
                    )
                }
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { newKey ->
                        apiKey = newKey
                        saveMessage = null
                        saveError = null
                        if (preset.requiresKey) {
                            val matches = ProviderCatalog.recognizeKey(newKey)
                            if (matches.size == 1 && matches[0].id != providerId) {
                                val recognized = matches[0]
                                providerId = recognized.id
                                baseUrl = recognized.baseUrl
                                model = recognized.defaultModel
                                onClearTest()
                            }
                        }
                    },
                    label = { Text(if (preset.requiresKey) "API key" else "API key (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(6.dp))
                Text(preset.note, style = MaterialTheme.typography.labelSmall, color = SkySoft)
                Spacer(Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { onTest(baseUrl, apiKey, model, providerId) },
                        enabled = !testing,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Testing…")
                        } else {
                            Text("Test connection")
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            saveMessage = null
                            saveError = null
                            val updated = AppSettings(
                                providerId = providerId,
                                baseUrl = baseUrl.trim(),
                                model = model.trim(),
                                apiKey = apiKey.trim(),
                                askMode = askMode,
                                instructions = instructions.take(3000),
                                preferOnDeviceSpeech = preferOnDevice,
                                listenOnOpen = listenOnOpen,
                                languageTag = languageTag.trim(),
                                floatingButton = floatingButton,
                            )
                            onSave(updated) { error ->
                                if (error == null) {
                                    saveMessage = "Saved. Your AI and settings stay on this phone."
                                    saveError = null
                                } else {
                                    saveMessage = null
                                    saveError = error
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save")
                    }
                }
                testResult?.let { result ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.startsWith("Connected")) SuccessGreen else MaterialTheme.colorScheme.error,
                    )
                }
                saveError?.let { error ->
                    Spacer(Modifier.height(6.dp))
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                saveMessage?.let { message ->
                    Spacer(Modifier.height(6.dp))
                    Text(message, style = MaterialTheme.typography.bodySmall, color = SuccessGreen)
                }
            }

            SectionCard("Ask before") {
                AskMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { askMode = mode }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        RadioButton(selected = askMode == mode, onClick = { askMode = mode })
                        Column(modifier = Modifier.padding(start = 4.dp)) {
                            Text(mode.label, fontWeight = FontWeight.Medium, color = Color(0xFFEAF2FF))
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = SkySoft,
                            )
                        }
                    }
                }
            }

            SectionCard("Overlay & voice") {
                SwitchRow(
                    title = "Floating button over apps",
                    subtitle = "A glowing button stays on top of other apps. Tap it to ask; drag it anywhere.",
                    checked = floatingButton,
                    onCheckedChange = { floatingButton = it },
                )
                SwitchRow(
                    title = "Listen when SkyDroid opens",
                    subtitle = "Opening the app or floating panel starts listening. Hiding it stops.",
                    checked = listenOnOpen,
                    onCheckedChange = { listenOnOpen = it },
                )
                SwitchRow(
                    title = "Turn speech into text on this phone",
                    subtitle = "Uses on-device speech when your phone supports it. Your voice isn't sent to the AI either way.",
                    checked = preferOnDevice,
                    onCheckedChange = { preferOnDevice = it },
                )
                OutlinedTextField(
                    value = languageTag,
                    onValueChange = { languageTag = it },
                    label = { Text("Language (optional)") },
                    placeholder = { Text("Automatic, e.g. en-US or ar-LY") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard("Instructions") {
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { if (it.length <= 3000) instructions = it },
                    label = { Text("Extra instructions for your AI") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    supportingText = { Text("${instructions.length}/3000") },
                )
                Text(
                    text = "These are sent with every request. Keep private text out of them.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkySoft,
                )
            }

            SectionCard("Access") {
                Text(
                    text = if (accessibilityOn) {
                        "Accessibility is on. SkyDroid can read the active screen, act for you and show the floating button."
                    } else {
                        "Accessibility is off. Turn it on so SkyDroid can see and control the screen."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accessibilityOn) SuccessGreen else SkySoft,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenAccessibility,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (accessibilityOn) "Open Accessibility settings" else "Turn on Accessibility")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "SkyDroid never draws a fake system dialog. It asks in its own window before anything that could cost you something, and Stop always works.",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkySoft,
                )
            }

            SectionCard("About") {
                Text(
                    text = "SkyDroid ${BuildConfig.VERSION_NAME} · MIT\nBuilt-in commands, speech-to-text, session logs and the approval guard run on this phone. Your words and a picture of the screen go only to the AI service you choose.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SkySoft,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = CardBackground,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF2F6FF),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontWeight = FontWeight.Medium, color = Color(0xFFEAF2FF))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SkySoft)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
