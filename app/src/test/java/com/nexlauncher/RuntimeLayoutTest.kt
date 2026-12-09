package com.nexlauncher

import com.nexlauncher.data.GameRuntimeCatalog
import com.nexlauncher.data.RuntimeArchives
import com.nexlauncher.data.RuntimeLayout
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tukaani.xz.XZOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RuntimeLayoutTest {

    private fun tempDir(): File = File.createTempFile("nex-runtime", "").let {
        it.delete()
        it.mkdirs()
        it
    }

    private fun writeElf(target: File, machine: Int, bytesPrefix: ByteArray = ByteArray(0)) {
        target.parentFile?.mkdirs()
        val header = ByteArray(20)
        header[0] = 0x7f
        header[1] = 'E'.code.toByte()
        header[2] = 'L'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = 2 // 64-bit
        header[5] = 1 // little endian
        header[16] = 3 // ET_DYN
        header[18] = (machine and 0xff).toByte()
        header[19] = ((machine shr 8) and 0xff).toByte()
        target.writeBytes(bytesPrefix + header)
    }

    @Test
    fun readsElfMachineAndRejectsGarbage() {
        val dir = tempDir()
        val arm64 = File(dir, "libjvm.so")
        writeElf(arm64, RuntimeLayout.EM_AARCH64)
        val info = RuntimeLayout.readElf(arm64)
        assertNotNull(info)
        assertEquals("aarch64", info!!.arch)
        assertEquals(64, info.bits)

        val x64 = File(dir, "x64.so")
        writeElf(x64, RuntimeLayout.EM_X86_64)
        assertEquals("x86_64", RuntimeLayout.readElf(x64)?.arch)

        val junk = File(dir, "junk.so")
        junk.writeText("not an elf file at all")
        assertNull(RuntimeLayout.readElf(junk))
    }

    @Test
    fun validatesJvmAndReportsMissingComponents() {
        val root = tempDir()
        val layout = RuntimeLayout(root).also { it.prepare() }
        val empty = layout.status()
        assertTrue(empty.missing.any { it.contains("Android JVM") })
        assertTrue(empty.missing.any { it.contains("LWJGL") })
        assertTrue(empty.missing.any { it.contains("glue") })
        assertTrue(empty.missing.any { it.contains("Renderer") })
        assertTrue(!empty.launchable)

        val home = layout.jvmHome(17)
        File(home, "bin").mkdirs()
        File(home, "lib/server").mkdirs()
        File(home, "bin/java").writeText("#!/system/bin/sh\n")
        File(home, "lib/modules").writeText("modules")
        writeElf(File(home, "lib/server/libjvm.so"), RuntimeLayout.EM_AARCH64)

        val healthy = layout.status()
        assertEquals(17, healthy.jvmVersion)
        assertTrue(healthy.jvmReady)
        assertTrue(layout.validateJvm(home).isEmpty())

        // Wrong architecture must be rejected instead of "working".
        writeElf(File(home, "lib/server/libjvm.so"), 3) // EM_386
        assertTrue(layout.validateJvm(home).any { it.contains("architecture") })
        assertNull(layout.healthyJvm())
    }

    @Test
    fun extractsXzTarArchive() {
        val dir = tempDir()
        val archive = File(dir, "bin-arm64.tar.xz")
        val payload = "fake-jvm".toByteArray()
        XZOutputStream(archive.outputStream(), org.tukaani.xz.LZMA2Options()).use { xz ->
            TarArchiveOutputStream(xz).use { tar ->
                val entry = TarArchiveEntry("./lib/server/libjvm.so")
                entry.size = payload.size.toLong()
                tar.putArchiveEntry(entry)
                tar.write(payload)
                tar.closeArchiveEntry()
                val dirEntry = TarArchiveEntry("./bin/")
                tar.putArchiveEntry(dirEntry)
                tar.closeArchiveEntry()
            }
        }
        val target = File(dir, "out")
        RuntimeArchives.extractXzTar(archive.inputStream(), target)
        val lib = File(target, "lib/server/libjvm.so")
        assertTrue(lib.exists())
        assertEquals("fake-jvm", lib.readText())
        assertTrue(File(target, "bin").isDirectory)
    }

    @Test
    fun extractsNativeLibrariesFromJar() {
        val dir = tempDir()
        val jar = File(dir, "lwjgl-natives-linux-arm64-3.4.3.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("linux/arm64/org/lwjgl/liblwjgl.so"))
            zip.write(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte()))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
            zip.write("Manifest-Version: 1.0".toByteArray())
            zip.closeEntry()
        }
        val out = File(dir, "natives")
        val extracted = RuntimeArchives.extractNativeJar(jar, out)
        assertEquals(listOf("liblwjgl.so"), extracted)
        assertTrue(File(out, "liblwjgl.so").exists())
    }

    @Test
    fun catalogPointsAtHttpsArtifacts() {
        assertTrue(GameRuntimeCatalog.jvmPackages.size >= 3)
        assertTrue(GameRuntimeCatalog.jvmPackages.all { it.url.startsWith("https://") })
        assertTrue(GameRuntimeCatalog.lwjglModules.isNotEmpty())
        assertTrue(GameRuntimeCatalog.moduleUrl("lwjgl").contains("3.4.3"))
        assertTrue(GameRuntimeCatalog.nativesUrl("lwjgl").contains("natives-linux-arm64"))
    }
}
