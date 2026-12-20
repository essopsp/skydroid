package app.skydroid.llm

import app.skydroid.BuildConfig
import app.skydroid.agent.AndroidTool
import app.skydroid.data.AppSettings
import app.skydroid.data.ProviderCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * One client for every OpenAI-compatible Chat Completions service. Redirects
 * are refused so an API key is only ever sent to the server the user chose
 * (AI-3). Error messages are mapped from known causes and never include a raw
 * response body or the key.
 */
class OpenAiCompatClient(
    private val json: Json,
    baseClient: OkHttpClient = defaultClient(),
) {

    private val http: OkHttpClient = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .build()

    suspend fun complete(
        settings: AppSettings,
        messages: List<JsonObject>,
        includeTool: Boolean,
        onTextDelta: (String) -> Unit = {},
    ): LlmResponse {
        val providerName = settings.provider.name
        val payload = buildJsonObject {
            put("model", settings.model)
            put("stream", true)
            put("messages", JsonArray(messages))
            if (includeTool) {
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "function")
                        put("function", AndroidTool.functionJson())
                    })
                })
            }
        }
        val request = buildRequest(settings, "/chat/completions", payload.toString(), stream = true)
        val response = executeWithRetry(request, providerName)

        return try {
            withContext(Dispatchers.IO) {
                val accumulator = LlmStreamAccumulator()
                response.use { res ->
                    val body = res.body ?: throw LlmException("No response from $providerName.")
                    val contentType = res.header("Content-Type").orEmpty()
                    if (contentType.contains("text/event-stream")) {
                        val source = body.source()
                        // Throttle UI updates: copying the whole partial text
                        // and recomposing on every SSE chunk is O(n^2) and
                        // janks the UI. 100ms is plenty for a live preview.
                        var lastEmitMs = 0L
                        var lastEmitLength = 0
                        while (true) {
                            coroutineContext.ensureActive()
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") break
                            val obj = try {
                                json.parseToJsonElement(data) as? JsonObject
                            } catch (_: Exception) {
                                null
                            } ?: continue
                            accumulator.feed(obj)
                            val now = System.currentTimeMillis()
                            val length = accumulator.currentTextLength
                            if (length > lastEmitLength && now - lastEmitMs >= 100) {
                                lastEmitMs = now
                                lastEmitLength = length
                                val partial = accumulator.currentText
                                if (partial.isNotEmpty()) onTextDelta(partial)
                            }
                        }
                        // Never lose a short final delta just because the
                        // provider finished within the 100ms throttle window.
                        if (accumulator.currentTextLength > lastEmitLength) {
                            val partial = accumulator.currentText
                            if (partial.isNotEmpty()) onTextDelta(partial)
                        }
                    } else {
                        val text = body.string()
                        val obj = try {
                            json.parseToJsonElement(text) as? JsonObject
                        } catch (_: Exception) {
                            null
                        } ?: throw LlmException("Invalid response from $providerName.")
                        accumulator.feed(obj)
                    }
                }
                val fallbackId = "call_" + UUID.randomUUID().toString().replace("-", "").take(16)
                accumulator.result(fallbackId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LlmException) {
            throw e
        } catch (e: IOException) {
            throw LlmException(networkFailure(e, providerName))
        } catch (e: Exception) {
            throw LlmException("The response from $providerName ended early. Check your connection.")
        }
    }

    /** Checks a key or server with one tiny request that carries none of the user's data (AI-2). */
    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String,
        providerName: String,
    ): Result<Unit> {
        val payload = buildJsonObject {
            put("model", model)
            put("stream", false)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Reply with OK.")
                })
            })
            put("max_tokens", 8)
        }
        val settings = AppSettings(
            providerId = "",
            baseUrl = baseUrl,
            model = model,
            apiKey = apiKey,
        )
        val request = try {
            buildRequest(settings, "/chat/completions", payload.toString(), stream = false)
        } catch (e: Exception) {
            return Result.failure(LlmException("Enter a valid server address."))
        }
        val result = withTimeoutOrNull(30_000) {
            try {
                val response = http.newCall(request).await()
                response.use { res ->
                    if (!res.isSuccessful) {
                        val code = res.code
                        return@withTimeoutOrNull Result.failure(LlmException(httpFailure(code, providerName)))
                    }
                    val body = res.body?.string().orEmpty()
                    val obj = try {
                        json.parseToJsonElement(body) as? JsonObject
                    } catch (_: Exception) {
                        null
                    }
                    if (obj == null) {
                        Result.failure(LlmException("$providerName sent a response SkyDroid couldn't read."))
                    } else {
                        val accumulator = LlmStreamAccumulator()
                        try {
                            accumulator.feed(obj)
                            // Any readable text reply means the key, address and model worked.
                            accumulator.result("test")
                            Result.success(Unit)
                        } catch (e: LlmException) {
                            Result.failure(LlmException("$providerName answered, but not with a usable reply. Check the model name."))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Result.failure(LlmException(networkFailure(e, providerName)))
            }
        }
        return result ?: Result.failure(LlmException("$providerName timed out. Check the address and try again."))
    }

    /**
     * Sends one request, retrying only transient HTTP failures (rate limits,
     * 5xx) and pre-connect refusals with short backoff. Auth and bad-request
     * errors are never retried, and a cancelled call stops immediately.
     */
    private suspend fun executeWithRetry(request: Request, providerName: String): Response {
        var attempt = 0
        while (true) {
            val response = try {
                http.newCall(request).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (attempt < MAX_RETRIES && isTransient(e)) {
                    attempt++
                    delay(RETRY_BASE_MS * (1L shl (attempt - 1)))
                    continue
                }
                throw LlmException(networkFailure(e, providerName))
            }
            if (response.isSuccessful) return response
            val code = response.code
            response.close()
            if (attempt < MAX_RETRIES && (code == 429 || code in 500..599)) {
                attempt++
                delay(RETRY_BASE_MS * (1L shl (attempt - 1)))
                continue
            }
            throw LlmException(httpFailure(code, providerName))
        }
    }

    private fun isTransient(error: IOException): Boolean =
        // A connect refusal happens before the request reaches the provider.
        // Do not retry read timeouts: the provider may have already processed
        // and billed the completion even if its response was delayed.
        error is ConnectException

    private fun buildRequest(settings: AppSettings, path: String, body: String, stream: Boolean): Request {
        val base = ProviderCatalog.normalizeUrl(settings.baseUrl)
        val url = base + path
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .header("User-Agent", "SkyDroid-Android/" + BuildConfig.VERSION_NAME)
        val key = settings.apiKey.trim()
        if (key.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        return builder.build()
    }

    private fun httpFailure(code: Int, provider: String): String = when (code) {
        401, 403 -> "Check your $provider API key."
        402 -> "$provider needs more credits."
        429 -> "$provider rate limit reached. Try again shortly."
        400, 404, 405, 422 ->
            "$provider returned $code. Check the model name and that it supports pictures and tools."
        in 500..599 -> "$provider is temporarily unavailable. Try again shortly."
        else -> "$provider returned $code."
    }

    private fun networkFailure(error: IOException, provider: String): String = when (error) {
        is SocketTimeoutException -> "$provider timed out. Try again."
        is UnknownHostException -> "Could not resolve $provider. Check your network and DNS."
        is ConnectException -> "The $provider connection was refused. Check your network, server address or proxy settings."
        is SSLException -> "Could not verify the $provider server certificate. Check your device clock or contact your network administrator."
        else -> "Could not reach $provider. Check your network and server address."
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            try {
                cancel()
            } catch (_: Exception) {
            }
        }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_RETRIES = 2
        private const val RETRY_BASE_MS = 700L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
