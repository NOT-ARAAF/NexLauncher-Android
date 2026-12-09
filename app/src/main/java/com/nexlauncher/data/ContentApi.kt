package com.nexlauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

/**
 * Unified client for the official Modrinth and CurseForge APIs.
 *
 * Modrinth requires no key. CurseForge requires a free API key issued by
 * console.curseforge.com; without one the source reports exactly that instead of
 * showing invented content.
 */
class ContentApi(private val settings: SettingsStore) {

    private val json = Http.json

    fun hasCurseForgeKey(): Boolean = settings.current().curseForgeApiKey.isNotBlank()

    suspend fun search(
        source: String,
        projectType: String,
        query: String,
        gameVersion: String?,
        loader: String?,
        sort: String = "popular",
        offset: Int = 0,
        limit: Int = 20
    ): Result<List<ContentProject>> = withContext(Dispatchers.IO) {
        runCatching {
            if (source == SOURCE_CURSEFORGE) {
                searchCurseForge(projectType, query, gameVersion, loader, sort, offset, limit)
            } else {
                searchModrinth(projectType, query, gameVersion, loader, sort, offset, limit)
            }
        }
    }

    suspend fun project(source: String, id: String): Result<ContentProject> = withContext(Dispatchers.IO) {
        runCatching {
            if (source == SOURCE_CURSEFORGE) curseForgeProject(id) else modrinthProject(id)
        }
    }

    suspend fun versions(
        source: String,
        projectId: String,
        gameVersion: String? = null,
        loader: String? = null
    ): Result<List<ContentVersion>> = withContext(Dispatchers.IO) {
        runCatching {
            if (source == SOURCE_CURSEFORGE) {
                curseForgeFiles(projectId, gameVersion, loader)
            } else {
                modrinthVersions(projectId, gameVersion, loader)
            }
        }
    }

    /** Latest compatible version for the given instance constraints. */
    suspend fun pickVersion(
        source: String,
        projectId: String,
        gameVersion: String,
        loader: String?
    ): ContentVersion? {
        val list = versions(source, projectId, gameVersion, loader).getOrNull() ?: return null
        return list.firstOrNull { v ->
            (gameVersion.isBlank() || v.gameVersions.isEmpty() || v.gameVersions.contains(gameVersion)) &&
                (loader.isNullOrBlank() || v.loaders.isEmpty() || v.loaders.any { it.equals(loader, true) })
        } ?: list.firstOrNull()
    }

    /** Resolves required dependencies (one level deep per call, recursive up to [depth]). */
    suspend fun resolveRequiredDependencies(
        source: String,
        projectId: String,
        gameVersion: String,
        loader: String?,
        depth: Int = 2,
        visited: MutableSet<String> = mutableSetOf()
    ): List<ContentVersion> {
        if (depth <= 0) return emptyList()
        val out = mutableListOf<ContentVersion>()
        val versions = versions(source, projectId, gameVersion, loader).getOrNull().orEmpty()
        val chosen = versions.firstOrNull() ?: return emptyList()
        for (dependency in chosen.dependencies) {
            if (dependency.type != "required") continue
            if (dependency.projectId.isBlank()) continue
            val depProjectId = dependency.projectId
            if (!visited.add(depProjectId)) continue
            val depVersion = dependency.versionId?.let { vid ->
                versions(source, depProjectId, gameVersion, loader).getOrNull()
                    ?.firstOrNull { it.id == vid }
            } ?: pickVersion(source, depProjectId, gameVersion, loader)
            if (depVersion != null) {
                out.add(depVersion)
                out.addAll(
                    resolveRequiredDependencies(
                        source, depProjectId, gameVersion, loader, depth - 1, visited
                    )
                )
            }
        }
        return out.distinctBy { it.id }
    }

    // ------------------------------------------------------------- Modrinth

