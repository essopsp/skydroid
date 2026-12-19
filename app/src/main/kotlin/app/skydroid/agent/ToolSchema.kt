package app.skydroid.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

enum class Effect(val wire: String) {
    NONE("none"),
    PAY("pay"),
    DELETE("delete"),
    RUN("run"),
    SEND("send"),
    MOVE("move"),
    AGREE("agree");

    companion object {
        fun parse(value: String?): Effect? {
            val clean = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.wire == clean }
        }
    }
}

enum class ActionType(val wire: String) {
    TAP("tap"),
    LONG_PRESS("long_press"),
    SWIPE("swipe"),
    SCROLL("scroll"),
    TYPE("type"),
    PRESS("press"),
    OPEN_APP("open_app"),
    WAIT("wait"),
    LABEL("label");

    val isTap: Boolean get() = this == TAP || this == LONG_PRESS

    companion object {
        fun parse(value: String?): ActionType? {
            val clean = value?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_')
                ?: return null
            return when (clean) {
                "tap", "click", "touch", "double_tap", "double_click", "single_tap" -> TAP
                "long_press", "long_click", "longpress", "long_tap" -> LONG_PRESS
                "swipe", "drag", "fling" -> SWIPE
                "scroll", "scroll_view" -> SCROLL
                "type", "type_text", "input_text", "enter_text", "write_text" -> TYPE
                "press", "press_key", "key", "keyevent", "key_press" -> PRESS
                "open_app", "open", "launch", "launch_app", "start_app" -> OPEN_APP
                "wait", "sleep", "delay", "pause" -> WAIT
                "label", "mark", "annotate" -> LABEL
                else -> entries.firstOrNull { it.wire == clean }
            }
        }
    }
}

data class AgentStep(
    val action: ActionType,
    val effect: Effect = Effect.NONE,
    val id: Int? = null,
    val x: Float? = null,
    val y: Float? = null,
    val x2: Float? = null,
    val y2: Float? = null,
    val text: String? = null,
    val direction: String? = null,
    val amount: Int? = null,
    val seconds: Float? = null,
)

class ToolValidationException(message: String) : Exception(message)

/**
 * The single tool an AI may call. Mirrors SkyDroid's `desktop` tool: at most 8
 * ordered actions per batch, all validated before the first one runs.
 *
 * Argument parsing is deliberately forgiving about common model quirks
 * (missing `effect`, a single unwrapped step, quoted numbers, `click` instead
 * of `tap`, `dy` instead of `direction`/`amount`) while keeping the action
 * whitelist and bounds strict enough that nothing unexpected is sent.
 */
object AndroidTool {
    const val NAME = "android"
    const val MAX_STEPS = 8
    const val MAX_TEXT = 5000
    const val MAX_SCROLL = 3000

    val actions: List<String> = ActionType.entries.map { it.wire }
    val effects: List<String> = Effect.entries.map { it.wire }
    val pressKeys: List<String> = listOf("back", "home", "recents", "notifications", "quicksettings", "enter")

    private val pressAliases = mapOf(
        "back" to "back",
        "go back" to "back",
        "back button" to "back",
        "home" to "home",
        "go home" to "home",
        "home button" to "home",
        "recent" to "recents",
        "recents" to "recents",
        "recent apps" to "recents",
        "recent app" to "recents",
        "app switcher" to "recents",
        "recent apps button" to "recents",
        "notifications" to "notifications",
        "notification" to "notifications",
        "notification shade" to "notifications",
        "notification panel" to "notifications",
        "quick settings" to "quicksettings",
        "quicksettings" to "quicksettings",
        "quick settings panel" to "quicksettings",
        "enter" to "enter",
        "return" to "enter",
        "submit" to "enter",
    )

