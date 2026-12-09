package com.nexlauncher.core

import android.content.Context
import com.nexlauncher.data.AccountManager
import com.nexlauncher.data.ContentApi
import com.nexlauncher.data.ContentInstaller
import com.nexlauncher.data.DownloadManager
import com.nexlauncher.data.GameRuntimeManager
import com.nexlauncher.data.InstallerRepository
import com.nexlauncher.data.InstanceManager
import com.nexlauncher.data.JavaLauncher
import com.nexlauncher.data.JavaManager
import com.nexlauncher.data.LaunchPlanner
import com.nexlauncher.data.LoaderManager
import com.nexlauncher.data.MinecraftPaths
import com.nexlauncher.data.MinecraftRepository
import com.nexlauncher.data.ModManager
import com.nexlauncher.data.NewsRepository
import com.nexlauncher.data.RendererRegistry
import com.nexlauncher.data.SettingsStore
import com.nexlauncher.data.StorageManager
import com.nexlauncher.data.WardrobeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/** Application-wide service container. Initialised once from [com.nexlauncher.NexApp]. */
object Nex {

    lateinit var appContext: Context
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settings: SettingsStore
    lateinit var paths: MinecraftPaths
    lateinit var downloads: DownloadManager
    lateinit var minecraft: MinecraftRepository
    lateinit var instances: InstanceManager
    lateinit var accounts: AccountManager
    lateinit var java: JavaManager
    lateinit var loaders: LoaderManager
    lateinit var content: ContentApi
    lateinit var mods: ModManager
    lateinit var gameRuntime: GameRuntimeManager
    lateinit var installer: ContentInstaller
    lateinit var installerRepo: InstallerRepository
    lateinit var planner: LaunchPlanner
    lateinit var launcher: JavaLauncher
    lateinit var news: NewsRepository
    lateinit var renderers: RendererRegistry
    lateinit var storage: StorageManager
    lateinit var wardrobe: WardrobeStore

    private var initialized = false

    fun init(context: Context) {
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            val root = File(appContext.filesDir, "minecraft")
            paths = MinecraftPaths(root).also { it.prepare() }
            settings = SettingsStore(appContext)
            downloads = DownloadManager(appContext, scope).also { manager ->
                manager.settingsProvider = { settings.current() }
            }
            minecraft = MinecraftRepository(appContext, paths, downloads)
            instances = InstanceManager(appContext, paths)
            accounts = AccountManager(appContext)
            java = JavaManager(appContext)
            loaders = LoaderManager(minecraft, paths, downloads, java)
            content = ContentApi(settings)
            mods = ModManager(paths)
            installer = ContentInstaller(paths, downloads, instances, content, settings, minecraft, loaders)
            installerRepo = InstallerRepository(appContext, paths, content, downloads, instances, installer)
            gameRuntime = GameRuntimeManager(appContext, downloads, scope)
            planner = LaunchPlanner(paths, minecraft, settings, java, gameRuntime)
            launcher = JavaLauncher(paths, gameRuntime)
            news = NewsRepository(appContext)
            renderers = RendererRegistry(appContext, paths, gameRuntime)
            storage = StorageManager(appContext, paths, File(appContext.filesDir, "game_runtime"))
            wardrobe = WardrobeStore(appContext)

            downloads.addCompletionListener { task ->
                when (task.kind) {
                    "JAVA" -> scope.launch {
                        val zip = File(task.destPath)
                        if (zip.exists()) java.importZip(zip)
                    }
                    "MODPACK" -> {
                        // Modpacks are unpacked by ContentInstaller, which awaits the download.
                    }
                }
            }
            initialized = true
        }
    }

    /**
     * Rescans installed content off the main thread. Called from onResume, so doing this
     * synchronously used to stall the first frame of every screen.
     */
    fun refreshAll() {
        scope.launch {
            runCatching {
                instances.refreshInstalledFlags()
                java.refresh()
                gameRuntime.refresh()
                renderers.refresh()
            }
        }
    }
}
