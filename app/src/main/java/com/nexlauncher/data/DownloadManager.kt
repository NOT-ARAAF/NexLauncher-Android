package com.nexlauncher.data

import android.content.Context
import com.nexlauncher.core.Fmt
import com.nexlauncher.core.Files2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Persistent, resumable download queue. Downloads are written to `<dest>.part` first,
 * verified against SHA-1 when a hash is known, then atomically moved into place.
 */
class DownloadManager(private val context: Context, private val scope: CoroutineScope) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stateFile = File(context.filesDir, "downloads.json")
    private val jobs = ConcurrentHashMap<String, Job>()
    private val calls = ConcurrentHashMap<String, Call>()
    private val listeners = CopyOnWriteArrayList<(DownloadTask) -> Unit>()
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    var settingsProvider: () -> LauncherSettings = { LauncherSettings() }
    private var lastSave = 0L
    private val pumpLock = Any()

    init {
        load()
    }

    fun addCompletionListener(listener: (DownloadTask) -> Unit) {
        listeners.add(listener)
    }

    fun task(id: String): DownloadTask? = _tasks.value.firstOrNull { it.id == id }

    /** Adds tasks, skipping duplicates (same destination already queued/complete). */
    fun enqueue(newTasks: List<DownloadTask>): List<String> {
        val added = mutableListOf<String>()
        synchronized(pumpLock) {
            val current = _tasks.value.toMutableList()
            for (candidate in newTasks) {
                // Only in-flight duplicates are skipped: completed history must not block a
                // re-install/repair, which re-verifies the file on disk instead.
                val duplicate = current.firstOrNull {
                    it.destPath == candidate.destPath && !it.isTerminal
                }
                if (duplicate != null) continue
                current.add(candidate)
                added.add(candidate.id)
            }
            if (added.isNotEmpty()) {
                _tasks.value = current
                save(force = true)
            }
        }
        added.forEach { pump() }
        return added
    }

    fun enqueueSingle(
        title: String,
        url: String,
        dest: File,
        kind: String,
        subtitle: String = "",
        sha1: String? = null,
        size: Long = 0,
        iconUrl: String? = null,
        group: String = "",
        instanceId: String? = null,
        projectType: String = "",
        verifyOnly: Boolean = false
    ): String {
        val task = DownloadTask(
            id = UUID.randomUUID().toString(),
            title = title,
            url = url,
            destPath = dest.absolutePath,
            kind = kind,
            subtitle = subtitle,
            sha1 = sha1,
            expectedSize = size,
            iconUrl = iconUrl,
            group = group,
            instanceId = instanceId,
            projectType = projectType,
            verifyOnly = verifyOnly
        )
        enqueue(listOf(task))
        return task.id
    }

    fun pause(id: String) {
        val t = task(id) ?: return
        if (t.isTerminal) return
        update(id) { it.copy(state = DownloadState.PAUSED, speed = 0) }
        calls[id]?.cancel()
        jobs[id]?.cancel()
        jobs.remove(id)
        save(force = true)
    }

    fun resume(id: String) {
        val t = task(id) ?: return
        if (t.state != DownloadState.PAUSED && t.state != DownloadState.FAILED && t.state != DownloadState.CANCELLED) return
        update(id) { it.copy(state = DownloadState.QUEUED, speed = 0, error = null) }
        save(force = true)
        pump()
    }

    fun cancel(id: String) {
        val t = task(id) ?: return
        calls[id]?.cancel()
        jobs[id]?.cancel()
        jobs.remove(id)
        File(t.destPath + ".part").delete()
        update(id) { it.copy(state = DownloadState.CANCELLED, speed = 0, bytes = 0) }
        save(force = true)
        pump()
    }

    fun retry(id: String) {
        val t = task(id) ?: return
        if (t.state != DownloadState.FAILED && t.state != DownloadState.CANCELLED) return
        File(t.destPath + ".part").delete()
        update(id) {
            it.copy(state = DownloadState.QUEUED, bytes = 0, speed = 0, error = null, total = 0)
        }
        save(force = true)
        pump()
    }

    fun retryAllFailed() {
        _tasks.value.filter { it.state == DownloadState.FAILED || it.state == DownloadState.CANCELLED }
            .forEach { retry(it.id) }
    }

    fun pauseAll() {
        _tasks.value.filter { it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED }
            .forEach { pause(it.id) }
    }

    fun resumeAll() {
        _tasks.value.filter { it.state == DownloadState.PAUSED }.forEach { resume(it.id) }
    }

    fun removeFromHistory(id: String) {
        val t = task(id) ?: return
        if (!t.isTerminal) return
        _tasks.value = _tasks.value.filterNot { it.id == id }
        save(force = true)
    }

    fun clearCompleted() {
        _tasks.value = _tasks.value.filterNot { it.state == DownloadState.COMPLETED }
        save(force = true)
    }

    fun clearFinished() {
        _tasks.value = _tasks.value.filterNot { it.isTerminal }
        save(force = true)
    }

    /**
     * Suspends until every task in [group] reaches a terminal state.
     * Returns true only if all of them completed successfully.
     */
    suspend fun awaitGroup(group: String, timeoutMs: Long = 45 * 60_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val groupTasks = _tasks.value.filter { it.group == group }
            if (groupTasks.isNotEmpty() && groupTasks.all { it.isTerminal }) {
                return groupTasks.all { it.state == DownloadState.COMPLETED }
            }
            if (groupTasks.any { it.state == DownloadState.FAILED }) {
                // Give the remaining tasks a brief chance to finish before reporting the failure.
                delay(750)
                if (_tasks.value.filter { it.group == group }.all { it.isTerminal }) {
                    return _tasks.value.filter { it.group == group }.all { it.state == DownloadState.COMPLETED }
                }
            }
            delay(200)
        }
        return false
    }

    fun groupFailedReason(group: String): String? =
        _tasks.value.firstOrNull { it.group == group && it.state == DownloadState.FAILED }
            ?.error ?: _tasks.value.firstOrNull { it.group == group && it.state == DownloadState.CANCELLED }
            ?.let { "Cancelled: ${it.title}" }

    fun activeCount(): Int = _tasks.value.count { it.state == DownloadState.DOWNLOADING || it.state == DownloadState.QUEUED }

    fun activeSummary(): String {
        val active = _tasks.value.filter { it.state == DownloadState.DOWNLOADING }
        if (active.isEmpty()) return ""
        val totalSpeed = active.sumOf { it.speed }
        val remaining = active.sumOf { (it.total - it.bytes).coerceAtLeast(0) }
        val eta = if (totalSpeed > 0) remaining / totalSpeed else 0
        return "${active.size} downloading - ${Fmt.speed(totalSpeed)} - ${Fmt.eta(eta)} left"
    }

    // ---------------------------------------------------------------- internals

    private fun pump() {
        synchronized(pumpLock) {
            val limit = settingsProvider().maxConcurrentDownloads.coerceIn(1, 6)
            val running = _tasks.value.count { it.state == DownloadState.DOWNLOADING }
            var slots = limit - running
            if (slots <= 0) return
            for (t in _tasks.value) {
                if (slots <= 0) break
                if (t.state != DownloadState.QUEUED) continue
                if (jobs[t.id]?.isActive == true) continue
                setState(t.id, DownloadState.DOWNLOADING)
                jobs[t.id] = startWorker(t.id)
                slots--
            }
        }
    }

    private fun startWorker(id: String): Job = scope.launch(Dispatchers.IO) {
        val snapshot = task(id) ?: return@launch
        val dest = File(snapshot.destPath)
        val part = File(snapshot.destPath + ".part")
        try {
            dest.parentFile?.mkdirs()

            // Already present and valid? No network needed. This makes installs idempotent
            // and lets "Repair" re-verify every file.
            if (dest.exists() && dest.length() > 0) {
                val valid = when {
                    !snapshot.sha1.isNullOrBlank() -> Files2.sha1Matches(dest, snapshot.sha1)
                    snapshot.expectedSize > 0 -> dest.length() == snapshot.expectedSize
                    else -> true
                }
                if (valid) {
                    update(id) { it.copy(bytes = dest.length(), total = dest.length()) }
                    complete(snapshot, dest)
                    return@launch
                }
                if (snapshot.verifyOnly) dest.delete()
            }

            var existing = if (part.exists()) part.length() else 0L
            if (existing > 0 && !snapshot.sha1.isNullOrBlank() && snapshot.expectedSize == 0L) {
                // Unknown remainder; keep the partial bytes and rely on Content-Range.
            }

            val requestBuilder = Request.Builder().url(snapshot.url).header("User-Agent", Http.USER_AGENT)
            if (existing > 0) requestBuilder.header("Range", "bytes=$existing-")
            val call = Http.client.newCall(requestBuilder.build())
            calls[id] = call
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 416 && expectedMatchesPartial(part, snapshot)) {
                        complete(snapshot, dest, part)
                        return@launch
                    }
                    throw IOException("Server returned HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Empty response body")
                val contentLength = body.contentLength()
                var append = existing > 0 && response.code == 206
                if (!append) existing = 0L
                val total = if (contentLength > 0) existing + contentLength else snapshot.expectedSize
                update(id) { it.copy(total = total, bytes = existing) }

                if (!append) part.delete()
                val mode = if (append) "rwd" else "rw"
                RandomAccessFile(part, mode).use { raf ->
                    if (append) raf.seek(existing) else raf.setLength(0)
                    val buffer = ByteArray(64 * 1024)
                    var written = existing
                    var windowBytes = 0L
                    var windowStart = System.currentTimeMillis()
                    body.byteStream().use { input ->
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            raf.write(buffer, 0, read)
                            written += read
                            windowBytes += read
                            val now = System.currentTimeMillis()
                            if (now - windowStart >= 400) {
                                val elapsed = (now - windowStart).coerceAtLeast(1)
                                val speed = (windowBytes * 1000L) / elapsed
                                update(id) {
                                    it.copy(bytes = written, speed = speed, state = DownloadState.DOWNLOADING)
                                }
                                windowBytes = 0
                                windowStart = now
                            }
                        }
                    }
                    update(id) { it.copy(bytes = written) }
                }
            }

            // Verify then publish.
            update(id) { it.copy(state = DownloadState.VERIFYING, speed = 0) }
            val expected = snapshot.sha1
            if (!expected.isNullOrBlank() && !Files2.sha1Matches(part, expected)) {
                throw IOException("SHA-1 verification failed (file corrupted or changed upstream)")
            }
            if (snapshot.expectedSize > 0 && part.length() != snapshot.expectedSize && snapshot.sha1.isNullOrBlank()) {
                throw IOException("Size mismatch: expected ${snapshot.expectedSize} bytes, got ${part.length()}")
            }
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            complete(snapshot, dest, null)
        } catch (t: Throwable) {
            val current = task(id)
            if (current != null && (current.state == DownloadState.PAUSED || current.state == DownloadState.CANCELLED)) {
                return@launch
            }
            if (t is CancellationException && current?.state == DownloadState.PAUSED) return@launch
            val message = when (t) {
                is IOException -> t.message ?: "Network error"
                else -> t.message ?: t.javaClass.simpleName
            }
            update(id) { it.copy(state = DownloadState.FAILED, speed = 0, error = message) }
        } finally {
            calls.remove(id)
            jobs.remove(id)
            if (task(id)?.state == DownloadState.DOWNLOADING) {
                update(id) { it.copy(state = DownloadState.QUEUED) }
            }
            save(force = true)
            pump()
        }
    }

    private fun expectedMatchesPartial(part: File, task: DownloadTask): Boolean {
        if (!part.exists()) return false
        val expectedSize = task.expectedSize
        if (expectedSize > 0 && part.length() == expectedSize) return true
        return !task.sha1.isNullOrBlank() && Files2.sha1Matches(part, task.sha1)
    }

    private fun complete(task: DownloadTask, dest: File, moveFrom: File? = null) {
        if (moveFrom != null && moveFrom.exists()) {
            if (dest.exists()) dest.delete()
            moveFrom.renameTo(dest)
        }
        update(task.id) {
            it.copy(
                state = DownloadState.COMPLETED,
                bytes = dest.length(),
                total = dest.length(),
                speed = 0,
                error = null,
                completedAt = System.currentTimeMillis()
            )
        }
        save(force = true)
        val finished = task.copy(
            state = DownloadState.COMPLETED,
            bytes = dest.length(),
            total = dest.length(),
            completedAt = System.currentTimeMillis()
        )
        listeners.forEach { listener ->
            try {
                listener(finished)
            } catch (t: Throwable) {
                // A listener failure must never break the queue.
            }
        }
    }

    private fun setState(id: String, state: DownloadState) = update(id) {
        it.copy(state = state, error = if (state == DownloadState.DOWNLOADING) null else it.error)
    }

    private fun update(id: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == id) transform(it) else it }
    }

    private fun save(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 3_000) return
        lastSave = now
        try {
            val payload = json.encodeToString(ListSerializer(DownloadTask.serializer()), _tasks.value)
            stateFile.writeText(payload)
        } catch (t: Throwable) {
            // Persistence is best-effort.
        }
    }

    private fun load() {
        try {
            if (!stateFile.exists()) return
            val parsed = json.decodeFromString(ListSerializer(DownloadTask.serializer()), stateFile.readText())
            _tasks.value = parsed.map { task ->
                if (task.state == DownloadState.DOWNLOADING || task.state == DownloadState.VERIFYING) {
                    val part = File(task.destPath + ".part")
                    task.copy(
                        state = if (part.exists()) DownloadState.PAUSED else DownloadState.QUEUED,
                        bytes = if (part.exists()) part.length() else 0,
                        speed = 0
                    )
                } else task
            }
        } catch (t: Throwable) {
            _tasks.value = emptyList()
        }
    }
}
