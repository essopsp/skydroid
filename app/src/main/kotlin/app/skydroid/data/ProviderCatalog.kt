package app.skydroid.data

/**
 * Supported AI services. All of them speak the OpenAI Chat Completions API
 * (Google exposes an OpenAI-compatible endpoint), so one client handles every
 * provider and the user can also point SkyDroid at their own server.
 */
data class ProviderPreset(
    val id: String,
    val name: String,
    val baseUrl: String,
    val requiresKey: Boolean,
    val keyPatterns: List<Regex>,
    val defaultModel: String,
    val models: List<String>,
    val note: String = "",
)

object ProviderCatalog {

    val presets: List<ProviderPreset> = listOf(
        ProviderPreset(
            id = "openai",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            requiresKey = true,
            keyPatterns = listOf(Regex("^sk-(?:proj|svcacct|admin)-"), Regex("^sk-[A-Za-z0-9]{20,}$")),
            defaultModel = "gpt-4o-mini",
            models = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1"),
            note = "Your voice text and screen pictures go to OpenAI.",
        ),
        ProviderPreset(
            id = "google",
            name = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
            requiresKey = true,
            keyPatterns = listOf(Regex("^(?:AIza|AQ\\.)")),
            defaultModel = "gemini-2.5-flash",
            models = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
            note = "Your voice text and screen pictures go to Google.",
        ),
        ProviderPreset(
            id = "openrouter",
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            requiresKey = true,
            keyPatterns = listOf(Regex("^sk-or-")),
            defaultModel = "openai/gpt-4o-mini",
            models = listOf(
                "openai/gpt-4o-mini",
                "google/gemini-2.5-flash",
                "anthropic/claude-3.5-haiku",
            ),
            note = "Your voice text and screen pictures go to OpenRouter and the model's company.",
        ),
        ProviderPreset(
            id = "deepseek",
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            requiresKey = true,
            keyPatterns = emptyList(),
            defaultModel = "deepseek-chat",
            models = listOf("deepseek-chat", "deepseek-reasoner"),
            note = "DeepSeek models currently read text only, so screen pictures may not work.",
        ),
        ProviderPreset(
            id = "ollama",
            name = "Ollama (home network)",
            baseUrl = "http://192.168.1.10:11434/v1",
            requiresKey = false,
            keyPatterns = emptyList(),
            defaultModel = "qwen2.5vl:7b",
            models = listOf("qwen2.5vl:7b", "qwen2.5vl:3b", "llama3.2-vision"),
            note = "Runs on a computer in your home. Edit the address to match that computer. Plain http is only for your home network.",
        ),
        ProviderPreset(
            id = "custom",
            name = "Your own server",
            baseUrl = "http://192.168.1.10:8080/v1",
            requiresKey = false,
            keyPatterns = emptyList(),
            defaultModel = "",
            models = emptyList(),
            note = "Any server that speaks the OpenAI Chat Completions API (LM Studio, vLLM, MonstarX Studio, a gateway). Use https outside your home network.",
        ),
    )

    private val presetById: Map<String, ProviderPreset> = presets.associateBy { it.id }

    fun preset(id: String): ProviderPreset =
        presetById[id] ?: presets.first()

    /**
     * Recognizes whose key this is, locally. A key is only ever sent to the
     * service it belongs to.
     */
    fun recognizeKey(key: String): List<ProviderPreset> {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return emptyList()
        val matched = presets.filter { preset ->
            preset.keyPatterns.any { it.containsMatchIn(trimmed) }
        }
        // "sk-..." without a distinctive prefix could be OpenAI or DeepSeek.
        if (matched.isEmpty() && trimmed.startsWith("sk-") && trimmed.length > 8) {
            return presets.filter { it.id == "openai" || it.id == "deepseek" }
        }
        return matched.distinctBy { it.id }
    }

    fun normalizeUrl(url: String): String = url.trim().trimEnd('/')

    /**
     * AI-8: servers on the internet need https. This phone and the home
     * network may use http. Returns a user-facing problem, or null if OK.
     */
    fun urlProblem(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return "Enter the server address."
        val uri = try {
            java.net.URI(trimmed)
        } catch (_: Exception) {
            return "Enter a full address, like https://api.openai.com/v1"
        }
        val scheme = uri.scheme?.lowercase() ?: return "Enter a full address starting with https://"
        val host = uri.host?.lowercase() ?: return "Enter a full address with a host name."
        if (scheme != "https" && scheme != "http") return "The server address must start with https://"
        if (scheme == "http" && !isLocalHost(host)) {
            return "Use https:// for servers on the internet. Plain http is only for this phone or your home network."
        }
        return null
    }

    private fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2") return true
        if (host.endsWith(".local") || !host.contains('.')) return true
        if (host.startsWith("10.") || host.startsWith("192.168.")) return true
        val parts = host.split(".")
        if (parts.size == 4 && parts[0] == "172") {
            val second = parts[1].toIntOrNull()
            if (second != null && second in 16..31) return true
        }
        return false
    }
}
