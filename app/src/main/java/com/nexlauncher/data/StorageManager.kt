package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Files2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StorageArea(val label: String, val bytes: Long, val detail: String)

/**
 * Reports where the launcher keeps its files, and removes only throw-away data.
 *
 * Shared folders (`libraries`, `assets`) are counted once no matter how many versions or
 * instances use them, and no method here touches a version, a world, a mod or a runtime.
 */
class StorageManager(
    private val context: Context,
    private val paths: MinecraftPaths,
    private val runtimeRoot: File
) {

    suspend fun areas(): List<StorageArea> = withContext(Dispatchers.IO) {
        listOf(
            StorageArea("Game versions", size(paths.versions), "Client jars and version JSON"),
            StorageArea("Libraries", size(paths.libraries), "Shared by every version"),
            StorageArea("Assets", size(paths.assets), "Sounds, languages and textures"),
            StorageArea("Instances", size(paths.instances), "Worlds, mods, packs, logs"),
            StorageArea("Runtime", size(runtimeRoot), "Java and LWJGL"),
            StorageArea("Cache", size(context.cacheDir), "Temporary files, safe to clear")
        )
    }

    suspend fun instanceSizes(): List<Pair<String, Long>> = withContext(Dispatchers.IO) {
        paths.instances.listFiles()?.filter { it.isDirectory }
            ?.map { it.name to size(it) }
            ?.sortedByDescending { it.second }
            ?: emptyList()
    }

    /** Deletes cache and partial downloads. Returns the bytes removed. */
    suspend fun clearCaches(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        runCatching {
            context.cacheDir.listFiles()?.forEach { entry ->
                freed += size(entry)
                Files2.deleteRecursive(entry)
            }
            // Stale partial downloads left by an interrupted session.
            listOf(paths.root, paths.instances).forEach { root ->
                root.walkTopDown().filter { it.isFile && it.name.endsWith(".part") }.forEach { part ->
                    freed += part.length()
                    part.delete()
                }
            }
        }
        freed
    }

    fun totalInstalledBytes(): Long =
        size(paths.versions) + size(paths.libraries) + size(paths.assets) + size(paths.instances)

    private fun size(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { size(it) } ?: 0L
    }
}
