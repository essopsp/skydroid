package app.skydroid

import app.skydroid.agent.AndroidTool
import app.skydroid.llm.LlmException
import app.skydroid.llm.LlmResponse
import app.skydroid.llm.LlmStreamAccumulator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SseAccumulatorTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun obj(text: String) = json.parseToJsonElement(text) as JsonObject

    private fun deltaToolChunk(
        id: String? = null,
        name: String? = null,
        arguments: String? = null,
        index: Int = 0,
    ): JsonObject = buildJsonObject {
        put("choices", buildJsonArray {
            add(buildJsonObject {
                put("delta", buildJsonObject {
                    put("tool_calls", buildJsonArray {
                        add(buildJsonObject {
                            put("index", index)
                            if (id != null) put("id", id)
                            if (id != null) put("type", "function")
                            put("function", buildJsonObject {
                                if (name != null) put("name", name)
                                if (arguments != null) put("arguments", arguments)
                            })
                        })
                    })
                })
            })
        })
    }

    @Test
    fun accumulatesStreamedText() {
        val acc = LlmStreamAccumulator()
        acc.feed(obj("""{"choices":[{"delta":{"role":"assistant"}}]}"""))
        acc.feed(obj("""{"choices":[{"delta":{"content":"Hel"}}]}"""))
        acc.feed(obj("""{"choices":[{"delta":{"content":"lo"}}]}"""))
        val result = acc.result("fallback")
        assertTrue(result is LlmResponse.Text)
        assertEquals("Hello", (result as LlmResponse.Text).content)
    }

    @Test
    fun accumulatesToolCallSplitAcrossChunks() {
        val acc = LlmStreamAccumulator()
        acc.feed(deltaToolChunk(id = "call_1", name = "android", arguments = """{"steps":[{"action":"tap","""))
        acc.feed(deltaToolChunk(arguments = """"effect":"none","id":1}]}"""))
        val result = acc.result("fallback")
        assertTrue(result is LlmResponse.ToolCall)
        val call = result as LlmResponse.ToolCall
        assertEquals("call_1", call.id)
        assertEquals(AndroidTool.NAME, call.name)
        assertEquals("""{"steps":[{"action":"tap","effect":"none","id":1}]}""", call.arguments)
        val steps = AndroidTool.validateArguments(call.arguments)
        assertEquals(1, steps.size)
    }

    @Test
    fun parsesFullNonStreamingMessage() {
        val acc = LlmStreamAccumulator()
        acc.feed(obj("""{"choices":[{"message":{"role":"assistant","content":"Done"}}]}"""))
        assertEquals(LlmResponse.Text("Done"), acc.result("fallback"))

        val toolAcc = LlmStreamAccumulator()
        toolAcc.feed(
            buildJsonObject {
                put("choices", buildJsonArray {
                    add(buildJsonObject {
                        put("message", buildJsonObject {
                            put("role", "assistant")
                            put("content", kotlinx.serialization.json.JsonNull)
                            put("tool_calls", buildJsonArray {
                                add(buildJsonObject {
                                    put("id", "abc")
                                    put("type", "function")
                                    put("function", buildJsonObject {
                                        put("name", "android")
                                        put("arguments", "{}")
                                    })
                                })
                            })
                        })
                    })
                })
            },
        )
        val call = toolAcc.result("fallback") as LlmResponse.ToolCall
        assertEquals("abc", call.id)
        assertEquals("android", call.name)
    }

    @Test
    fun generatesIdWhenProviderOmitsIt() {
        val acc = LlmStreamAccumulator()
        acc.feed(deltaToolChunk(name = "android", arguments = "{}"))
        val call = acc.result("generated-id") as LlmResponse.ToolCall
        assertEquals("generated-id", call.id)
    }

    @Test
    fun rejectsMultipleCallsEmptyAnswerAndProviderErrors() {
        val multiple = LlmStreamAccumulator()
        multiple.feed(
            buildJsonObject {
                put("choices", buildJsonArray {
                    add(buildJsonObject {
                        put("delta", buildJsonObject {
                            put("tool_calls", buildJsonArray {
                                add(buildJsonObject {
                                    put("index", 0)
                                    put("id", "a")
                                    put("function", buildJsonObject {
                                        put("name", "android")
                                        put("arguments", "{}")
                                    })
                                })
                                add(buildJsonObject {
                                    put("index", 1)
                                    put("id", "b")
                                    put("function", buildJsonObject {
                                        put("name", "android")
                                        put("arguments", "{}")
                                    })
                                })
                            })
                        })
                    })
                })
            },
        )
        assertThrows(LlmException::class.java) { multiple.result("x") }

        val empty = LlmStreamAccumulator()
        empty.feed(obj("""{"choices":[{"delta":{}}]}"""))
        assertThrows(LlmException::class.java) { empty.result("x") }

        val error = LlmStreamAccumulator()
        error.feed(obj("""{"error":{"message":"secret details that must not leak"}}"""))
        val thrown = assertThrows(LlmException::class.java) { error.result("x") }
        assertTrue(!thrown.message!!.contains("secret details"))
    }

    @Test
    fun keepsBackendToolNameForEngineCheck() {
        val acc = LlmStreamAccumulator()
        acc.feed(deltaToolChunk(id = "1", name = "desktop", arguments = "{}"))
        val call = acc.result("x") as LlmResponse.ToolCall
        assertEquals("desktop", call.name)
    }
}
