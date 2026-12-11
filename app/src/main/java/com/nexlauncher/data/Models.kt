package com.nexlauncher.data

import kotlinx.serialization.Serializable

enum class LoaderType(val label: String, val id: String) {
    VANILLA("Vanilla", "vanilla"),
    FABRIC("Fabric", "fabric"),
    QUILT("Quilt", "quilt"),
    FORGE("Forge", "forge"),
    NEOFORGE("NeoForge", "neoforge");

    companion object {
        fun fromId(id: String): LoaderType =
            entries.firstOrNull { it.id.equals(id, true) || it.name.equals(id, true) } ?: VANILLA
    }
}

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val mcVersion: String,
    val loader: LoaderType = LoaderType.VANILLA,
    val loaderVersion: String? = null,
    val ramMb: Int = 0,
    val created: Long = System.currentTimeMillis(),
    val lastPlayed: Long = 0L,
    val installed: Boolean = false,
    val modpackSource: String? = null,
    val modpackProjectId: String? = null,
    val iconUrl: String? = null,
    val playtimeMinutes: Long = 0L,
    val status: String = "Not installed"
)

@Serializable
data class ContentDependency(
    val projectId: String,
    val versionId: String? = null,
    val type: String = "required"
)

@Serializable
data class ContentProject(
    val source: String,
    val id: String,
    val slug: String = "",
    val title: String,
    val description: String = "",
    val author: String = "",
    val iconUrl: String? = null,
    val downloads: Long = 0,
    val followers: Long = 0,
    val categories: List<String> = emptyList(),
    val versions: List<String> = emptyList(),
    val loaders: List<String> = emptyList(),
    val updated: Long = 0,
    val projectType: String = "mod",
    val gallery: List<String> = emptyList(),
    val body: String = "",
    val license: String = "",
    val issuesUrl: String? = null
)

@Serializable
data class ContentVersion(
    val source: String,
    val projectId: String,
    val id: String,
    val name: String,
    val versionNumber: String = "",
    val gameVersions: List<String> = emptyList(),
    val loaders: List<String> = emptyList(),
    val downloadUrl: String,
    val fileName: String,
    val fileSize: Long = 0,
    val sha1: String? = null,
    val changelog: String = "",
    val dependencies: List<ContentDependency> = emptyList(),
    val featured: Boolean = false,
    val published: Long = 0
)

@Serializable
enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, VERIFYING, COMPLETED, FAILED, CANCELLED }

@Serializable
data class DownloadTask(
    val id: String,
    val title: String,
    val url: String,
    val destPath: String,
    val kind: String,
    val subtitle: String = "",
    val sha1: String? = null,
    val expectedSize: Long = 0,
    val iconUrl: String? = null,
    val group: String = "",
    val instanceId: String? = null,
    val projectType: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val state: DownloadState = DownloadState.QUEUED,
    val bytes: Long = 0,
    val total: Long = 0,
    val speed: Long = 0,
    val error: String? = null,
    val completedAt: Long = 0,
    val verifyOnly: Boolean = false
) {
    val progress: Float
        get() = when {
            state == DownloadState.COMPLETED -> 1f
            total <= 0L -> 0f
            else -> (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    val isTerminal: Boolean
        get() = state == DownloadState.COMPLETED || state == DownloadState.FAILED ||
            state == DownloadState.CANCELLED
}

@Serializable
data class VersionManifest(val latest: LatestVersions, val versions: List<VersionSummary>)

@Serializable
data class LatestVersions(val release: String = "", val snapshot: String = "")

@Serializable
data class VersionSummary(
    val id: String,
    val type: String,
    val url: String,
    val time: String = "",
    val releaseTime: String = ""
)

@Serializable
data class NewsItem(
    val title: String,
    val tag: String = "news",
    val category: String = "",
    val date: String = "",
    val text: String = "",
    val readMoreLink: String? = null,
    val imageUrl: String? = null
)

@Serializable
data class Account(
    val id: String,
    val username: String,
    val uuid: String,
    val type: String,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAt: Long = 0,
    val skinUrl: String? = null,
    val xuid: String? = null
) {
    val isMicrosoft: Boolean get() = type == "msa"
    val isExpired: Boolean get() = isMicrosoft && expiresAt > 0 && System.currentTimeMillis() > expiresAt - 60_000
}

@Serializable
data class JavaRuntime(
    val id: String,
    val name: String,
    val path: String,
    val version: Int = 0,
    val arch: String = "unknown",
    val vendor: String = "unknown",
    val source: String = "imported",
    val usable: Boolean = true,
    val problem: String? = null
) {
    val label: String
        get() = if (version > 0) "Java $version" else name
}

@Serializable
data class LauncherSettings(
    val accentColor: Long = 0xFF8A7CFF,
    val backgroundStyle: String = "poster",
    val backgroundPoster: String = "aurora",
    val darkTheme: Boolean = true,
    val themeMode: String = "dark",
    val uiScale: Float = 1.0f,
    val ramMb: Int = 2048,
    val renderDistance: Int = 8,
    val simulationDistance: Int = 5,
    val maxFps: Int = 60,
    val resolutionScale: Float = 1.0f,
    val vsync: Boolean = false,
    val fullscreen: Boolean = true,
    val graphicsPreset: String = "balanced",
    val rendererId: String = "auto",
    val javaRuntimeId: String = "auto",
    val jvmArgs: String = "",
    val mouseSensitivity: Float = 1.0f,
    val fov: Int = 70,
    val guiScale: Int = 0,
    val masterVolume: Int = 100,
    val musicVolume: Int = 100,
    val particles: String = "all",
    val touchControls: Boolean = true,
    val virtualMouse: Boolean = true,
    val controllerSupport: Boolean = true,
    val curseForgeApiKey: String = "",
    val performanceMode: Boolean = true,
    val showSnapshots: Boolean = true,
    val language: String = "en_us",
    val autoInstallDependencies: Boolean = true,
    val maxConcurrentDownloads: Int = 4,
    val selectedInstanceId: String = ""
)

@Serializable
data class ModEntry(
    val fileName: String,
    val path: String,
    val name: String,
    val modId: String = "",
    val version: String = "",
    val loader: String = "unknown",
    val enabled: Boolean = true,
    val size: Long = 0,
    val description: String = "",
    val mcVersions: List<String> = emptyList(),
    val dependencies: List<String> = emptyList(),
    val issues: List<String> = emptyList()
)

@Serializable
data class InstalledFile(
    val name: String,
    val path: String,
    val size: Long,
    val enabled: Boolean = true
)

@Serializable
data class RuntimeUnavailable(val id: String, val name: String, val reason: String)

@Serializable
data class RendererInfo(
    val id: String,
    val name: String,
    val description: String,
    val available: Boolean,
    val detail: String,
    val libraries: List<String> = emptyList()
)
