package app.skydroid.agent

import app.skydroid.data.AskMode

/**
 * Decides whether a step could cost the person something. Local facts come
 * first (the control's name, the app, the key). The AI's declared effect can
 * only add a question, never remove one (ASK-8).
 */
object SafetyPolicy {

    const val PAY = "pay"
    const val DELETE = "delete"
    const val RUN = "run"
    const val SEND = "send"
    const val RECORD = "record"
    const val MOVE = "move"
    const val AGREE = "agree"
    const val UNKNOWN = "unknown"

    private val order = listOf(PAY, DELETE, RUN, SEND, RECORD, MOVE, AGREE)

    private val latinWords = mapOf(
        PAY to listOf(
            "pay(?:ment)?", "buy", "purchase", "check ?out", "subscribe", "donate", "transfer",
            "withdraw", "bid", "book(?: (?:now|it|this|room|flight|ticket|table).*)?", "reserve",
            "order(?: now)?$", "(?:place|complete|submit|confirm) (?:your |my |the )?(?:order|booking|payment|purchase)",
            "pagar", "comprar", "payer", "acheter", "commander", "bezahlen", "kaufen", "kostenpflichtig",
            "paga", "acquista", "betalen", "kopen", "оплатить", "купить", "zapłać", "kup",
            "ادفع", "دفع", "شراء", "اشتري", "شراء الآن", "أدفع",
        ),
        DELETE to listOf(
            "delete", "remove", "erase", "trash", "discard", "uninstall", "wipe", "destroy",
            "don[’']?t save", "clear (?:all|history|data)", "empty (?:trash|bin|recycle bin)",
            "(?:close|deactivate) account", "reset (?:all|everything|settings|device|this pc)",
            "format (?:disk|drive|card)",
            "eliminar", "borrar", "supprimer", "effacer", "löschen", "entfernen", "excluir", "apagar",
            "elimina", "verwijderen", "удалить", "usuń",
            "حذف", "احذف", "إزالة", "مسح", "امسح",
        ),
        SEND to listOf(
            "send", "post", "publish", "share", "submit", "tweet", "invite",
            "enviar", "publicar", "compartir", "compartilhar", "envoyer", "publier", "partager",
            "senden", "veröffentlichen", "teilen", "invia", "pubblica", "condividi", "verzenden",
            "delen", "отправить", "опубликовать", "wyślij",
            "إرسال", "ارسل", "أرسل", "نشر", "مشاركة", "شارك",
        ),
        MOVE to listOf("move", "rename", "new folder with selection", "replace", "نقل", "إعادة تسمية"),
        AGREE to listOf(
            "allow", "authori[sz]e", "approve", "grant", "install", "sign(?: (?:now|here|document))?$",
            "deploy", "merge", "i agree",
            "السماح", "سماح", "تثبيت", "موافق",
        ),
    )

    private val unspaced = mapOf(
        PAY to Regex("支付|付款|购买|購買|下单|下單|订购|訂購|結帳|结账|結賬|購入|注文|支払|予約する|결제|구매|주문|지불|ادفع|شراء|دفع|भुगतान|खरीद"),
        DELETE to Regex("删除|刪除|移除|清空|卸载|解除安裝|削除|消去|ゴミ箱|삭제|제거|비우기|حذف|हटाएं|मिटाएं"),
        SEND to Regex("发送|發送|傳送|发布|發佈|發布|分享|提交|送信|投稿|共有|公開|보내기|전송|게시|공유|제출|إرسال|نشر|مشاركة|भेजें|साझा"),
        MOVE to Regex("移动|移動|重命名|重新命名|名前を変更|이동|이름 변경|نقل"),
        AGREE to Regex("授权|授權|允许|允許|批准|安装|安裝|許可|承認|インストール|허용|승인|설치|السماح|تثبيت"),
    )

    private val latinPatterns: List<Pair<String, Regex>> = latinWords.map { (kind, words) ->
        kind to Regex(
            "(?<![\\p{L}\\p{N}])(?:" + words.joinToString("|") + ")(?![\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE,
        )
    }