    private suspend fun searchModrinth(
        projectType: String,
        query: String,
        gameVersion: String?,
        loader: String?,
        sort: String,
        offset: Int,
        limit: Int
    ): List<ContentProject> {
        val facets = mutableListOf<String>()
        facets.add("[\"project_type:${modrinthType(projectType)}\"]")
        if (!gameVersion.isNullOrBlank()) facets.add("[\"versions:$gameVersion\"]")
        if (!loader.isNullOrBlank() && supportsLoaders(projectType)) facets.add("[\"categories:$loader\"]")
        val index = when (sort) {
            "popular" -> "downloads"
            "trending" -> "follows"
            "updated" -> "updated"
            "newest" -> "newest"
            else -> "relevance"
        }
        val facetString = "[" + facets.joinToString(",") + "]"
        val url = buildString {
            append("https://api.modrinth.com/v2/search?")
            append("query=").append(enc(query))
            append("&limit=").append(limit)
            append("&offset=").append(offset)
            append("&index=").append(index)
            append("&facets=").append(enc(facetString))
        }
        val body = Http.get(url)
        val root = json.parseToJsonElement(body).jsonObject
        val hits = root["hits"]?.jsonArray ?: JsonArray(emptyList())
        return hits.mapNotNull { hit ->
            runCatching {
                val obj = hit.jsonObject
                ContentProject(
                    source = SOURCE_MODRINTH,
                    id = obj["project_id"]?.jsonPrimitive?.content ?: return@runCatching null,
                    slug = obj["slug"]?.jsonPrimitive?.content ?: "",
                    title = obj["title"]?.jsonPrimitive?.content ?: "Unknown",
                    description = obj["description"]?.jsonPrimitive?.content ?: "",
                    author = obj["author"]?.jsonPrimitive?.content ?: "",
                    iconUrl = obj["icon_url"]?.jsonPrimitive?.content,
                    downloads = obj["downloads"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    followers = obj["follows"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    categories = obj["display_categories"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    } ?: emptyList(),
                    versions = obj["versions"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    } ?: emptyList(),
                    loaders = obj["categories"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    }?.filter { it in LOADERS } ?: emptyList(),
                    updated = FmtIso(obj["date_modified"]?.jsonPrimitive?.content ?: ""),
                    projectType = projectType
                )
            }.getOrNull()
        }
    }

    private suspend fun modrinthProject(id: String): ContentProject {
        val element = Http.getJson("https://api.modrinth.com/v2/project/$id")
        val obj = element.jsonObject
        return ContentProject(
            source = SOURCE_MODRINTH,
            id = obj["id"]?.jsonPrimitive?.content ?: id,
            slug = obj["slug"]?.jsonPrimitive?.content ?: "",
            title = obj["title"]?.jsonPrimitive?.content ?: "Unknown project",
            description = obj["description"]?.jsonPrimitive?.content ?: "",
            author = "",
            iconUrl = obj["icon_url"]?.jsonPrimitive?.content,
            downloads = obj["downloads"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
            followers = obj["followers"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
            categories = obj["categories"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList(),
            versions = obj["game_versions"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList(),
            loaders = obj["loaders"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList(),
            updated = FmtIso(obj["updated"]?.jsonPrimitive?.content ?: ""),
            projectType = obj["project_type"]?.jsonPrimitive?.content ?: "mod",
            gallery = obj["gallery"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonObject["url"]?.jsonPrimitive?.content }.getOrNull()
            } ?: emptyList(),
            body = obj["body"]?.jsonPrimitive?.content ?: "",
            license = obj["license"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: "",
            issuesUrl = obj["issues_url"]?.jsonPrimitive?.content
        )
    }

    private suspend fun modrinthVersions(
        projectId: String,
        gameVersion: String?,
        loader: String?
    ): List<ContentVersion> {
        val params = mutableListOf<String>()
        if (!gameVersion.isNullOrBlank()) params.add("game_versions=" + enc("[\"$gameVersion\"]"))
        if (!loader.isNullOrBlank()) params.add("loaders=" + enc("[\"$loader\"]"))
        val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        val body = Http.get("https://api.modrinth.com/v2/project/$projectId/version$query")
        return json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            runCatching { modrinthVersion(element, projectId) }.getOrNull()
        }
    }

    private fun modrinthVersion(element: kotlinx.serialization.json.JsonElement, projectId: String): ContentVersion? {
        val obj = element.jsonObject
        val files = obj["files"]?.jsonArray ?: return null
        val primary = files.firstOrNull {
            runCatching { it.jsonObject["primary"]?.jsonPrimitive?.content?.toBoolean() }.getOrNull() == true
        } ?: files.firstOrNull() ?: return null
        val fileObj = primary.jsonObject
        val url = fileObj["url"]?.jsonPrimitive?.content ?: return null
        return ContentVersion(
            source = SOURCE_MODRINTH,
            projectId = obj["project_id"]?.jsonPrimitive?.content ?: projectId,
            id = obj["id"]?.jsonPrimitive?.content ?: "",
            name = obj["name"]?.jsonPrimitive?.content ?: "",
            versionNumber = obj["version_number"]?.jsonPrimitive?.content ?: "",
            gameVersions = obj["game_versions"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList(),
            loaders = obj["loaders"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList(),
            downloadUrl = url,
            fileName = fileObj["filename"]?.jsonPrimitive?.content ?: "download.jar",
            fileSize = fileObj["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
            sha1 = fileObj["hashes"]?.jsonObject?.get("sha1")?.jsonPrimitive?.content,
            changelog = obj["changelog"]?.jsonPrimitive?.content ?: "",
            dependencies = obj["dependencies"]?.jsonArray?.mapNotNull { dep ->
                runCatching {
                    val d = dep.jsonObject
                    ContentDependency(
                        projectId = d["project_id"]?.jsonPrimitive?.content ?: "",
                        versionId = d["version_id"]?.jsonPrimitive?.content,
                        type = d["dependency_type"]?.jsonPrimitive?.content ?: "required"
                    )
                }.getOrNull()
            } ?: emptyList(),
            featured = obj["featured"]?.jsonPrimitive?.content?.toBoolean() ?: false,
            published = FmtIso(obj["date_published"]?.jsonPrimitive?.content ?: "")
        )
    }

    // ------------------------------------------------------------ CurseForge

    private fun curseForgeHeaders(): Map<String, String> {
        val key = settings.current().curseForgeApiKey
        if (key.isBlank()) {
            throw IllegalStateException(
                "CurseForge needs a free API key. Create one at console.curseforge.com and paste it in " +
                    "Settings > Integrations. Modrinth works without a key."
            )
        }
        return mapOf("x-api-key" to key, "Accept" to "application/json")
    }

    private suspend fun searchCurseForge(
        projectType: String,
        query: String,
        gameVersion: String?,
        loader: String?,
        sort: String,
        offset: Int,
        limit: Int
    ): List<ContentProject> {
        val headers = curseForgeHeaders()
        val classId = when (projectType) {
            "resourcepack" -> 12
            "shader" -> 6552
            "modpack" -> 4471
            else -> 6
        }
        val sortField = when (sort) {
            "updated", "newest" -> 3
            "trending" -> 2
            else -> 2
        }
        val url = buildString {
            append("https://api.curseforge.com/v1/mods/search?gameId=432")
            append("&classId=").append(classId)
            append("&searchFilter=").append(enc(query))
            append("&sortField=").append(sortField)
            append("&sortOrder=desc")
            append("&index=").append(offset)
            append("&pageSize=").append(limit.coerceAtMost(50))
            if (!gameVersion.isNullOrBlank()) append("&gameVersion=").append(enc(gameVersion))
            if (!loader.isNullOrBlank()) append("&modLoaderType=").append(curseForgeLoader(loader))
        }
        val body = Http.get(url, headers)
        val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
        return data.mapNotNull { element ->
            runCatching { curseForgeProjectFromElement(element, projectType) }.getOrNull()
        }
    }

    private suspend fun curseForgeProject(id: String): ContentProject {
        val headers = curseForgeHeaders()
        val body = Http.get("https://api.curseforge.com/v1/mods/$id", headers)
        val element = json.parseToJsonElement(body).jsonObject["data"]
            ?: throw IllegalStateException("CurseForge project $id not found")
        val project = curseForgeProjectFromElement(element, "mod")
        val description = runCatching {
            val descBody = Http.get("https://api.curseforge.com/v1/mods/$id/description", headers)
            json.parseToJsonElement(descBody).jsonObject["data"]?.jsonPrimitive?.content ?: ""
        }.getOrDefault("")
        return project.copy(body = description)
    }

    private fun curseForgeProjectFromElement(
        element: kotlinx.serialization.json.JsonElement,
        projectType: String
    ): ContentProject {
        val obj = element.jsonObject
        val authors = obj["authors"]?.jsonArray?.mapNotNull {
            runCatching { it.jsonObject["name"]?.jsonPrimitive?.content }.getOrNull()
        }.orEmpty()
        return ContentProject(
            source = SOURCE_CURSEFORGE,
            id = obj["id"]?.jsonPrimitive?.content ?: "",
            slug = obj["slug"]?.jsonPrimitive?.content ?: "",
            title = obj["name"]?.jsonPrimitive?.content ?: "Unknown",
            description = obj["summary"]?.jsonPrimitive?.content ?: "",
            author = authors.joinToString(", "),
            iconUrl = obj["logo"]?.jsonObject?.get("thumbnailUrl")?.jsonPrimitive?.content,
            downloads = obj["downloadCount"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
            categories = obj["categories"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonObject["name"]?.jsonPrimitive?.content }.getOrNull()
            } ?: emptyList(),
            updated = (obj["dateModified"]?.jsonPrimitive?.content ?: "").let { FmtIso(it) },
            projectType = projectType
        )
    }

    private suspend fun curseForgeFiles(
        projectId: String,
        gameVersion: String?,
        loader: String?
    ): List<ContentVersion> {
        val headers = curseForgeHeaders()
        val url = buildString {
            append("https://api.curseforge.com/v1/mods/$projectId/files?pageSize=50")
            if (!gameVersion.isNullOrBlank()) append("&gameVersion=").append(enc(gameVersion))
            if (!loader.isNullOrBlank()) append("&modLoaderType=").append(curseForgeLoader(loader))
        }
        val body = Http.get(url, headers)
        val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
        return data.mapNotNull { element ->
            runCatching {
                val obj = element.jsonObject
                val fileId = obj["id"]?.jsonPrimitive?.content ?: return@runCatching null
                val downloadUrl = obj["downloadUrl"]?.jsonPrimitive?.content
                    ?: resolveCurseForgeDownload(projectId, fileId, headers)
                    ?: return@runCatching null
                ContentVersion(
                    source = SOURCE_CURSEFORGE,
                    projectId = projectId,
                    id = fileId,
                    name = obj["displayName"]?.jsonPrimitive?.content ?: "",
                    versionNumber = obj["displayName"]?.jsonPrimitive?.content ?: "",
                    gameVersions = obj["gameVersions"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    }?.filter { it.matches(Regex("^\\d.*")) } ?: emptyList(),
                    loaders = obj["gameVersions"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.content }.getOrNull()
                    }?.filter { it.lowercase() in LOADERS } ?: emptyList(),
                    downloadUrl = downloadUrl,
                    fileName = obj["fileName"]?.jsonPrimitive?.content ?: "download.jar",
                    fileSize = obj["fileLength"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0,
                    sha1 = obj["hashes"]?.jsonArray?.firstOrNull {
                        runCatching {
                            it.jsonObject["algo"]?.jsonPrimitive?.content == "sha1"
                        }.getOrNull() == true
                    }?.jsonObject?.get("value")?.jsonPrimitive?.content,
                    changelog = "",
                    dependencies = emptyList()
                )
            }.getOrNull()
        }
    }

    private suspend fun resolveCurseForgeDownload(
        modId: String,
        fileId: String,
        headers: Map<String, String>
    ): String? = runCatching {
        val body = Http.get("https://api.curseforge.com/v1/mods/$modId/files/$fileId/download-url", headers)
        json.parseToJsonElement(body).jsonObject["data"]?.jsonPrimitive?.content
    }.getOrNull()

    // ------------------------------------------------------------- helpers

    private fun modrinthType(projectType: String): String = when (projectType) {
        "resourcepack" -> "resourcepack"
        "shader" -> "shader"
        "modpack" -> "modpack"
        else -> "mod"
    }

    private fun supportsLoaders(projectType: String) = projectType == "mod" || projectType == "modpack"

    private fun curseForgeLoader(loader: String): Int = when (loader.lowercase()) {
        "forge" -> 1
        "fabric" -> 4
        "quilt" -> 5
        "neoforge" -> 6
        else -> 0
    }

    fun loaderLabelFor(type: LoaderType): String = when (type) {
        LoaderType.FABRIC -> "fabric"
        LoaderType.QUILT -> "quilt"
        LoaderType.FORGE -> "forge"
        LoaderType.NEOFORGE -> "neoforge"
        LoaderType.VANILLA -> "vanilla"
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun FmtIso(iso: String): Long = com.nexlauncher.core.Fmt.isoToMillis(iso)

    companion object {
        const val SOURCE_MODRINTH = "modrinth"
        const val SOURCE_CURSEFORGE = "curseforge"
        val LOADERS = setOf("fabric", "quilt", "forge", "neoforge")
    }
}
