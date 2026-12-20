package app.skydroid.device

import java.text.Normalizer

data class LaunchableApp(
    val packageName: String,
    val activityName: String,
    val label: String,
) {
    // Cached: sorting and matching touch this for every app on every launch.
    val normalizedLabel: String by lazy { AppResolver.normalizeName(label) }
}

sealed interface AppResolveResult {
    data class Found(val app: LaunchableApp) : AppResolveResult
    data class Ambiguous(val candidates: List<LaunchableApp>) : AppResolveResult
    data object NotFound : AppResolveResult
}

/**
 * Pure app-name matching. Maps common English/Arabic names (and package
 * variants such as WhatsApp Business or Facebook Lite) to installed launcher
 * apps, and falls back to matching the phone's own (possibly localized) app
 * labels. No shell, no fuzzy matching to unknown packages (CMD-6).
 */
object AppResolver {

    private val aliases: Map<String, List<String>> = mapOf(
        "settings" to listOf("com.android.settings"),
        "camera" to listOf(
            "com.android.camera", "com.google.android.GoogleCamera",
            "com.samsung.android.camera", "com.sec.android.app.camera",
            "com.oplus.camera", "com.miui.camera", "com.huawei.camera",
        ),
        "phone" to listOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.miui.dialer"),
        "dialer" to listOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer"),
        "messages" to listOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging", "com.miui.smsextra"),
        "sms" to listOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging"),
        "browser" to listOf(
            "com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser",
            "com.microsoft.emmx", "com.opera.browser", "com.brave.browser",
        ),
        "chrome" to listOf("com.android.chrome"),
        "firefox" to listOf("org.mozilla.firefox"),
        "files" to listOf("com.google.android.documentsui", "com.android.documentsui", "com.android.fileexplorer", "com.sec.android.app.myfiles", "com.miui.fileexplorer"),
        "file manager" to listOf("com.google.android.documentsui", "com.android.documentsui", "com.android.fileexplorer", "com.sec.android.app.myfiles"),
        "gallery" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.android.gallery3d", "com.miui.gallery"),
        "photos" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.android.gallery3d", "com.miui.gallery"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage", "com.miui.clock"),
        "calendar" to listOf("com.google.android.calendar", "com.samsung.android.calendar", "com.android.calendar"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator", "com.miui.calculator"),
        "contacts" to listOf("com.google.android.contacts", "com.android.contacts", "com.samsung.android.contacts"),
        "play store" to listOf("com.android.vending"),
        "play" to listOf("com.android.vending"),
        "youtube" to listOf("com.google.android.youtube"),
        "maps" to listOf("com.google.android.apps.maps"),
        "gmail" to listOf("com.google.android.gm"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whatsapp business" to listOf("com.whatsapp.w4b"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite", "com.facebook.mlite"),
        "facebook lite" to listOf("com.facebook.lite", "com.facebook.mlite"),
        "messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "instagram" to listOf("com.instagram.android"),
        "threads" to listOf("com.instagram.barcelona"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"),
        "snapchat" to listOf("com.snapchat.android"),
        "x" to listOf("com.twitter.android", "com.x.android"),
        "twitter" to listOf("com.twitter.android", "com.x.android"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.plus"),
        "signal" to listOf("org.thoughtcrime.securesms"),
        "viber" to listOf("com.viber.voip"),
        "imo" to listOf("com.imo.android.imoim"),
        "linkedin" to listOf("com.linkedin.android"),
        "spotify" to listOf("com.spotify.music"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "notes" to listOf("com.google.android.keep", "com.samsung.android.app.notes", "com.miui.notes"),
        "keep" to listOf("com.google.android.keep"),
        // Arabic names people actually say, mapped to the same packages/labels.
        "واتساب" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "واتساب بزنس" to listOf("com.whatsapp.w4b"),
        "واتساب للأعمال" to listOf("com.whatsapp.w4b"),
        "فيسبوك" to listOf("com.facebook.katana", "com.facebook.lite", "com.facebook.mlite"),
        "فيس بوك" to listOf("com.facebook.katana", "com.facebook.lite", "com.facebook.mlite"),
        "ماسنجر" to listOf("com.facebook.orca", "com.facebook.mlite"),
        "انستغرام" to listOf("com.instagram.android"),
        "انستقرام" to listOf("com.instagram.android"),
        "إنستغرام" to listOf("com.instagram.android"),
        "تيك توك" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "سناب شات" to listOf("com.snapchat.android"),
        "تويتر" to listOf("com.twitter.android", "com.x.android"),
        "تلجرام" to listOf("org.telegram.messenger", "org.telegram.plus"),
        "تليجرام" to listOf("org.telegram.messenger", "org.telegram.plus"),
        "يوتيوب" to listOf("com.google.android.youtube"),
        "خرائط" to listOf("com.google.android.apps.maps"),
        "خرائط جوجل" to listOf("com.google.android.apps.maps"),
        "جيميل" to listOf("com.google.android.gm"),
        "كروم" to listOf("com.android.chrome"),
        "كاميرا" to listOf(
            "com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera",
            "com.oplus.camera", "com.miui.camera", "com.huawei.camera",
        ),
        "الإعدادات" to listOf("com.android.settings"),
        "اعدادات" to listOf("com.android.settings"),
        "الاعدادات" to listOf("com.android.settings"),
        "المعرض" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery"),
        "الصور" to listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.miui.gallery"),
        "الملفات" to listOf("com.google.android.documentsui", "com.android.documentsui", "com.miui.fileexplorer"),
        "الساعة" to listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage", "com.miui.clock"),
        "التقويم" to listOf("com.google.android.calendar", "com.samsung.android.calendar", "com.android.calendar"),
        "الآلة الحاسبة" to listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator"),
        "الحاسبة" to listOf("com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator"),
        "جهات الاتصال" to listOf("com.google.android.contacts", "com.android.contacts", "com.samsung.android.contacts"),
        "الرسائل" to listOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging"),
        "الهاتف" to listOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer"),
        "المتجر" to listOf("com.android.vending"),
        "جوجل بلاي" to listOf("com.android.vending"),
        "سبوتيفاي" to listOf("com.spotify.music"),
        "نتفليكس" to listOf("com.netflix.mediaclient"),
        "لينكد ان" to listOf("com.linkedin.android"),
    ).mapKeys { (key, _) -> normalizeName(key) }

    private val suffixApp = Regex("\\s+(?:app|application)$")
    // Precompiled once: normalizeName runs for every installed app label on
    // every resolve, so compiling these per call was pure waste.
    private val arabicMarks = Regex("[\\u064B-\\u0652\\u0640]")
    private val punctuation = Regex("[\\p{Punct}،؛؟۔।。！]+")
    private val whitespace = Regex("\\s+")

    fun normalizeName(input: String): String {
        val lowered = input.trim().lowercase()
        val withoutMarks = lowered
            .replace(arabicMarks, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace('’', '\'')
            .replace('`', '\'')
        val noPunctuation = withoutMarks
            .replace(punctuation, " ")
        return Normalizer.normalize(noPunctuation, Normalizer.Form.NFC)
            .replace(whitespace, " ")
            .trim()
    }

    fun normalizeQuery(query: String): String = normalizeName(query)
        .replace(suffixApp, "")
        .removePrefix("the ")
        .removePrefix("my ")
        .trim()

    fun resolve(query: String, installed: List<LaunchableApp>): AppResolveResult {
        val normalized = normalizeQuery(query)
        if (normalized.isBlank()) return AppResolveResult.NotFound

        // Well-known names and package variants first.
        aliases[normalized]?.let { packages ->
            val match = packages.firstNotNullOfOrNull { pkg ->
                installed.firstOrNull { it.packageName == pkg }
            }
            if (match != null) return AppResolveResult.Found(match)
        }

        // Exact package name typed in.
        val rawQuery = query.trim()
        installed.firstOrNull { it.packageName.equals(rawQuery, ignoreCase = true) }?.let {
            return AppResolveResult.Found(it)
        }

        val withLabels = installed.map { app ->
            app to normalizeName(app.label).replace(suffixApp, "")
        }

        val exact = withLabels.filter { it.second == normalized }
        if (exact.size == 1) return AppResolveResult.Found(exact.first().first)
        if (exact.size > 1) {
            return AppResolveResult.Ambiguous(exact.map { it.first }.distinctBy { it.packageName })
        }

        val partial = withLabels.filter { (_, label) ->
            label.isNotEmpty() && (label.contains(normalized) || normalized.contains(label))
        }
        val starts = partial.filter { it.second.startsWith(normalized) }
        val candidates = if (starts.isNotEmpty()) starts else partial
        return when {
            candidates.size == 1 -> AppResolveResult.Found(candidates.first().first)
            candidates.size > 1 -> AppResolveResult.Ambiguous(candidates.map { it.first }.distinctBy { it.packageName })
            else -> AppResolveResult.NotFound
        }
    }
}