    // Looks expensive but only opens a page or sorts a list.
    private val harmless = Regex(
        "^(?:orders|order (?:by|history)|posts$|bookings$|payments?$|shared|move (?:up|down))$",
        RegexOption.IGNORE_CASE,
    )

    private val terminals = Regex(
        "termux|terminal|connectbot|jackpal|com\\.termux|shell|ssh|scp|adb",
        RegexOption.IGNORE_CASE,
    )
    private val messengers = Regex(
        "mms|messaging|messenger|messages|whatsapp|telegram|signal|slack|discord|teams|wechat|kakaotalk|viber|skype|zoom|line\\.android|gmail|outlook|mail",
        RegexOption.IGNORE_CASE,
    )

    private val diacritics = Regex("[\\u064B-\\u0652\\u0640]")

    fun named(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val cleaned = name.replace(diacritics, "").trim()
        if (harmless.matches(cleaned)) return null
        for ((kind, pattern) in latinPatterns) {
            if (pattern.containsMatchIn(cleaned)) return kind
        }
        for ((kind, pattern) in unspaced) {
            if (pattern.containsMatchIn(cleaned)) return kind
        }
        return null
    }

    private fun submits(step: AgentStep, packageName: String): String? {
        if (terminals.containsMatchIn(packageName)) return RUN
        if (messengers.containsMatchIn(packageName)) return SEND
        return if (step.effect == Effect.NONE) null else UNKNOWN
    }

    /**
     * Returns why this step could cost something, or null if it couldn't.
     * @param targetLabel label of the tapped element, or null for a coordinate
     * tap or an unlabeled control.
     */
    fun cost(step: AgentStep, targetLabel: String?, packageName: String): String? {
        val found = mutableListOf<String>()
        val action = step.action
        if (step.effect != Effect.NONE) found.add(step.effect.wire)
        if (action.isTap) {
            val kind = named(targetLabel)
            if (kind != null) {
                found.add(kind)
            } else if (targetLabel.isNullOrBlank() && step.effect != Effect.NONE) {
                // Unknown target and the AI says it matters.
                found.add(UNKNOWN)
            }
        }
        if (action == ActionType.TYPE) {
            val text = step.text.orEmpty()
            if (text.contains('\n') || text.contains('\r')) {
                submits(step, packageName)?.let { found.add(it) }
            }
        }
        if (action == ActionType.PRESS && step.text == "enter") {
            submits(step, packageName)?.let { found.add(it) }
        }
        return order.firstOrNull { found.contains(it) } ?: if (found.contains(UNKNOWN)) UNKNOWN else null
    }

    /** In "every tap and keystroke" mode, asks before nearly everything. */
    fun needsReview(step: AgentStep): Boolean = when (step.action) {
        ActionType.TAP, ActionType.LONG_PRESS, ActionType.SWIPE, ActionType.TYPE -> true
        ActionType.PRESS -> step.text == "enter"
        else -> false
    }

    fun asks(step: AgentStep, kind: String?, mode: AskMode, numbered: Boolean = false): Boolean {
        if (numbered) return true
        if (mode == AskMode.NEVER) return false
        if (mode == AskMode.MATTERS) return kind != null
        return needsReview(step)
    }

    /**
     * Paying, deleting, running a command and clicking something unnamed need
     * a tap or key press, never voice (ASK-6).
     */
    fun needsHand(step: AgentStep, kind: String?, hasTarget: Boolean): Boolean =
        kind in listOf(PAY, DELETE, RUN, UNKNOWN) || (step.action.isTap && !hasTarget)

    fun describeKind(kind: String): String = when (kind) {
        PAY -> "This could pay, order or book something."
        DELETE -> "This could delete something."
        RUN -> "This could run a command or send a message."
        SEND -> "This could send, post or share something."
        MOVE -> "This could move or rename something."
        AGREE -> "This could accept terms, install something or grant access."
        RECORD -> "This could record your screen."
        else -> "SkyDroid can't tell what this does."
    }
}
