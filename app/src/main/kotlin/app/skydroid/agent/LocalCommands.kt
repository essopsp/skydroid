package app.skydroid.agent

data class LastScroll(val at: Long, val direction: Int)

sealed interface LocalCommand {
    data class Scroll(val direction: String, val amount: Int, val toEdge: Boolean = false) : LocalCommand
    data class Press(val key: String) : LocalCommand
    data class OpenApp(val query: String) : LocalCommand
    data class TypeText(val text: String) : LocalCommand
    data class Label(val text: String) : LocalCommand
    data object Screenshot : LocalCommand
    data object ShowNumbers : LocalCommand
    data class TapNumber(val number: Int) : LocalCommand
    data object More : LocalCommand
    data class Wait(val millis: Long = 400) : LocalCommand
}

/**
 * Built-in commands that run on the phone with no AI and no network.
 * The whole sentence must match (CMD-1); anything else goes to the AI.
 */
object LocalCommands {

    private val typePattern = Regex("^type ([\\s\\S]+)$", RegexOption.IGNORE_CASE)
    private val labelPattern = Regex("^label ([\\s\\S]+)$", RegexOption.IGNORE_CASE)

    private val prefixHey = Regex("^(?:hey,?\\s+)?sky\\s*droid,?\\s+", RegexOption.IGNORE_CASE)
    private val prefixCanYou = Regex("^(?:please,?\\s+)?(?:can|could)\\s+you\\s+", RegexOption.IGNORE_CASE)
    private val prefixPlease = Regex("^please,?\\s+", RegexOption.IGNORE_CASE)
    private val suffixPlease = Regex(",?\\s*please$", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = Regex("[.!?؟。！]+$")
    private val arabicDiacritics = Regex("[\\u064B-\\u0652\\u0640]")

    private val scrollPattern =
        Regex("^scroll (up|down)(?: (a (?:little(?: bit)?|bit)(?: more)?|more|again|\\d+))?$")
    private val swipeAmountPattern = Regex("^swipe (up|down)(?: (a (?:little(?: bit)?|bit)(?: more)?|more|again|\\d+))?$")
    private val openPattern = Regex("^open (?:up )?(?:(?:the|my) )?(.+?)(?: (?:app|application))?$")
    private val tapNumberPattern = Regex("^(?:tap|click|press) (?:number |the number )?(\\d{1,2})$")
    private val tapArabicPattern = Regex("^(?:اضغط|المس|انقر) (?:رقم )?(\\d{1,2})$")
    private val openArabicPattern = Regex("^افتح (.+)$")

    private val separatorPattern = Regex(
        "\\s*(?:,|;|،|؛|、|，|\\bthen\\b|\\band\\b|ثم|然后)\\s*",
        RegexOption.IGNORE_CASE,
    )
    // Speech often arrives without punctuation: "open whatsapp open facebook".
    private val nextCommandPattern = Regex(
        "\\s+(?=(?:open|افتح|scroll|tap|click|press|show|go|مرر|ارجع|الرئيسية)\\b)",
        RegexOption.IGNORE_CASE,
    )

    private fun splitSegments(input: String): List<String> {
        val first = input.split(separatorPattern).map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        for (part in first) {
            val sub = part.split(nextCommandPattern).map { it.trim() }.filter { it.isNotEmpty() }
            result += sub
        }
        return result
    }

    /**
     * Parses one or more built-in commands in a single sentence, such as
     * "open WhatsApp, open Facebook". Returns null if any part needs the AI,
     * or if a single part is literal `type`/`label` (which may contain commas).
     */
    fun parseAll(input: String, now: Long = 0, lastScroll: LastScroll? = null): List<LocalCommand>? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        // Literal type/label always wins; their text may contain commas.
        val single = parse(raw, now, lastScroll)
        if (single is LocalCommand.TypeText || single is LocalCommand.Label) return listOf(single)
        val segments = splitSegments(withoutCommandPrefix(raw))
        if (segments.isEmpty()) return null
        if (segments.size == 1) {
            val command = parse(segments.first(), now, lastScroll) ?: return null
            if (command is LocalCommand.TypeText || command is LocalCommand.Label) return null
            return listOf(command)
        }
        val commands = mutableListOf<LocalCommand>()
        for (segment in segments) {
            val command = parse(segment, now, lastScroll) ?: return null
            if (command is LocalCommand.TypeText || command is LocalCommand.Label) return null
            commands += command
        }
        return commands
    }

    fun withoutCommandPrefix(input: String): String =
        input.replace(prefixHey, "")
            .replace(prefixCanYou, "")
            .replace(prefixPlease, "")

    private val whitespace = Regex("\\s+")
    private val clausePunctuation = Regex("[,;:!?؟。]")
    private val clauseWords = Regex("\\b(?:and|then|with)\\b")

    fun spoken(input: String): String {
        val lower = input.trim().lowercase()
            .replace(arabicDiacritics, "")
        return withoutCommandPrefix(lower)
            .replace(trailingPunctuation, "")
            .trim()
            .replace(whitespace, " ")
            .replace(suffixPlease, "")
            .trim()
    }

