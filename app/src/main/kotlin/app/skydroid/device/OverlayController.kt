package app.skydroid.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

enum class ApprovalResult { ALLOW, DENY, TIMEOUT, STOPPED }

data class ApprovalRequest(
    val title: String,
    val detail: String,
    val reason: String,
    val appLabel: String,
    val needsHand: Boolean,
    val allowVoice: Boolean,
    val timeoutMs: Long = 24_000,
    val ignoreFirstMs: Long = 400,
)

data class Mark(
    val text: String,
    val x: Float,
    val y: Float,
    val bounds: NodeBounds? = null,
)

data class NumberedNode(
    val number: Int,
    val label: String?,
    val bounds: NodeBounds,
)

/**
 * Draws marks, numbered controls and the approval question using
 * TYPE_ACCESSIBILITY_OVERLAY windows. The approval question has its own
 * window, separate from the bar (BAR-5), and only a person can answer it
 * (ASK-1). No timer or model can approve an action.
 */
class OverlayController(private val appContext: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var marksView: MarkOverlayView? = null
    private var numbersView: NumberOverlayView? = null
    private var markClear: Runnable? = null
    private var numbersClear: Runnable? = null

    private var approvalView: View? = null
    private var approvalContinuation: CancellableContinuation<ApprovalResult>? = null
    private var approvalCleanup: (() -> Unit)? = null

    private val app get() = AgentAccessibilityService.instance

    suspend fun askApproval(request: ApprovalRequest): ApprovalResult = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { cont ->
            val service = app
            if (service == null) {
                if (cont.isActive) cont.resume(ApprovalResult.STOPPED)
                return@suspendCancellableCoroutine
            }
            // Only one question at a time.
            completeApproval(ApprovalResult.STOPPED)
            approvalContinuation = cont
            try {
                showApprovalWindow(service, request)
            } catch (_: Exception) {
                approvalContinuation = null
                if (cont.isActive) cont.resume(ApprovalResult.STOPPED)
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation {
                main.post { completeApproval(ApprovalResult.STOPPED) }
            }
        }
    }

    fun cancelApproval() {
        main.post { completeApproval(ApprovalResult.STOPPED) }
    }

    fun showMarks(marks: List<Mark>, durationMs: Long = 7000) {
        main.post {
            val service = app ?: return@post
            markClear?.let { main.removeCallbacks(it) }
            val view = marksView ?: MarkOverlayView(service).also { created ->
                if (!addOverlay(service, created, touchable = false)) return@also
                marksView = created
            }
            view.setMarks(marks)
            val runnable = Runnable { clearMarks() }
            markClear = runnable
            main.postDelayed(runnable, durationMs)
        }
    }

    fun clearMarks() {
        main.post {
            markClear?.let { main.removeCallbacks(it) }
            markClear = null
            marksView?.let { view ->
                view.setMarks(emptyList())
                removeOverlay(view)
            }
            marksView = null
        }
    }

    fun showNumbers(nodes: List<NumberedNode>, durationMs: Long = 20_000) {
        main.post {
            val service = app ?: return@post
            numbersClear?.let { main.removeCallbacks(it) }
            val view = numbersView ?: NumberOverlayView(service).also { created ->
                if (!addOverlay(service, created, touchable = false)) return@also
                numbersView = created
            }
            view.setNumbers(nodes)
            val runnable = Runnable { clearNumbers() }
            numbersClear = runnable
            main.postDelayed(runnable, durationMs)
        }
    }

    fun clearNumbers() {
        main.post {
            numbersClear?.let { main.removeCallbacks(it) }
            numbersClear = null
            numbersView?.let { view ->
                view.setNumbers(emptyList())
                removeOverlay(view)
            }
            numbersView = null
        }
    }

    fun clearAll() {
        clearMarks()
        clearNumbers()
        cancelApproval()
    }

    // ---- approval window ----

    @SuppressLint("ClickableViewAccessibility")
    private fun showApprovalWindow(service: AgentAccessibilityService, request: ApprovalRequest) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = service.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = FrameLayout(service).apply {
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            isClickable = true
            setOnClickListener { }
            contentDescription = "SkyDroid asks for approval"
        }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(16))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#FF101A30"))
                setStroke(dp(1), Color.parseColor("#FF2C416B"))
            }
        }

        val title = TextView(service).apply {
            text = request.title
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }
        val app = TextView(service).apply {
            text = request.appLabel
            setTextColor(Color.parseColor("#FF8FB7FF"))
            textSize = 13f
        }
        val detail = TextView(service).apply {
            text = request.detail
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, dp(10), 0, dp(6))
        }
        val reason = TextView(service).apply {
            text = request.reason
            setTextColor(Color.parseColor("#FFFFC857"))
            textSize = 13f
        }
        val progress = ProgressBar(service, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = request.timeoutMs.toInt()
            progress = max
            isIndeterminate = false
            setPadding(0, dp(12), 0, dp(6))
        }
        val hint = TextView(service).apply {
            text = if (request.needsHand) {
                "Tap Allow. Voice isn't accepted for this step."
            } else if (request.allowVoice) {
                "Say “Allow”, or tap Allow."
            } else {
                "Tap Allow to continue."
            }
            setTextColor(Color.parseColor("#FFB7C4DB"))
            textSize = 12f
        }
        val countdown = TextView(service).apply {
            setTextColor(Color.parseColor("#FFB7C4DB"))
            textSize = 12f
            text = "24s"
        }

        val allow = makeButton(service, "Allow", Color.parseColor("#FF6EA8FF"), Color.parseColor("#FF06101F"), density)
        val deny = makeButton(service, "Deny", Color.parseColor("#FF1B2740"), Color.parseColor("#FFE8EEFA"), density)

        val buttonRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        val denyParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(10) }
        val allowParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        buttonRow.addView(deny, denyParams)
        buttonRow.addView(allow, allowParams)

        val footer = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        footer.addView(hint, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(countdown)

        card.addView(title)
        card.addView(app)
        card.addView(detail)
        card.addView(reason)
        card.addView(progress)
        card.addView(footer)
        card.addView(buttonRow)

        val cardParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.CENTER
            marginStart = dp(22)
            marginEnd = dp(22)
        }
        root.addView(card, cardParams)
        // Keep taps outside the card from reaching the app underneath.
        root.setOnClickListener { }
        card.isClickable = true

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val startAt = System.currentTimeMillis()
        var voiceRecognizer: SpeechRecognizer? = null
        var finished = false

        lateinit var tick: Runnable
        tick = Runnable {
            if (finished) return@Runnable
            val elapsed = System.currentTimeMillis() - startAt
            val remaining = (request.timeoutMs - elapsed).coerceAtLeast(0)
            progress.progress = remaining.toInt()
            countdown.text = "${(remaining / 1000) + if (remaining % 1000 > 0) 1 else 0}s"
            if (elapsed >= request.timeoutMs) {
                completeApproval(ApprovalResult.TIMEOUT)
            } else {
                main.postDelayed(tick, 250)
            }
        }

        val enableRunnable = Runnable {
            if (finished) return@Runnable
            allow.isEnabled = true
            deny.isEnabled = true
            allow.alpha = 1f
            deny.alpha = 1f
        }

        val complete: (ApprovalResult) -> Unit = { result ->
            if (!finished) {
                finished = true
                main.removeCallbacks(tick)
                main.removeCallbacks(enableRunnable)
                try {
                    voiceRecognizer?.destroy()
                } catch (_: Exception) {
                }
                completeApproval(result)
            }
        }

        allow.isEnabled = false
        deny.isEnabled = false
        allow.alpha = 0.45f
        deny.alpha = 0.45f
        allow.setOnClickListener {
            if (System.currentTimeMillis() - startAt >= request.ignoreFirstMs) complete(ApprovalResult.ALLOW)
        }
        deny.setOnClickListener {
            if (System.currentTimeMillis() - startAt >= request.ignoreFirstMs) complete(ApprovalResult.DENY)
        }

        approvalCleanup = {
            main.removeCallbacks(tick)
            main.removeCallbacks(enableRunnable)
            try {
                voiceRecognizer?.destroy()
            } catch (_: Exception) {
            }
        }

        try {
            wm.addView(root, params)
        } catch (e: Exception) {
            approvalCleanup = null
            throw e
        }
        approvalView = root
        main.postDelayed(tick, 250)
        main.postDelayed(enableRunnable, request.ignoreFirstMs)

        if (request.allowVoice && !request.needsHand) {
            voiceRecognizer = startVoiceApproval(service) { isAllow ->
                if (!finished && System.currentTimeMillis() - startAt >= request.ignoreFirstMs) {
                    complete(if (isAllow) ApprovalResult.ALLOW else ApprovalResult.DENY)
                }
            }
        }
    }

    // The old window is already removed by completeApproval() before a new one opens.
    private fun completeApproval(result: ApprovalResult) {
        val cont = approvalContinuation ?: return
        approvalContinuation = null
        approvalCleanup?.invoke()
        approvalCleanup = null
        approvalView?.let { removeOverlay(it) }
        approvalView = null
        if (cont.isActive) cont.resume(result)
    }

    private fun addOverlay(service: AgentAccessibilityService, view: View, touchable: Boolean): Boolean {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        return try {
            wm.addView(view, params)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun removeOverlay(view: View) {
        val service = app ?: return
        try {
            (service.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun makeButton(
        service: Context,
        label: String,
        backgroundColor: Int,
        foreground: Int,
        density: Float,
    ): TextView = TextView(service).apply {
        text = label
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(foreground)
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(backgroundColor)
        }
        contentDescription = label
    }

    // ---- voice "Allow" ----

    @SuppressLint("MissingPermission")
    private fun startVoiceApproval(
        service: AgentAccessibilityService,
        onAnswer: (Boolean) -> Unit,
    ): SpeechRecognizer? {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val recognizer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        } catch (_: Exception) {
            return null
        }

        val allowWords = setOf("allow", "yes", "ok", "okay", "go ahead", "yes allow")
        val denyWords = setOf("no", "stop", "cancel", "deny", "nope")
        var destroyed = false

        fun listen() {
            if (destroyed) return
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                recognizer.startListening(intent)
            } catch (_: Exception) {
            }
        }

        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onError(error: Int) {
                if (!destroyed && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                    error != SpeechRecognizer.ERROR_CLIENT
                ) {
                    main.postDelayed({ listen() }, 250)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .lowercase()
                    .trim()
                    .replace(Regex("[.!?،؟]+$"), "")
                    .replace(Regex("\\s+"), " ")
                if (text in allowWords) {
                    destroyed = true
                    try {
                        recognizer.destroy()
                    } catch (_: Exception) {
                    }
                    onAnswer(true)
                } else if (text in denyWords) {
                    destroyed = true
                    try {
                        recognizer.destroy()
                    } catch (_: Exception) {
                    }
                    onAnswer(false)
                } else {
                    listen()
                }
            }
        })
        listen()
        return recognizer
    }

    private class MarkOverlayView(context: Context) : View(context) {
        private var marks: List<Mark> = emptyList()
        private val dp = resources.displayMetrics.density
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF6EA8FF") }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF6EA8FF")
            style = Paint.Style.STROKE
            strokeWidth = 3f * dp
        }
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E6101A30") }
        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f * dp
            typeface = Typeface.DEFAULT_BOLD
        }

        fun setMarks(next: List<Mark>) {
            marks = next
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            for (mark in marks) {
                val cx = mark.x / 1000f * w
                val cy = mark.y / 1000f * h
                mark.bounds?.let { b ->
                    val left = b.left / 1000f * w
                    val top = b.top / 1000f * h
                    val right = b.right / 1000f * w
                    val bottom = b.bottom / 1000f * h
                    canvas.drawRoundRect(RectF(left, top, right, bottom), 8f * dp, 8f * dp, stroke)
                }
                val label = mark.text.take(40)
                val textWidth = textPaint.measureText(label)
                val padH = 10f * dp
                val padV = 6f * dp
                val boxWidth = textWidth + padH * 2
                val boxHeight = textPaint.textSize + padV * 2
                val boxLeft = (cx - boxWidth / 2f).coerceIn(4f, (w - boxWidth - 4f).coerceAtLeast(4f))
                val boxTop = (cy - boxHeight - 18f * dp).coerceAtLeast(4f)
                val rect = RectF(boxLeft, boxTop, boxLeft + boxWidth, boxTop + boxHeight)
                canvas.drawRoundRect(rect, 10f * dp, 10f * dp, bg)
                canvas.drawRoundRect(rect, 10f * dp, 10f * dp, stroke)
                canvas.drawText(label, boxLeft + padH, boxTop + padV + textPaint.textSize * 0.82f, textPaint)
                // Small pointer triangle under the pill.
                val path = Path().apply {
                    moveTo(cx - 7f * dp, rect.bottom)
                    lineTo(cx + 7f * dp, rect.bottom)
                    lineTo(cx, rect.bottom + 9f * dp)
                    close()
                }
                canvas.drawPath(path, fill)
            }
        }
    }

    private class NumberOverlayView(context: Context) : View(context) {
        private var numbers: List<NumberedNode> = emptyList()
        private val dp = resources.displayMetrics.density
        private val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFE8F1FF") }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF6EA8FF")
            style = Paint.Style.STROKE
            strokeWidth = 2f * dp
        }
        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF06101F")
            textSize = 13f * dp
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        fun setNumbers(next: List<NumberedNode>) {
            numbers = next
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            for (item in numbers) {
                val b = item.bounds
                val cx = (b.centerX / 1000f * w).coerceIn(16f * dp, w - 16f * dp)
                val cy = (b.top / 1000f * h + 14f * dp).coerceIn(16f * dp, h - 16f * dp)
                val radius = 13f * dp
                canvas.drawCircle(cx, cy, radius, circle)
                canvas.drawCircle(cx, cy, radius, ring)
                val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(item.number.toString(), cx, baseline, textPaint)
            }
        }
    }
}
