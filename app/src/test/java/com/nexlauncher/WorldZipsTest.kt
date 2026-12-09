package com.nexlauncher

import com.nexlauncher.data.WorldZips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** World zip install rules: safe paths, no silent overwrite, export keeps the folder. */
class WorldZipsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun zip(name: String, entries: List<Pair<String, String>>): File {
        val file = File(temp.root, "$name.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, body) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    private fun worldZip(name: String, world: String = "MyWorld"): File = zip(
        name,
        listOf(
            "$world/level.dat" to "level",
            "$world/region/r.0.0.mca" to "region",
            "$world/icon.png" to "png",
            "$world/__MACOSX/junk" to "junk"
        )
    )

    @Test
    fun importsWorldIntoNewFolder() {
        val saves = temp.newFolder("saves")
        val result = WorldZips.importZip(worldZip("a"), saves).getOrThrow()
        assertEquals("MyWorld", result.name)
        assertTrue(File(result, "level.dat").exists())
        assertTrue(File(result, "region/r.0.0.mca").exists())
        assertTrue(File(result, "icon.png").exists())
    }

    @Test
    fun neverOverwritesAnExistingWorld() {
        val saves = temp.newFolder("saves2")
        WorldZips.importZip(worldZip("b"), saves).getOrThrow()
        val second = WorldZips.importZip(worldZip("c"), saves).getOrThrow()
        assertEquals("MyWorld (2)", second.name)
        assertEquals(2, saves.listFiles()!!.count { it.isDirectory })
    }

    @Test
    fun overwriteIsExplicit() {
        val saves = temp.newFolder("saves3")
        val first = WorldZips.importZip(worldZip("d"), saves).getOrThrow()
        File(first, "marker.txt").writeText("old")
        val again = WorldZips.importZip(worldZip("e"), saves, overwrite = true).getOrThrow()
        assertEquals(first.absolutePath, again.absolutePath)
        assertFalse(File(again, "marker.txt").exists())
    }

    @Test
    fun usesTheGivenName() {
        val saves = temp.newFolder("saves4")
        val result = WorldZips.importZip(worldZip("f"), saves, name = "Hardcore Run").getOrThrow()
        assertEquals("Hardcore Run", result.name)
    }

    @Test
    fun rejectsZipWithoutLevelDat() {
        val saves = temp.newFolder("saves5")
        val bad = zip("g", listOf("readme.txt" to "nothing"))
        val result = WorldZips.importZip(bad, saves)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("level.dat"))
        assertTrue((saves.listFiles() ?: emptyArray()).isEmpty())
    }

    @Test
    fun rejectsPathsThatEscapeTheWorldFolder() {
        val saves = temp.newFolder("saves6")
        val evil = zip(
            "h",
            listOf("World/level.dat" to "level", "World/../../escaped.txt" to "bad")
        )
        val result = WorldZips.importZip(evil, saves)
        assertTrue(result.isFailure)
        assertFalse(File(temp.root, "escaped.txt").exists())
    }

    @Test
    fun exportsAWorldThatCanBeImportedAgain() {
        val saves = temp.newFolder("saves7")
        val world = WorldZips.importZip(worldZip("i"), saves).getOrThrow()
        val out = File(temp.root, "export.zip")
        WorldZips.export(world, out).getOrThrow()
        ZipFile(out).use { archive ->
            assertTrue(archive.getEntry("MyWorld/level.dat") != null)
            assertTrue(archive.getEntry("MyWorld/region/r.0.0.mca") != null)
        }
        val other = temp.newFolder("saves8")
        val restored = WorldZips.importZip(out, other).getOrThrow()
        assertTrue(File(restored, "level.dat").exists())
    }
}