    /**
     * @param input raw typed or transcribed request.
     * @param now current time in ms (for "a little more" follow-up).
     * @param lastScroll the last successful local scroll, if any.
     */
    fun parse(input: String, now: Long = 0, lastScroll: LastScroll? = null): LocalCommand? {
        val raw = input.trim()
        if (raw.isEmpty()) return null

        // CMD-4: everything after `type`/`label` is taken literally.
        typePattern.find(raw)?.let { match ->
            val text = match.groupValues[1]
            if (text.isNotBlank()) return LocalCommand.TypeText(text)
        }
        labelPattern.find(raw)?.let { match ->
            val text = match.groupValues[1].trim()
            if (text.isNotEmpty()) return LocalCommand.Label(text)
        }

        val text = spoken(raw)

        // Multilingual quick phrases (English, Arabic, Chinese).
        when (text) {
            "向下滚动", "向下滾動", "往下滚" -> return LocalCommand.Scroll("down", 600)
            "向上滚动", "向上捲動", "往上滚" -> return LocalCommand.Scroll("up", 600)
        }
        when (text) {
            "返回", "后退" -> return LocalCommand.Press("back")
            "主页", "主屏幕" -> return LocalCommand.Press("home")
            "最近任务", "最近的应用" -> return LocalCommand.Press("recents")
            "截图", "截屏" -> return LocalCommand.Screenshot
            "显示数字", "显示编号" -> return LocalCommand.ShowNumbers
        }
        if (text == "مرر للأسفل" || text == "مرر لأسفل" || text == "انزل") {
            return LocalCommand.Scroll("down", 600)
        }
        if (text == "مرر للأعلى" || text == "مرر لأعلى" || text == "ارفع") {
            return LocalCommand.Scroll("up", 600)
        }
        when (text) {
            "ارجع", "رجوع", "عد" -> return LocalCommand.Press("back")
            "الرئيسية", "اذهب للرئيسية", "الشاشة الرئيسية" -> return LocalCommand.Press("home")
            "التطبيقات الأخيرة", "التطبيقات الحديثة" -> return LocalCommand.Press("recents")
            "لقطة شاشة", "خذ لقطة شاشة" -> return LocalCommand.Screenshot
            "أظهر الأرقام", "اظهر الارقام", "اعرض الأرقام" -> return LocalCommand.ShowNumbers
        }
        tapArabicPattern.find(text)?.let { match ->
            val number = match.groupValues[1].toIntOrNull()
            if (number != null && number in 1..99) return LocalCommand.TapNumber(number)
        }
        openArabicPattern.find(text)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotEmpty()) return LocalCommand.OpenApp(query)
        }

        if (text == "a little more" || text == "a bit more" || text == "scroll a little more") {
            return if (lastScroll != null && now - lastScroll.at in 0..15_000) LocalCommand.More else null
        }

        scrollPattern.find(text)?.let { match ->
            val direction = match.groupValues[1]
            val amountRaw = match.groupValues[2]
            val amount = when {
                amountRaw.startsWith("a ") -> 200
                amountRaw.isEmpty() || amountRaw == "more" || amountRaw == "again" -> 600
                else -> amountRaw.toIntOrNull()?.coerceIn(1, 3000)
            } ?: return null
            return LocalCommand.Scroll(direction, amount)
        }
        swipeAmountPattern.find(text)?.let { match ->
            val direction = match.groupValues[1]
            val amountRaw = match.groupValues[2]
            val amount = when {
                amountRaw.startsWith("a ") -> 200
                amountRaw.isEmpty() || amountRaw == "more" || amountRaw == "again" -> 600
                else -> amountRaw.toIntOrNull()?.coerceIn(1, 3000)
            } ?: return null
            return LocalCommand.Scroll(direction, amount)
        }
        when (text) {
            "scroll to the top", "scroll to top" -> return LocalCommand.Scroll("up", 600, toEdge = true)
            "scroll to the bottom", "scroll to bottom" -> return LocalCommand.Scroll("down", 600, toEdge = true)
            "page up" -> return LocalCommand.Scroll("up", 600)
            "page down" -> return LocalCommand.Scroll("down", 600)
        }

        when (text) {
            "go back", "back" -> return LocalCommand.Press("back")
            "go home", "home" -> return LocalCommand.Press("home")
            "recents", "recent apps", "switch apps", "show recent apps" -> return LocalCommand.Press("recents")
            "notifications", "show notifications", "open notifications", "notification shade" ->
                return LocalCommand.Press("notifications")
            "quick settings", "open quick settings", "show quick settings" ->
                return LocalCommand.Press("quicksettings")
        }

        when (text) {
            "show numbers", "show me the numbers", "show number labels" -> return LocalCommand.ShowNumbers
        }
        tapNumberPattern.find(text)?.let { match ->
            val number = match.groupValues[1].toIntOrNull()
            if (number != null && number in 1..99) return LocalCommand.TapNumber(number)
        }

        when (text) {
            "screenshot", "take a screenshot", "take screenshot", "copy a screenshot" -> return LocalCommand.Screenshot
            "wait" -> return LocalCommand.Wait(400)
        }

        openPattern.find(text)?.let { match ->
            val query = match.groupValues[1].trim()
            // CMD-1: "open X and do Y" is a request for the AI, not an app name.
            val looksLikeClause = clausePunctuation.containsMatchIn(query) ||
                clauseWords.containsMatchIn(query)
            if (query.isNotEmpty() && !query.startsWith("workflow") && !looksLikeClause) {
                return LocalCommand.OpenApp(query)
            }
        }
        return null
    }
}
