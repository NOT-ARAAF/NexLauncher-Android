package com.nexlauncher

import com.nexlauncher.data.GameRuntimeCatalog
import com.nexlauncher.data.RuntimeLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The runtime the launcher downloads must match the Java version Minecraft asks for. */
class RuntimeCatalogTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun picksTheExactJavaVersion() {
        assertEquals("jre8", GameRuntimeCatalog.pickJvmPackage(8)?.id)
        assertEquals("jre17", GameRuntimeCatalog.pickJvmPackage(17)?.id)
        assertEquals("jre21", GameRuntimeCatalog.pickJvmPackage(21)?.id)
    }

    @Test
    fun neverPicksAnOlderRuntime() {
        assertEquals("jre21", GameRuntimeCatalog.pickJvmPackage(20)?.id)
        assertEquals("jre25", GameRuntimeCatalog.pickJvmPackage(22)?.id)
        assertEquals("jre8", GameRuntimeCatalog.pickJvmPackage(1)?.id)
    }

    @Test
    fun packagesAreDownloadableHttpsArchives() {
        GameRuntimeCatalog.jvmPackages.forEach { pkg ->
            assertTrue(pkg.url.startsWith("https://"))
            assertTrue(pkg.url.endsWith(".zip"))
            assertTrue(pkg.approxMb > 0)
        }
        assertTrue(GameRuntimeCatalog.moduleUrl("lwjgl").endsWith(".jar"))
        assertTrue(GameRuntimeCatalog.nativesUrl("lwjgl").contains("natives-linux-arm64"))
    }

    @Test
    fun layoutReportsMissingJvmByItsParts() {
        val root = temp.newFolder("runtime")
        val layout = RuntimeLayout(root)
        layout.prepare()
        assertEquals(emptyList<Int>(), layout.installedJvmMajors())
        assertNotNull(layout.status().missing.firstOrNull { it.contains("JVM") })

        val home = layout.jvmHome(17).apply { mkdirs() }
        File(home, "bin").mkdirs()
        File(home, "bin/java").writeText("not executable")
        File(home, "release").writeText("JAVA_VERSION=\"17.0.9\"\n")
        val problems = layout.validateJvm(home)
        assertTrue(problems.any { it.contains("libjvm") || it.contains("modules") })
    }
}
