package com.nexlauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Nex
import com.nexlauncher.data.DownloadState
import com.nexlauncher.data.Instance
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.launch

/**
 * First-run setup: the path from "installed the APK" to "the game starts".
 *
 * Every step calls the same backend the rest of the launcher uses, so nothing here is a mock:
 * the account is a real profile, Java and LWJGL are real Android runtime downloads unpacked and
 * validated, and Minecraft files come from Mojang with SHA-1 checks. Steps that already pass
 * show as done and are skipped.
 */
@Composable
fun SetupScreen(
    onOpenAccounts: () -> Unit,
    onOpenVersions: () -> Unit,
    onOpenInstance: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val bridge = remember { LaunchBridge(scope) }
    val account by Nex.accounts.active.collectAsState()
    val runtime by Nex.gameRuntime.status.collectAsState()
    val installingJvm by Nex.gameRuntime.installingJvm.collectAsState()
    val manifest by Nex.minecraft.manifest.collectAsState()
    val instances by Nex.instances.instances.collectAsState()
    val progress by Nex.minecraft.progress.collectAsState()
    val tasks by Nex.downloads.tasks.collectAsState()
    val settings by Nex.settings.settings.collectAsState()

    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { Nex.minecraft.refreshManifest() }
            runCatching { Nex.gameRuntime.refresh() }
            runCatching { Nex.refreshAll() }
        }
    }

    val releases = remember(manifest) {
        manifest?.versions?.filter { it.type == "release" }?.take(12)?.map { it.id } ?: emptyList()
    }
    val selectedVersion = chosen ?: releases.firstOrNull() ?: manifest?.latest?.release
    val installed = instances.filter { it.installed }
    val playable = installed.firstOrNull { it.id == settings.selectedInstanceId }
        ?: installed.maxByOrNull { it.lastPlayed }
        ?: installed.firstOrNull()

    val javaDone = runtime.jvmReady
    val lwjglDone = runtime.lwjglReady
    val gameDone = installed.isNotEmpty()
    val accountDone = account != null
    val doneCount = listOf(accountDone, javaDone, lwjglDone, gameDone).count { it }

    val runtimeTasks = tasks.filter { it.group.startsWith("runtime-") && !it.isTerminal }
    val activeRuntimeTask = runtimeTasks.firstOrNull { it.state == DownloadState.DOWNLOADING }
        ?: runtimeTasks.firstOrNull()

    fun provision(skipDownload: Boolean) {
        if (busy) return
        busy = true
        isError = false
        scope.launch {
            try {
                val detailMajor = selectedVersion?.let { version ->
                    runCatching { Nex.minecraft.fetchVersionDetail(version) }
                        .getOrNull()?.javaVersion?.majorVersion
                } ?: 21
                step = "Preparing Java $detailMajor"
                val java = Nex.gameRuntime.ensureJava(detailMajor) { text -> step = text }
                if (java.isFailure) {
                    message = java.exceptionOrNull()?.message ?: "Java download failed"
                    isError = true
                    return@launch
                }
                step = "Preparing LWJGL"
                val lwjgl = Nex.gameRuntime.ensureLwjgl { text -> step = text }
                if (lwjgl.isFailure) {
                    message = lwjgl.exceptionOrNull()?.message ?: "LWJGL download failed"
                    isError = true
                    return@launch
                }
                if (!skipDownload && installed.isEmpty()) {
                    val version = selectedVersion
                    if (version == null) {
                        message = "No Minecraft version list yet. Check the connection and retry."
                        isError = true
                        return@launch
                    }
                    step = "Creating an instance for Minecraft $version"
                    val instance = Nex.instances.create(name = version, mcVersion = version)
                    step = "Downloading Minecraft $version"
                    val result = Nex.minecraft.install(instance) { text -> step = text }
                    if (!result.success) {
                        message = result.message
                        isError = true
                        return@launch
                    }
                    Nex.instances.update(instance.copy(installed = true, status = "Ready"))
                    Nex.settings.update { it.copy(selectedInstanceId = instance.id) }
                }
                Nex.gameRuntime.refresh()
                Nex.instances.refreshInstalledFlags()
                step = null
                message = if (runtime.glueReady || Nex.gameRuntime.currentStatus().glueReady) {
                    "Setup complete. You can start Minecraft."
                } else {
                    "Game files and the Android runtime are ready. The GL bridge pack is still missing, " +
                        "so the window layer cannot start yet; see the note below."
                }
                isError = false
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "First run",
                title = "Setup",
                subtitle = "$doneCount of 4 steps ready. NexLauncher downloads every file it needs, " +
                    "so you never install Minecraft or Java yourself."
            )
        }

        item {
            NexCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.PlayArrow, NexColors.Violet, size = 42.dp)
                    Spacer(Modifier.width(11.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (busy) "Working…" else "Set everything up automatically",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            "Java, LWJGL and the newest release. Existing files are reused, not downloaded again.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (step != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(step!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (activeRuntimeTask != null) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { activeRuntimeTask.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        "${activeRuntimeTask.title}: ${Fmt.bytes(activeRuntimeTask.bytes)} / ${Fmt.bytes(activeRuntimeTask.total)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (installingJvm != null) {
                    Text(
                        "Unpacking the Android Java runtime…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                PrimaryAction(
                    text = if (busy) "Setting up…" else "Run automatic setup",
                    icon = Icons.Default.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    loading = busy,
                    onClick = { provision(skipDownload = false) }
                )
                if (message != null) {
                    Spacer(Modifier.height(10.dp))
                    InlineNotice(
                        message!!,
                        tint = if (isError) NexColors.Amber else NexColors.Blue,
                        icon = if (isError) Icons.Default.Info else Icons.Default.CheckCircle
                    )
                }
            }
        }

        // ------------------------------------------------------------ account
        item {
            SetupStep(
                number = 1,
                title = "Account",
                done = accountDone,
                detail = account?.let { "${it.username} is signed in" }
                    ?: "Sign in with Microsoft for online play, or make an offline profile for single-player."
            ) {
                PrimaryAction(
                    text = if (accountDone) "Manage accounts" else "Open accounts",
                    icon = Icons.Default.AccountCircle,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenAccounts
                )
            }
        }

        // ------------------------------------------------------------ java
        item {
            SetupStep(
                number = 2,
                title = "Android Java runtime",
                done = javaDone,
                detail = when {
                    javaDone && runtime.jvmProblems.isEmpty() ->
                        "Java ${runtime.jvmVersion} is installed and validated"
                    runtime.jvmProblems.isNotEmpty() ->
                        "Java files are present but not usable: ${runtime.jvmProblems.joinToString("; ")}"
                    else -> "No Java runtime yet. NexLauncher downloads an Android build and checks it."
                }
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.nexlauncher.data.GameRuntimeCatalog.jvmPackages.forEach { pkg ->
                        SelectPill(pkg.label, false) {
                            scope.launch {
                                busy = true
                                isError = false
                                val major = pkg.id.removePrefix("jre").toIntOrNull() ?: 21
                                val result = Nex.gameRuntime.ensureJava(major) { text -> step = text }
                                step = null
                                busy = false
                                message = result.fold(
                                    { "Java installed at ${it.absolutePath}" },
                                    { it.message ?: "Java install failed" }
                                )
                                isError = result.isFailure
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Minecraft 1.17 and newer need Java 17 or 21; older versions need Java 8. " +
                        "The setup button picks the right one for the version you download.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ------------------------------------------------------------ lwjgl
        item {
            SetupStep(
                number = 3,
                title = "LWJGL for Android",
                done = lwjglDone,
                detail = if (lwjglDone) {
                    "${runtime.lwjglJars} jars and ${runtime.lwjglNatives} native libraries"
                } else {
                    "The Android build of LWJGL, with arm64 native libraries."
                }
            ) {
                PrimaryAction(
                    text = if (lwjglDone) "Re-check" else "Download LWJGL",
                    icon = Icons.Default.Add,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val result = Nex.gameRuntime.ensureLwjgl { text -> step = text }
                            step = null
                            busy = false
                            message = result.fold(
                                { "LWJGL installed (${it} jars)" },
                                { it.message ?: "LWJGL install failed" }
                            )
                            isError = result.isFailure
                        }
                    }
                )
            }
        }

        // ------------------------------------------------------------ game files
        item {
            SetupStep(
                number = 4,
                title = "Minecraft files",
                done = gameDone,
                detail = if (gameDone) {
                    "${installed.size} version(s) installed. Only missing files are downloaded."
                } else {
                    "Pick a version. The client jar, libraries, natives and assets come from Mojang " +
                        "and are checked against their SHA-1."
                }
            ) {
                if (releases.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        releases.forEach { version ->
                            SelectPill(version, version == selectedVersion) { chosen = version }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (progress != null) {
                    ProgressBar(
                        progress = progress!!.fraction,
                        label = progress!!.step,
                        detail = "${(progress!!.fraction * 100).toInt()}%"
                    )
                    Spacer(Modifier.height(8.dp))
                }
                PrimaryAction(
                    text = when {
                        busy -> "Installing…"
                        selectedVersion != null -> "Install Minecraft $selectedVersion"
                        else -> "Open versions"
                    },
                    icon = Icons.Default.Add,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    loading = busy && progress != null,
                    onClick = {
                        val version = selectedVersion
                        if (version == null) {
                            onOpenVersions()
                        } else {
                            provision(skipDownload = false)
                        }
                    }
                )
            }
        }

        // ------------------------------------------------------------ play
        item {
            NexCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.PlayArrow, NexColors.Emerald, size = 42.dp)
                    Spacer(Modifier.width(11.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            playable?.let { "Play ${it.name}" } ?: "Play",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            playable?.let { "Minecraft ${it.mcVersion} · ${it.loader.label}" }
                                ?: "Install a version first",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryAction(
                    text = if (playable == null) "Install a version" else "Play",
                    icon = Icons.Default.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = playable != null && !busy,
                    onClick = {
                        playable?.let { bridge.start(it, account) } ?: onOpenVersions()
                    }
                )
                if (playable != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open the instance",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenInstance(playable.id) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    )
                }
            }
        }

        item {
            InlineNotice(
                "Rendering still needs a GLFW/EGL bridge pack, which cannot be redistributed here. " +
                    "Without it the Java runtime and all game files work, but Minecraft cannot open a window. " +
                    "Import a pack you have the right to use under Settings > Game runtime.",
                tint = NexColors.Amber,
                icon = Icons.Default.Info
            )
        }

        item {
            Text(
                "Files live in app-private storage. Nothing here is bundled with the APK: " +
                    "Minecraft, Java and LWJGL are downloaded from their official sources.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    LaunchDialogHost(bridge)
}

@Composable
private fun SetupStep(
    number: Int,
    title: String,
    done: Boolean,
    detail: String,
    content: @Composable () -> Unit
) {
    NexCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (done) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else Color.White.copy(alpha = 0.06f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Done",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text("$number", style = MaterialTheme.typography.labelLarge, color = NexColors.TextFaint)
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}
