package com.nexlauncher

import com.nexlauncher.core.Fmt
import com.nexlauncher.data.Instance
import com.nexlauncher.data.LoaderType
import com.nexlauncher.data.MinecraftPaths
import com.nexlauncher.data.ModManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModManagerTest {

    private fun tempRoot(): File = File.createTempFile("nex-test", "").let { file ->
        file.delete()
        file.mkdirs()
        file
    }

    private fun writeJar(target: File, entryName: String, content: String) {
        target.parentFile?.mkdirs()
        ZipOutputStream(target.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(entryName))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
    }

    @Test
    fun parsesFabricMetadataAndFlagsVersionMismatch() {
        val root = tempRoot()
        val paths = MinecraftPaths(File(root, "minecraft")).also { it.prepare() }
        val instance = Instance(id = "test", name = "Test", mcVersion = "1.20.1", loader = LoaderType.FABRIC)
        paths.modsDir(instance.id).mkdirs()
        writeJar(
            File(paths.modsDir(instance.id), "sodium.jar"),
            "fabric.mod.json",
            """
            {"schemaVersion":1,"id":"sodium","name":"Sodium","version":"0.5.8",
             "description":"Rendering engine","depends":{"minecraft":"1.21","fabricloader":">=0.15"}}
            """.trimIndent()
        )
        val mods = ModManager(paths).mods(instance)
        assertEquals(1, mods.size)
        val mod = mods.first()
        assertEquals("sodium", mod.modId)
        assertEquals("Sodium", mod.name)
        assertEquals("0.5.8", mod.version)
        assertEquals("fabric", mod.loader)
        assertTrue("expected a Minecraft version warning", mod.issues.any { it.contains("Targets Minecraft") })
    }

    @Test
    fun detectsMissingDependenciesAndDuplicates() {
        val root = tempRoot()
        val paths = MinecraftPaths(File(root, "minecraft")).also { it.prepare() }
        val instance = Instance(id = "deps", name = "Deps", mcVersion = "1.20.1", loader = LoaderType.FABRIC)
        val dir = paths.modsDir(instance.id)
        dir.mkdirs()
        val body = """
            {"schemaVersion":1,"id":"examplemod","name":"Example","version":"1.0",
             "depends":{"minecraft":"1.20.1","fabric-api":"*"}}
        """.trimIndent()
        writeJar(File(dir, "example.jar"), "fabric.mod.json", body)
        writeJar(File(dir, "example-copy.jar"), "fabric.mod.json", body)
        val mods = ModManager(paths).mods(instance)
        assertEquals(2, mods.size)
        assertTrue(mods.all { mod -> mod.issues.any { it.startsWith("Duplicate mod id") } })
        assertTrue(mods.all { mod -> mod.issues.any { it.contains("fabric-api") } })
    }

    @Test
    fun togglesAndDeletesModFiles() {
        val root = tempRoot()
        val paths = MinecraftPaths(File(root, "minecraft")).also { it.prepare() }
        val instance = Instance(id = "toggle", name = "Toggle", mcVersion = "1.20.1", loader = LoaderType.FABRIC)
        val dir = paths.modsDir(instance.id)
        dir.mkdirs()
        val jar = File(dir, "mod.jar")
        writeJar(
            jar,
            "fabric.mod.json",
            """{"schemaVersion":1,"id":"mod","name":"Mod","version":"1"}"""
        )
        val manager = ModManager(paths)
        val entry = manager.mods(instance).first()
        assertTrue(entry.enabled)
        assertTrue(manager.toggle(entry))
        val disabled = manager.mods(instance).first()
        assertTrue(!disabled.enabled)
        assertEquals("mod.jar.disabled", disabled.fileName)
        assertTrue(manager.toggle(disabled))
        val enabledAgain = manager.mods(instance).first()
        assertTrue(enabledAgain.enabled)
        assertTrue(manager.delete(enabledAgain.path))
        assertTrue(manager.mods(instance).isEmpty())
    }

    @Test
    fun formatsByteSizes() {
        assertEquals("0 B", Fmt.bytes(0))
        assertEquals("512 B", Fmt.bytes(512))
        assertEquals("1.0 KB", Fmt.bytes(1024))
        assertEquals("1.5 MB", Fmt.bytes(1024L * 1024L * 3 / 2))
    }
}
