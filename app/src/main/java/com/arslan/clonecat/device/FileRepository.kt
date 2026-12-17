package com.arslan.clonecat.device

import com.arslan.clonecat.cmd.AdbCommandBuilder

data class FileEntry(
    val id: Long,
    val name: String,
    val dir: String,
    val isDir: Boolean,
    val mime: String?,
    val size: Long
) {
    val relPath: String get() = dir + name
}

object FileRepository {

    private data class Row(val id: Long, val data: String, val mime: String?, val size: Long)

    suspend fun list(userId: Int, relDir: String): List<FileEntry> {
        val result = Device.run(AdbCommandBuilder.listFiles(userId, relDir))
        if (!result.success) return emptyList()
        return parseListing(result.stdout, userId, relDir)
    }

    internal fun parseListing(output: String, userId: Int, relDir: String): List<FileEntry> =
        parseAll(output, userId, relDir)
            .filter { it.dir == relDir }
            .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))

    internal fun parseAll(output: String, userId: Int, relDir: String): List<FileEntry> {
        val root = "/storage/emulated/$userId/"
        val rows = output.lineSequence().mapNotNull(::parseRow).toList()
        val byPath = rows.associateBy { it.data }
        val entries = LinkedHashMap<String, FileEntry>()
        rows.forEach { row ->
            val rel = row.data.removePrefix(root)
            if (rel == relDir.trimEnd('/') || !rel.startsWith(relDir)) return@forEach
            val name = rel.substringAfterLast('/')
            val dir = rel.removeSuffix(name)
            val isDir = row.mime == null || row.mime == "vnd.android.directory"
            entries[rel] = FileEntry(row.id, name, dir, isDir, if (isDir) null else row.mime, if (isDir) 0 else row.size)
            var ancestor = relDir
            dir.removePrefix(relDir).trimEnd('/').split('/').filter { it.isNotEmpty() }.forEach { part ->
                val key = "$ancestor$part"
                val child = "$ancestor$part/"
                if (key !in entries) {
                    entries[key] = FileEntry(byPath[root + key]?.id ?: -1, part, ancestor, true, null, 0)
                }
                ancestor = child
            }
        }
        return entries.values.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    suspend fun search(userId: Int, relDir: String, query: String): List<FileEntry> {
        val result = Device.run(AdbCommandBuilder.listFiles(userId, relDir))
        if (!result.success) return emptyList()
        return parseAll(result.stdout, userId, relDir).filter { it.name.contains(query, ignoreCase = true) }
    }

    suspend fun readBase64(userId: Int, entry: FileEntry): String? {
        if (entry.id < 0) return null
        val result = Device.run(AdbCommandBuilder.readFileBase64(userId, entry.id))
        if (!result.success) return null
        return result.stdout.filter { !it.isWhitespace() }.ifEmpty { null }
    }

    private fun parseRow(line: String): Row? {
        val columns = Regex("""(?:^|, )(?=_id=|_data=|_display_name=|mime_type=|_size=)""")
        val fields = line.replace(Regex("""^Row: \d+ """), "").split(columns).associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        val data = fields["_data"] ?: return null
        return Row(
            id = fields["_id"]?.toLongOrNull() ?: -1,
            data = data,
            mime = fields["mime_type"]?.takeUnless { it == "NULL" },
            size = fields["_size"]?.toLongOrNull() ?: 0
        )
    }

    suspend fun makeFolder(userId: Int, relDir: String, name: String): Boolean =
        Device.run(AdbCommandBuilder.insertFile(userId, name, relDir, "vnd.android.directory")).success

    suspend fun copyToUser(sourceUser: Int, entry: FileEntry, targetUser: Int): Boolean =
        copyEntry(sourceUser, entry, targetUser, entry.dir)

    suspend fun moveToUser(sourceUser: Int, entry: FileEntry, targetUser: Int): Boolean =
        copyToUser(sourceUser, entry, targetUser) && deleteEntry(sourceUser, entry)

    suspend fun rename(userId: Int, entry: FileEntry, newName: String): Boolean {
        if (entry.isDir) {
            return copyEntry(userId, entry, userId, entry.dir, newName) && deleteEntry(userId, entry)
        }
        return entry.id > 0 && Device.run(AdbCommandBuilder.renameFile(userId, entry.id, newName)).success
    }

    private suspend fun copyEntry(
        sourceUser: Int,
        entry: FileEntry,
        targetUser: Int,
        targetDir: String,
        targetName: String = entry.name
    ): Boolean {
        if (entry.isDir) return copyFolder(sourceUser, entry, targetUser, targetDir, targetName)
        return copyFile(sourceUser, entry, targetUser, targetDir, targetName)
    }

    private suspend fun copyFolder(
        sourceUser: Int,
        entry: FileEntry,
        targetUser: Int,
        targetDir: String,
        targetName: String
    ): Boolean {
        if (list(targetUser, targetDir).none { it.isDir && it.name == targetName } &&
            !makeFolder(targetUser, targetDir, targetName)
        ) return false
        val childDir = "${entry.relPath}/"
        for (child in list(sourceUser, childDir)) {
            if (!copyEntry(sourceUser, child, targetUser, "$targetDir$targetName/", child.name)) return false
        }
        return true
    }

    private suspend fun copyFile(
        sourceUser: Int,
        entry: FileEntry,
        targetUser: Int,
        targetDir: String,
        targetName: String
    ): Boolean {
        if (entry.id < 0) return false
        list(targetUser, targetDir).firstOrNull { it.name == targetName && !it.isDir }
            ?.let { if (!deleteEntry(targetUser, it)) return false }
        val mime = entry.mime ?: mimeOf(targetName)
        if (!Device.run(AdbCommandBuilder.insertFile(targetUser, targetName, targetDir, mime)).success) return false
        val targetId = list(targetUser, targetDir).firstOrNull { it.name == targetName }?.id ?: return false
        return Device.run(AdbCommandBuilder.copyFileStream(sourceUser, entry.id, targetUser, targetId)).success
    }

    suspend fun deleteEntry(userId: Int, entry: FileEntry): Boolean {
        var ok = true
        if (entry.isDir) {
            for (child in list(userId, "${entry.relPath}/")) ok = deleteEntry(userId, child) && ok
        }
        val id = entry.id.takeIf { it > 0 }
            ?: list(userId, entry.dir).firstOrNull { it.name == entry.name }?.id?.takeIf { it > 0 }
        if (id != null) ok = Device.run(AdbCommandBuilder.deleteFile(userId, id)).success && ok
        return ok
    }

    internal fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "txt", "log", "md" -> "text/plain"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/x-wav"
        "ogg" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "flac" -> "audio/flac"
        "pdf" -> "application/pdf"
        "zip", "rar", "7z" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }
}
