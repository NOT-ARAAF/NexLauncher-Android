package com.nexlauncher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Official launcher news and Java patch notes from launchercontent.mojang.com. */
class NewsRepository(private val context: Context) {

    private val cache = File(context.filesDir, "news_cache.json")

    private val _news = MutableStateFlow<List<NewsItem>>(emptyList())
    val news: StateFlow<List<NewsItem>> = _news

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    suspend fun refresh(): List<NewsItem> = withContext(Dispatchers.IO) {
        try {
            val items = fetchJavaNotes().ifEmpty { fetchNews() }
            if (items.isNotEmpty()) {
                _news.value = items
                _error.value = null
                runCatching {
                    cache.writeText(Http.json.encodeToString(NewsItemListSerializer, items))
                }
            }
            items
        } catch (t: Throwable) {
            if (_news.value.isEmpty()) {
                runCatching {
                    if (cache.exists()) {
                        _news.value = Http.json.decodeFromString(NewsItemListSerializer, cache.readText())
                    }
                }
                _error.value = "Could not refresh news: ${t.message?.take(140)}"
            }
            _news.value
        }
    }

    private suspend fun fetchJavaNotes(): List<NewsItem> {
        val body = Http.get("https://launchercontent.mojang.com/v2/javaPatchNotes.json")
        val entries = Http.json.parseToJsonElement(body).jsonObject["entries"]?.jsonArray
            ?: JsonArray(emptyList())
        return entries.mapNotNull { element ->
            runCatching {
                val obj = element.jsonObject
                val image = obj["image"]?.jsonObject?.get("url")?.jsonPrimitive?.content
                val rawBody = obj["shortText"]?.jsonPrimitive?.content
                    ?: obj["body"]?.jsonPrimitive?.content ?: ""
                NewsItem(
                    title = obj["title"]?.jsonPrimitive?.content ?: "Minecraft news",
                    tag = obj["version"]?.jsonPrimitive?.content ?: "release",
                    category = obj["type"]?.jsonPrimitive?.content ?: "Java Edition",
                    date = obj["date"]?.jsonPrimitive?.content ?: "",
                    text = stripMarkup(rawBody).take(420),
                    readMoreLink = "https://www.minecraft.net/en-us/article/minecraft-java-edition",
                    imageUrl = image?.let {
                        if (it.startsWith("http")) it else "https://launchercontent.mojang.com$it"
                    }
                )
            }.getOrNull()
        }.take(12)
    }

    private suspend fun fetchNews(): List<NewsItem> {
        val body = Http.get("https://launchercontent.mojang.com/v2/news.json")
        val entries = Http.json.parseToJsonElement(body).jsonObject["entries"]?.jsonArray
            ?: JsonArray(emptyList())
        return entries.mapNotNull { element ->
            runCatching {
                val obj = element.jsonObject
                val image = obj["image"]?.jsonObject?.get("url")?.jsonPrimitive?.content
                NewsItem(
                    title = obj["title"]?.jsonPrimitive?.content ?: "Minecraft news",
                    tag = obj["tag"]?.jsonPrimitive?.content ?: "news",
                    category = obj["category"]?.jsonPrimitive?.content ?: "",
                    date = obj["date"]?.jsonPrimitive?.content ?: "",
                    text = stripMarkup(obj["text"]?.jsonPrimitive?.content ?: "").take(420),
                    readMoreLink = obj["readMoreLink"]?.jsonPrimitive?.content,
                    imageUrl = image?.let {
                        if (it.startsWith("http")) it else "https://launchercontent.mojang.com$it"
                    }
                )
            }.getOrNull()
        }.take(12)
    }

    private fun stripMarkup(text: String): String = text
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&")
        .replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    companion object {
        private val NewsItemListSerializer = kotlinx.serialization.builtins.ListSerializer(NewsItem.serializer())
    }
}
