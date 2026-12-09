package com.nexlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Small HTTP layer built on OkHttp with shared JSON configuration. */
object Http {

    const val USER_AGENT = "NexLauncher/1.0.0 (Android) (github.com/nexlauncher)"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .build()

    private val formType = "application/x-www-form-urlencoded".toMediaType()
    private val jsonType = "application/json".toMediaType()

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(url).header("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> builder.header(k, v) }
            client.newCall(builder.get().build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw HttpException(response.code, "HTTP ${response.code} for $url ${body.take(220)}")
                }
                body
            }
        }

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
        json.parseToJsonElement(get(url, headers))

    suspend fun getOrNull(url: String, headers: Map<String, String> = emptyMap()): String? =
        try {
            get(url, headers)
        } catch (t: Throwable) {
            null
        }

    suspend fun postForm(url: String, fields: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val body = fields.entries.joinToString("&") { (k, v) ->
                "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
            }.toRequestBody(formType)
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).post(body).build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw HttpException(response.code, "HTTP ${response.code}: ${text.take(300)}")
                text
            }
        }

    suspend fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(jsonType))
            headers.forEach { (k, v) -> builder.header(k, v) }
            client.newCall(builder.build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw HttpException(response.code, "HTTP ${response.code}: ${text.take(300)}")
                text
            }
        }

}

fun JsonElement.str(key: String): String =
    runCatching { this.jsonObject[key]?.jsonPrimitive?.content }.getOrNull() ?: ""

fun JsonElement.strOrNull(key: String): String? =
    runCatching { this.jsonObject[key]?.jsonPrimitive?.content }.getOrNull()

fun JsonElement.long(key: String): Long =
    runCatching { this.jsonObject[key]?.jsonPrimitive?.content?.toLongOrNull() }.getOrNull() ?: 0L

fun JsonElement.int(key: String): Int =
    runCatching { this.jsonObject[key]?.jsonPrimitive?.content?.toIntOrNull() }.getOrNull() ?: 0

fun JsonElement.bool(key: String): Boolean =
    runCatching { this.jsonObject[key]?.jsonPrimitive?.content?.toBooleanStrictOrNull() }.getOrNull() ?: false

fun JsonElement.obj(key: String): JsonObject? =
    runCatching { this.jsonObject[key]?.jsonObject }.getOrNull()

fun JsonElement.arr(key: String): JsonArray =
    runCatching { this.jsonObject[key] as JsonArray }.getOrNull() ?: JsonArray(emptyList())

class HttpException(val code: Int, message: String) : IOException(message)
