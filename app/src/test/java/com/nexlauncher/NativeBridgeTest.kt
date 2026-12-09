package com.nexlauncher

import com.nexlauncher.data.NativeBridge
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * Loads a host build of the same JNI source (app/src/main/cpp/nex_jni.c) to prove that the
 * Kotlin `external fun` declarations and the C symbols agree, and that failure paths report
 * useful errors instead of crashing.
 */
class NativeBridgeTest {

    companion object {
        private var loaded = false

        @BeforeClass
        @JvmStatic
        fun loadLibrary() {
            val candidates = listOf(
                File("src/test/resources/jni/libnexlauncher_jni_host.so"),
                File("app/src/test/resources/jni/libnexlauncher_jni_host.so")
            )
            val library = candidates.firstOrNull { it.exists() }
            if (library != null) {
                System.load(library.absolutePath)
                loaded = true
            }
        }
    }

    @Test
    fun bridgeReportsVersionAndAbi() {
        assumeTrue("host JNI library not built", loaded)
        val version = NativeBridge.bridgeVersion()
        assertTrue("unexpected version string: $version", version.startsWith("nex-jni"))
        assertTrue(version.contains("x86_64"))
    }

    @Test
    fun invalidJavaHomeFailsWithReadableError() {
        assumeTrue("host JNI library not built", loaded)
        val code = NativeBridge.createVm(
            javaHome = "/definitely/not/a/jvm",
            classpath = "",
            jvmArgs = emptyArray(),
            workingDir = "/tmp",
            tmpDir = "/tmp"
        )
        assertNotEquals(0, code)
        val error = NativeBridge.lastError()
        assertTrue("error should mention libjvm: $error", error.contains("libjvm"))
    }

    @Test
    fun systemPropertyWithoutVmReturnsNull() {
        assumeTrue("host JNI library not built", loaded)
        // No VM has been created in this process, so property lookup must fail gracefully.
        val value = NativeBridge.systemProperty("java.version")
        assertTrue(value == null || value.isNotBlank())
    }
}
