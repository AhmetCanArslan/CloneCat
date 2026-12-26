package com.arslan.clonecat.device

import android.content.Context
import com.arslan.clonecat.R
import com.arslan.clonecat.cmd.AdbCommandBuilder
import com.arslan.clonecat.shell.ShellResult
import com.arslan.clonecat.ui.UiPrefs
import kotlinx.coroutines.delay

enum class UserType(val labelRes: Int) {
    PRIMARY(R.string.type_primary),
    SECONDARY(R.string.type_secondary),
    MANAGED(R.string.type_managed),
    CLONE(R.string.type_clone),
    PRIVATE(R.string.type_private),
    OTHER(R.string.type_other);

    val isProfile: Boolean get() = this == MANAGED || this == CLONE || this == PRIVATE

    val badge: String
        get() = when (this) {
            PRIMARY -> "P"
            SECONDARY -> "S"
            MANAGED -> "W"
            CLONE -> "C"
            PRIVATE -> "🔒"
            OTHER -> "?"
        }
}

data class DeviceUser(
    val id: Int,
    val name: String,
    val type: UserType,
    val running: Boolean,
    val unlocked: Boolean
) {
    fun label(context: Context): String = UiPrefs.userName(context, id)
        .ifBlank { name }
        .ifBlank { context.getString(R.string.user_fallback_name, id) }
}

object UserRepository {

    private val USER_LINE = Regex("""UserInfo\{(\d+):(.*?):[^:]*\}""")
    private val CREATED_USER = Regex("""created user id (\d+)""")
    private val TYPE_LINE = Regex("""Type:\s*(\S+)""")
    private val STATE_LINE = Regex("""State:\s*(\S+)""")
    private val UNLOCK_TIME_LINE = Regex("""Unlock time:\s*(.+)""")

    suspend fun listUsers(): List<DeviceUser> {
        val list = Device.run(AdbCommandBuilder.listUsers())
        if (!list.success) return emptyList()

        val running = mutableSetOf<Int>()
        val names = LinkedHashMap<Int, String>()
        list.stdout.lineSequence().forEach { line ->
            val match = USER_LINE.find(line) ?: return@forEach
            val id = match.groupValues[1].toIntOrNull() ?: return@forEach
            names[id] = match.groupValues[2].trim().takeUnless { it == "null" }.orEmpty()
            if (line.contains("running", ignoreCase = true)) running.add(id)
        }
        if (names.isEmpty()) return emptyList()

        val types = HashMap<Int, UserType>()
        val unlocked = mutableSetOf<Int>()
        val quiet = mutableSetOf<Int>()
        val dump = Device.run(AdbCommandBuilder.dumpUsers())
        if (dump.success) parseUserDump(dump.stdout, types, running, unlocked, quiet)

        return names.map { (id, name) ->
            DeviceUser(
                id = id,
                name = name,
                type = types[id] ?: if (id == 0) UserType.PRIMARY else UserType.OTHER,
                running = id in running,
                unlocked = id in unlocked && id !in quiet
            )
        }
    }

    internal fun parseUserDump(
        output: String,
        types: MutableMap<Int, UserType>,
        running: MutableSet<Int>,
        unlocked: MutableSet<Int>,
        quiet: MutableSet<Int>
    ) {
        var current = -1
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            USER_LINE.find(line)?.let { match ->
                current = match.groupValues[1].toIntOrNull() ?: -1
                return@forEach
            }
            if (current < 0) return@forEach
            if (line.startsWith("Flags:") && line.contains("QUIET_MODE")) quiet.add(current)
            TYPE_LINE.matchEntire(line)?.let { match ->
                types[current] = typeOf(match.groupValues[1])
                return@forEach
            }
            STATE_LINE.matchEntire(line)?.let { match ->
                val state = match.groupValues[1]
                if (state.startsWith("RUNNING")) running.add(current)
                if (state.contains("UNLOCK")) unlocked.add(current)
                return@forEach
            }
            UNLOCK_TIME_LINE.matchEntire(line)?.let { match ->
                if (match.groupValues[1].trim() != "<unknown>") unlocked.add(current)
            }
        }
    }

    private fun typeOf(raw: String): UserType = when {
        raw.endsWith("full.SYSTEM") -> UserType.PRIMARY
        raw.endsWith("full.SECONDARY") -> UserType.SECONDARY
        raw.endsWith("profile.MANAGED") -> UserType.MANAGED
        raw.endsWith("profile.CLONE") -> UserType.CLONE
        raw.endsWith("profile.PRIVATE") -> UserType.PRIVATE
        else -> UserType.OTHER
    }

    suspend fun startUser(id: Int) = Device.run(AdbCommandBuilder.startUser(id))

    suspend fun stopUser(id: Int) = Device.run(AdbCommandBuilder.stopUser(id))

    suspend fun createUser(name: String, type: UserType): ShellResult {
        val result = Device.run(AdbCommandBuilder.createUser(name, type))
        CREATED_USER.find(result.stdout)?.let { startUser(it.groupValues[1].toInt()) }
        return result
    }

    suspend fun renameUser(id: Int, name: String) = Device.run(AdbCommandBuilder.renameUser(id, name))

    suspend fun removeUser(id: Int) = Device.run(AdbCommandBuilder.removeUser(id))

    suspend fun switchUser(id: Int) = Device.run(AdbCommandBuilder.switchUser(id))

    suspend fun unlock(id: Int, credential: String) =
        Device.run(AdbCommandBuilder.unlockUser(id, credential))

    suspend fun isUnlocked(id: Int) = listUsers().firstOrNull { it.id == id }?.unlocked == true

    suspend fun unlockPrivate(id: Int, credential: String?): Boolean {
        if (!credential.isNullOrBlank()) unlock(id, credential)
        if (isUnlocked(id)) return true
        Device.run(AdbCommandBuilder.requestUnlockPrompt(id))
        repeat(120) {
            delay(500)
            if (isUnlocked(id)) return true
        }
        return false
    }
}
