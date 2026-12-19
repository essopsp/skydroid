package app.skydroid.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skydroid.agent.AgentUiState
import app.skydroid.agent.LogEntry
import app.skydroid.agent.LogKind
import app.skydroid.agent.Phase
import app.skydroid.agent.SessionLog
import app.skydroid.data.AppSettings
import app.skydroid.ui.theme.GlowOrb
import app.skydroid.ui.theme.SkySoft
import app.skydroid.ui.theme.glowColor
import kotlin.math.abs

@Composable
fun FloatingBubble(
    state: AgentUiState,
    onOpen: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragged = false
                    var totalX = 0f
                    var totalY = 0f
                    drag(down.id) { change ->
                        val delta = change.positionChange()
                        totalX += delta.x
                        totalY += delta.y
                        if (!dragged && abs(totalX) + abs(totalY) > viewConfiguration.touchSlop) {
                            dragged = true
                        }
                        if (dragged) {
                            change.consume()
                            onDrag(delta.x, delta.y)
                        }
                    }
                    if (dragged) onDragEnd() else onOpen()
                }
            },
    ) {
        if (state.phase != Phase.IDLE) {
            OverlayStatusPill(state, Modifier.padding(end = 8.dp))
        }
        GlowOrb(phase = state.phase, size = 64.dp)
    }
}

@Composable
fun OverlayStatusPill(state: AgentUiState, modifier: Modifier = Modifier) {
    val color = glowColor(state.phase)
    val text = when (state.phase) {
        Phase.LISTENING -> state.transcript.ifBlank { "Listening…" }
        Phase.THINKING -> state.thinking.ifBlank { state.status }
        else -> state.status
    }.replace("\n", " ").trim().ifBlank { state.phase.name.lowercase().replaceFirstChar { it.uppercase() } }
        .let { if (it.length > 34) it.take(34) + "…" else it }
    Surface(
        color = Color(0xE6101A30),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(color, RoundedCornerShape(50)),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                color = Color(0xFFEAF2FF),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AgentOverlayPanel(
    state: AgentUiState,
    settings: AppSettings,
    session: SessionLog?,
    onSubmit: (String) -> Unit,
    onMic: () -> Unit,
    onStop: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    fun send() {
        val text = input.trim()
        if (text.isNotEmpty()) {
            input = ""
            onSubmit(text)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD9050A14), Color(0xB3050A14)),
                    ),
                )
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 54.dp, start = 12.dp, end = 12.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xF2101A30),
                border = BorderStroke(1.dp, glowColor(state.phase).copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlowOrb(state.phase, size = 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "SkyDroid",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFEAF2FF),
                            )
                            Spacer(Modifier.height(4.dp))
                            OverlayStatusPill(state)
                        }
                        TextButton(onClick = onOpenApp) { Text("App") }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                if (state.phase == Phase.LISTENING) "Listening… or type instead"
                                else "Ask SkyDroid…",
                            )
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledIconButton(
                            onClick = onMic,
                            enabled = state.phase != Phase.LISTENING,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Talk to SkyDroid")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { send() },
                            enabled = input.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send")
                        }
                        if (state.busy) {
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onStop,
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }

                    if (state.reply.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = Color(0xFF162644),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFF2C416B)),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = state.reply,
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFE8EEFA),
                                )
                            }
                        }
                    }
                    state.error?.let { error ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = error,
                            color = Color(0xFFFFB4AB),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    if (session != null && session.entries.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "LIVE ACTIVITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = SkySoft,
                            letterSpacing = 1.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        session.entries.takeLast(4).forEach { entry ->
                            OverlayLogRow(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayLogRow(entry: LogEntry) {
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
                .background(color, RoundedCornerShape(50)),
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

fun logKindColor(kind: LogKind): Color = when (kind) {
    LogKind.COMMAND -> Color(0xFF3DE8D2)
    LogKind.AI -> Color(0xFFA78BFA)
    LogKind.TOOL -> Color(0xFF4CC9F0)
    LogKind.STEP -> Color(0xFF6EA8FF)
    LogKind.APPROVAL -> Color(0xFFFFB454)
    LogKind.SCREEN -> Color(0xFF8FB7FF)
    LogKind.RESULT -> Color(0xFF5CE6A0)
    LogKind.ERROR -> Color(0xFFFF6B7A)
    LogKind.INFO -> SkySoft
}
