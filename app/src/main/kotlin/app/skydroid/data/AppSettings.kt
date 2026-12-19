package app.skydroid.data

enum class AskMode(val label: String, val description: String) {
    MATTERS(
        label = "Only when it matters",
        description = "Asks before sending, paying, deleting, moving, recording, installing or clicking something it can't read.",
    ),
    ALL(
        label = "Every tap and keystroke",
        description = "Asks before nearly every tap, swipe and typed word. Good for anything sensitive.",
    ),
    NEVER(
        label = "Never",
        description = "Doesn't ask first. Only choose this if you are watching and ready to press Stop.",
    ),
}

data class AppSettings(
    val providerId: String = "openai",
    val baseUrl: String = ProviderCatalog.preset("openai").baseUrl,
    val model: String = ProviderCatalog.preset("openai").defaultModel,
    val apiKey: String = "",
    val askMode: AskMode = AskMode.MATTERS,
    val instructions: String = "",
    val preferOnDeviceSpeech: Boolean = true,
    val listenOnOpen: Boolean = true,
    val languageTag: String = "",
    val floatingButton: Boolean = true,
) {
    val provider: ProviderPreset get() = ProviderCatalog.preset(providerId)

    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && model.isNotBlank() &&
            (!provider.requiresKey || apiKey.isNotBlank())
}
