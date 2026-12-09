package com.nexlauncher.data

import android.os.ParcelFileDescriptor
import java.io.FileDescriptor
import java.io.FileInputStream

/**
 * JNI bridge to `libnexlauncher_jni.so` (source in `app/src/main/cpp/nex_jni.c`).
 *
 * It loads an Android `libjvm.so` from the downloaded runtime pack, creates a JVM
 * **in-process** (Android blocks executing binaries from app storage, so a subprocess JVM
 * is not viable) and can invoke a Java main class. Standard output/error of the JVM are
 * redirected into a pipe that Kotlin reads, which is how game logs reach the UI.
 */
object NativeBridge {

    private var loadError: String? = null

    val isAvailable: Boolean
    val version: String
    val loadFailure: String?
        get() = loadError

    init {
        val result = runCatching {
            System.loadLibrary("nexlauncher_jni")
            bridgeVersion()
        }
        isAvailable = result.isSuccess
        version = result.getOrDefault("unavailable")
        loadError = result.exceptionOrNull()?.message
    }

    // ---------------------------------------------------------------- native API

    /** e.g. "nex-jni 1.0 (aarch64, 64-bit)". */
    external fun bridgeVersion(): String

    /**
     * Loads `lib/server/libjvm.so` from [javaHome] and creates a JVM.
     * @return 0 on success, non-zero JNI error code otherwise (see [lastError]).
     */
    external fun createVm(
        javaHome: String,
        classpath: String,
        jvmArgs: Array<String>,
        workingDir: String,
        tmpDir: String
    ): Int

    /** Invokes `public static void main(String[])` on [mainClass]. Returns 0 on success. */
    external fun runMain(mainClass: String, args: Array<String>): Int

    external fun systemProperty(key: String): String?

    /** File descriptor for JMV stdout/stderr; read it once, then [closeLogPipe]. */
    external fun takeLogFd(): Int

    external fun closeLogPipe()

    external fun lastError(): String

    external fun destroyVm()

    // ------------------------------------------------------------------ helpers

    /**
     * Wraps the JVM log pipe in a stream. Must be called after [createVm]; returns null if
     * the bridge has no pipe (not created, already taken, or library unavailable).
     */
    fun openLogStream(): FileInputStream? {
        if (!isAvailable) return null
        return try {
            val fd = takeLogFd()
            if (fd < 0) return null
            val descriptor = ParcelFileDescriptor.adoptFd(fd)
            FileInputStream(descriptor.fileDescriptor)
        } catch (t: Throwable) {
            null
        }
    }

    /** Convenience wrapper that reports either a result or the bridge load error. */
    fun unavailableReason(): String =
        loadError ?: "Native bridge library is not packaged for this ABI"
}