    fun functionJson(): JsonObject = buildJsonObject {
        put("name", NAME)
        put(
            "description",
            "Perform 1-$MAX_STEPS ordered actions on the Android phone, including waits. " +
                "Positions use 0 to 1000 on each axis, origin top left. Prefer the element id " +
                "from the screen map for tap, long_press and label; otherwise give x and y. " +
                "Inspect the new screen before the next batch.",
        )
        put("parameters", buildJsonObject {
            put("type", "object")
            put("required", buildJsonArray { add(JsonPrimitive("steps")) })
            put("properties", buildJsonObject {
                put("steps", buildJsonObject {
                    put("type", "array")
                    put("minItems", 1)
                    put("maxItems", MAX_STEPS)
                    put("items", buildJsonObject {
                        put("type", "object")
                        put("required", buildJsonArray { add(JsonPrimitive("action")) })
                        put("properties", buildJsonObject {
                            put("action", buildJsonObject {
                                put("type", "string")
                                put("enum", buildJsonArray { actions.forEach { add(JsonPrimitive(it)) } })
                            })
                            put("effect", buildJsonObject {
                                put("type", "string")
                                put("enum", buildJsonArray { effects.forEach { add(JsonPrimitive(it)) } })
                                put(
                                    "description",
                                    "What this step itself causes. pay: buys, books or orders. " +
                                        "delete: removes anything. send: sends, posts, publishes or shares. " +
                                        "move: moves or renames files. run: runs a command. " +
                                        "agree: accepts terms, installs or grants access. Otherwise none. " +
                                        "SkyDroid asks the person first.",
                                )
                            })
                            put("id", buildJsonObject {
                                put("type", "integer")
                                put("minimum", 0)
                                put("description", "Element number from the latest screen map.")
                            })
                            put("x", buildJsonObject {
                                put("type", "number")
                                put("minimum", 0)
                                put("maximum", 1000)
                            })
                            put("y", buildJsonObject {
                                put("type", "number")
                                put("minimum", 0)
                                put("maximum", 1000)
                            })
                            put("x2", buildJsonObject {
                                put("type", "number")
                                put("minimum", 0)
                                put("maximum", 1000)
                            })
                            put("y2", buildJsonObject {
                                put("type", "number")
                                put("minimum", 0)
                                put("maximum", 1000)
                            })
                            put("text", buildJsonObject {
                                put("type", "string")
                                put(
                                    "description",
                                    "Literal text to type, app name to open, key to press, or label to draw.",
                                )
                            })
                            put("direction", buildJsonObject {
                                put("type", "string")
                                put("enum", buildJsonArray {
                                    listOf("up", "down", "left", "right").forEach { add(JsonPrimitive(it)) }
                                })
                            })
                            put("amount", buildJsonObject {
                                put("type", "integer")
                                put("minimum", 1)
                                put("maximum", MAX_SCROLL)
                                put("description", "Scroll amount. Higher scrolls farther.")
                            })
                            put("seconds", buildJsonObject {
                                put("type", "number")
                                put("minimum", 0.1)
                                put("maximum", 5)
                                put("description", "Wait length in seconds (wait action only).")
                            })
                        })
                    })
                })
            })
        })
    }

    @Throws(ToolValidationException::class)
    fun validateArguments(argumentsJson: String): List<AgentStep> {
        val trimmed = argumentsJson.trim()
        if (trimmed.isEmpty()) throw ToolValidationException("Empty tool arguments.")
        val element = try {
            Json.parseToJsonElement(trimmed)
        } catch (_: Exception) {
            throw ToolValidationException("Tool arguments are not valid JSON.")
        }
        return when (element) {
            is JsonArray -> validateStepsArray(element)
            is JsonObject -> {
                val stepsElement = element["steps"] ?: element["actions"]
                when {
                    stepsElement == null && element["action"] != null -> {
                        // Some models send one step without the steps array wrapper.
                        validateStepsArray(JsonArray(listOf(element)))
                    }
                    stepsElement is JsonArray -> validateStepsArray(stepsElement)
                    stepsElement is JsonPrimitive && stepsElement.isString -> {
                        // Some gateways double-encode the arguments.
                        validateArguments(stepsElement.content)
                    }
                    else -> throw ToolValidationException("Expected a steps array of 1-$MAX_STEPS actions.")
                }
            }
            else -> throw ToolValidationException("Tool arguments must be a JSON object with steps.")
        }
    }

    @Throws(ToolValidationException::class)
    fun validateStepsArray(steps: JsonArray): List<AgentStep> {
        if (steps.isEmpty() || steps.size > MAX_STEPS) {
            throw ToolValidationException("Expected 1-$MAX_STEPS actions, got ${steps.size}.")
        }
        return steps.map { element ->
            val step = element as? JsonObject
                ?: throw ToolValidationException("Every step must be a JSON object.")
            parseStep(step)
        }
    }

