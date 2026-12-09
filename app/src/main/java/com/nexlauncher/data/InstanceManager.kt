package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Files2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Owns the list of game instances (vanilla versions and modpacks). */
class InstanceManager(
    private val context: Context,
    private val paths: MinecraftPaths
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val store = File(context.filesDir, "instances.json")
    private val _instances = MutableStateFlow<List<Instance>>(emptyList())
    val instances: StateFlow<List<Instance>> = _instances

    init {
        load()
        refreshInstalledFlags()
    }

    fun get(id: String): Instance? = _instances.value.firstOrNull { it.id == id }

    fun instanceForVersion(mcVersion: String): Instance? =
        _instances.value.firstOrNull { it.id == mcVersion }

    fun create(
        name: String,
        mcVersion: String,
        loader: LoaderType = LoaderType.VANILLA,
        loaderVersion: String? = null,
        ramMb: Int = 0,
        modpackSource: String? = null,
        modpackProjectId: String? = null,
        iconUrl: String? = null
    ): Instance {
        val existing = _instances.value.firstOrNull {
            it.name.equals(name, true) && it.mcVersion == mcVersion && it.loader == loader &&
                it.loaderVersion == loaderVersion
        }
        if (existing != null) return existing
        val base = Files2.safeName(name).ifBlank { mcVersion }
        val id = uniqueId(base)
        val instance = Instance(
            id = id,
            name = name,
            mcVersion = mcVersion,
            loader = loader,
            loaderVersion = loaderVersion,
            ramMb = ramMb,
            modpackSource = modpackSource,
            modpackProjectId = modpackProjectId,
            iconUrl = iconUrl,
            status = "Not installed"
        )
        Files2.ensureDir(paths.instanceDir(id))
        _instances.value = _instances.value + instance
        save()
        return instance
    }

    /**
     * Registers an installed Minecraft version as a playable vanilla instance
     * (used by the Versions screen after a successful install).
     */
    fun registerVersion(mcVersion: String, displayName: String? = null): Instance {
        val existing = _instances.value.firstOrNull { it.id == mcVersion }
        if (existing != null) {
            update(existing.copy(installed = true, status = "Ready"))
            return get(existing.id) ?: existing
        }
        val instance = Instance(
            id = mcVersion,
            name = displayName ?: mcVersion,
            mcVersion = mcVersion,
            installed = true,
            lastPlayed = 0,
            status = "Ready"
        )
        Files2.ensureDir(paths.instanceDir(mcVersion))
        Files2.ensureDir(paths.modsDir(mcVersion))
        _instances.value = _instances.value + instance
        save()
        return instance
    }

    fun update(instance: Instance) {
        _instances.value = _instances.value.map { if (it.id == instance.id) instance else it }
        save()
    }

    fun markPlayed(id: String) {
        _instances.value = _instances.value.map {
            if (it.id == id) it.copy(lastPlayed = System.currentTimeMillis()) else it
        }
        save()
    }

    fun delete(instance: Instance): Boolean {
        val dir = paths.instanceDir(instance.id)
        Files2.deleteRecursive(dir)
        _instances.value = _instances.value.filterNot { it.id == instance.id }
        save()
        return true
    }

    fun refreshInstalledFlags() {
        val updated = _instances.value.map { instance ->
            val jar = paths.versionJar(instance.mcVersion)
            val installed = jar.exists() && jar.length() > 1024
            instance.copy(
                installed = installed,
                status = when {
                    !installed -> "Not installed"
                    instance.status == "Not installed" -> "Ready"
                    else -> instance.status
                }
            )
        }
        if (updated != _instances.value) {
            _instances.value = updated
            save()
        }
    }

    fun installed(): List<Instance> = _instances.value.filter { it.installed }
    fun recentlyPlayed(limit: Int = 5): List<Instance> =
        _instances.value.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed }.take(limit)

    private fun uniqueId(base: String): String {
        var candidate = base
        var counter = 1
        while (_instances.value.any { it.id == candidate }) {
            candidate = "$base-${counter++}"
        }
        return candidate
    }

    private fun load() {
        try {
            if (store.exists()) {
                _instances.value = json.decodeFromString(ListSerializer(Instance.serializer()), store.readText())
            }
        } catch (t: Throwable) {
            _instances.value = emptyList()
        }
    }

    private fun save() {
        runCatching {
            store.writeText(json.encodeToString(ListSerializer(Instance.serializer()), _instances.value))
        }
    }

    companion object {
        fun newTempId(): String = UUID.randomUUID().toString().take(8)
    }
}
