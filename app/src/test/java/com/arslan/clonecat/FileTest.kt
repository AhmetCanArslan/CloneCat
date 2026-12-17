package com.arslan.clonecat

import com.arslan.clonecat.cmd.AdbCommandBuilder
import com.arslan.clonecat.device.FileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTest {

    @Test
    fun listsDirectChildrenDirsFirst() {
        val output = """
            Row: 0 _id=11, _data=/storage/emulated/10/Download, _display_name=Download, mime_type=NULL, _size=NULL
            Row: 1 _id=20, _data=/storage/emulated/10/Download/cc_test_copy.txt, _display_name=cc_test_copy.txt, mime_type=text/plain, _size=16
            Row: 2 _id=21, _data=/storage/emulated/10/Download/CCDir, _display_name=CCDir, mime_type=vnd.android.directory, _size=NULL
            Row: 3 _id=22, _data=/storage/emulated/10/Download/CCDir/inner.txt, _display_name=inner.txt, mime_type=text/plain, _size=3
            Row: 4 _id=23, _data=/storage/emulated/10/Download/Deep/sub/file.bin, _display_name=file.bin, mime_type=application/octet-stream, _size=9
        """.trimIndent()
        val entries = FileRepository.parseListing(output, 10, "Download/")
        assertEquals(listOf("CCDir", "Deep", "cc_test_copy.txt"), entries.map { it.name })
        assertTrue(entries[0].isDir)
        assertEquals(21L, entries[0].id)
        assertEquals(-1L, entries[1].id)
        assertFalse(entries[2].isDir)
        assertEquals(16L, entries[2].size)
    }

    @Test
    fun fileNamesAreShellQuoted() {
        val insert = AdbCommandBuilder.insertFile(10, "a'b c.txt", "My Docs/", "text/plain")
        assertEquals(
            "content insert --user 10 --uri content://media/external/file " +
                "--bind '_display_name:s:a'\\''b c.txt' " +
                "--bind 'relative_path:s:My Docs/' --bind 'mime_type:s:text/plain'",
            insert.argv
        )
    }

    @Test
    fun rootInsertUsesSlashRelativePath() {
        val insert = AdbCommandBuilder.insertFile(11, "RootDir", "", "vnd.android.directory")
        assertTrue(insert.argv.contains("'relative_path:s:/'"))
    }

    @Test
    fun parseAllKeepsNestedPaths() {
        val output = """
            Row: 0 _id=21, _data=/storage/emulated/10/Download/CCDir, _display_name=CCDir, mime_type=vnd.android.directory, _size=NULL
            Row: 1 _id=22, _data=/storage/emulated/10/Download/CCDir/inner.txt, _display_name=inner.txt, mime_type=text/plain, _size=3
            Row: 2 _id=23, _data=/storage/emulated/10/Download/Deep/sub/file.bin, _display_name=file.bin, mime_type=application/octet-stream, _size=9
        """.trimIndent()
        val all = FileRepository.parseAll(output, 10, "Download/")
        val inner = all.first { it.name == "inner.txt" }
        assertEquals("Download/CCDir/", inner.dir)
        assertEquals("Download/CCDir/inner.txt", inner.relPath)
        assertTrue(all.any { it.name == "Deep" && it.isDir && it.dir == "Download/" })
        assertTrue(all.any { it.name == "sub" && it.isDir && it.dir == "Download/Deep/" })
        assertEquals(22L, inner.id)
    }

    @Test
    fun readFileBase64PipesContentRead() {
        assertEquals(
            "content read --user 11 --uri content://media/external/file/42 | base64",
            AdbCommandBuilder.readFileBase64(11, 42).argv
        )
    }

    @Test
    fun copyStreamCrossesUsers() {
        assertEquals(
            "content read --user 0 --uri content://media/external/file/16835 | " +
                "content write --user 10 --uri content://media/external/file/20",
            AdbCommandBuilder.copyFileStream(0, 16835, 10, 20).argv
        )
    }
}