    private fun parseStep(step: JsonObject): AgentStep {
        val actionRaw = step.string("action") ?: step.string("type")
            ?: throw ToolValidationException("A step is missing its action.")
        val action = ActionType.parse(actionRaw)
            ?: throw ToolValidationException("Unsupported action: ${actionRaw.take(30)}")
        val effect = Effect.parse(step.string("effect")) ?: Effect.NONE

        var idValue = step.int("id") ?: step.int("element_id") ?: step.int("index")
        if (idValue != null && idValue < 0) throw ToolValidationException("Invalid element number")

        val x = step.float("x")?.coerceIn(0f, 1000f)
        val y = step.float("y")?.coerceIn(0f, 1000f)
        val x2 = step.float("x2")?.coerceIn(0f, 1000f)
        val y2 = step.float("y2")?.coerceIn(0f, 1000f)
        val textRaw = step.string("text") ?: step.string("value") ?: step.string("app") ?: step.string("key")
        var direction = step.string("direction")?.trim()?.lowercase()
        var amount = step.int("amount")
        val dy = step.float("dy")
        var seconds = step.float("seconds")

        fun requirePoint(label: String) {
            if (idValue != null) return
            if (x == null || y == null) {
                throw ToolValidationException("$label needs an element id or x and y")
            }
        }

        fun nonEmptyText(limit: Int = MAX_TEXT): String {
            if (textRaw.isNullOrEmpty() || textRaw.length > limit) {
                throw ToolValidationException("Invalid text")
            }
            return textRaw
        }

        var normalizedText: String? = textRaw
        when (action) {
            ActionType.TAP, ActionType.LONG_PRESS -> requirePoint("Tap")
            ActionType.LABEL -> {
                requirePoint("Label")
                normalizedText = nonEmptyText(80)
            }
            ActionType.SWIPE -> {
                if (x == null || y == null || x2 == null || y2 == null) {
                    throw ToolValidationException("Swipe needs x, y, x2 and y2")
                }
                if (direction == null) direction = null
            }
            ActionType.SCROLL -> {
                if (direction == null && dy != null && dy != 0f) {
                    direction = if (dy > 0f) "down" else "up"
                }
                if (direction == null) direction = "down"
                if (direction !in listOf("up", "down", "left", "right")) {
                    throw ToolValidationException("Invalid scroll direction: ${direction.take(20)}")
                }
                if (amount == null && dy != null) amount = kotlin.math.abs(dy).toInt()
                amount = (amount ?: 600).coerceIn(1, MAX_SCROLL)
            }
            ActionType.TYPE -> {
                normalizedText = nonEmptyText(MAX_TEXT)
            }
            ActionType.PRESS -> {
                val keyRaw = textRaw?.trim()?.lowercase()?.replace('_', ' ')?.replace(Regex("\\s+"), " ")
                    ?: throw ToolValidationException("Press needs a key like back, home or enter")
                val key = pressAliases[keyRaw]
                    ?: pressAliases[keyRaw.replace(" ", "_")]
                    ?: throw ToolValidationException("Unsupported key: ${keyRaw.take(20)}")
                normalizedText = key
            }
            ActionType.OPEN_APP -> {
                val clean = nonEmptyText(200).trim()
                if (clean.isEmpty()) throw ToolValidationException("Invalid app name")
                normalizedText = clean
            }
            ActionType.WAIT -> {
                seconds = (seconds ?: 0.4f).coerceIn(0.1f, 5f)
            }
        }

        // Keep the compiler aware these are used only in normalized form.
        idValue = normalizedId(idValue)

        return AgentStep(
            action = action,
            effect = effect,
            id = idValue,
            x = x,
            y = y,
            x2 = x2,
            y2 = y2,
            text = normalizedText,
            direction = direction,
            amount = amount,
            seconds = seconds,
        )
    }

    private fun normalizedId(id: Int?): Int? = id

    private fun JsonObject.string(key: String): String? {
        val value = this[key] ?: return null
        val primitive = value as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        return if (primitive.isString) primitive.content else null
    }

    private fun JsonObject.int(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        if (primitive.isString) {
            return primitive.content.trim().toIntOrNull()
                ?: primitive.content.trim().toDoubleOrNull()?.toInt()
        }
        return primitive.intOrNull ?: primitive.doubleOrNull?.toInt()
    }

    private fun JsonObject.float(key: String): Float? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        if (primitive.isString) {
            return primitive.content.trim().toFloatOrNull()
                ?: primitive.content.trim().toDoubleOrNull()?.toFloat()
        }
        return primitive.doubleOrNull?.toFloat()
    }
}
