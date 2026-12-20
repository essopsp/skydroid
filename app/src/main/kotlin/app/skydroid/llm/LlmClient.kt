package app.skydroid.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.util.TreeMap

sealed interface LlmResponse {
    data class Text(val content: String) : LlmResponse
    data class ToolCall(val id: String, val name: String, val arguments: String) : LlmResponse
}

class LlmException(override val message: String) : Exception(message)

/**
 * Accumulates OpenAI-compatible Chat Completions chunks (streamed SSE deltas or
 * one full JSON response) into a single text answer or one tool call.
 * Pure Kotlin so it can be unit tested on the JVM.
 */
class LlmStreamAccumulator {

    private data class PartialCall(
        var id: String? = null,
        var name: String? = null,
        val arguments: StringBuilder = StringBuilder(),
    )

    private val content = StringBuilder()
    private val calls = TreeMap<Int, PartialCall>()
    private var providerError: Boolean = false

    val currentText: String get() = content.toString()

    /** Length without copying the accumulated text (for throttled UI updates). */
    val currentTextLength: Int get() = content.length

    /** Feed one parsed JSON object. Throws [LlmException] on malformed data. */
    fun feed(json: JsonObject) {
        val error = json["error"]
        if (error != null && error !is JsonNull) {
            providerError = true
            return
        }
        val choices = json["choices"] as? JsonArray ?: return
        val first = choices.firstOrNull() as? JsonObject ?: return
        val source = (first["delta"] as? JsonObject) ?: (first["message"] as? JsonObject) ?: return

        val contentPrimitive = source["content"] as? JsonPrimitive
        if (contentPrimitive != null && contentPrimitive !is JsonNull && contentPrimitive.isString) {
            content.append(contentPrimitive.content)
        }

        val toolCalls = source["tool_calls"] as? JsonArray ?: return
        toolCalls.forEachIndexed { fallbackIndex, element ->
            val obj = element as? JsonObject ?: return@forEachIndexed
            val index = (obj["index"] as? JsonPrimitive)?.intOrNull ?: fallbackIndex
            val call = calls.getOrPut(index) { PartialCall() }
            val id = (obj["id"] as? JsonPrimitive)
                ?.takeIf { it !is JsonNull && it.isString && it.content.isNotBlank() }
                ?.content
            if (id != null) call.id = id
            val function = obj["function"] as? JsonObject ?: return@forEachIndexed
            val name = (function["name"] as? JsonPrimitive)
                ?.takeIf { it !is JsonNull && it.isString && it.content.isNotBlank() }
                ?.content
            if (name != null) call.name = name
            val arguments = (function["arguments"] as? JsonPrimitive)
                ?.takeIf { it !is JsonNull && it.isString }
                ?.content
            if (arguments != null) call.arguments.append(arguments)
        }
    }

    fun result(fallbackId: String): LlmResponse {
        if (providerError) {
            throw LlmException("The AI service returned an error. Check your model and settings.")
        }
        if (calls.isNotEmpty()) {
            if (calls.size != 1) throw LlmException("Unsupported tool request.")
            val call = calls.values.first()
            val name = call.name ?: throw LlmException("Unsupported tool request.")
            val id = call.id?.takeIf { it.isNotBlank() } ?: fallbackId
            return LlmResponse.ToolCall(id = id, name = name, arguments = call.arguments.toString())
        }
        val text = content.toString().trim()
        if (text.isEmpty()) throw LlmException("No answer from this model.")
        return LlmResponse.Text(text)
    }
}
