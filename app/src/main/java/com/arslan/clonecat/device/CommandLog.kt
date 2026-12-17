package com.arslan.clonecat.device

import com.arslan.clonecat.cmd.DeviceCommand
import com.arslan.clonecat.shell.ShellResult

object CommandLog {

    private const val MAX_ENTRIES = 100
    private const val MAX_OUTPUT = 300

    private val entries = ArrayDeque<String>()

    fun add(command: DeviceCommand, result: ShellResult) = synchronized(entries) {
        val detail = if (command.secret) "***" else "${command.argv}\n${result.output.take(MAX_OUTPUT)}"
        entries.addFirst("${command.label} [${result.exitCode}]\n$ $detail".trim())
        if (entries.size > MAX_ENTRIES) entries.removeLast()
    }

    fun text(): String = synchronized(entries) { entries.joinToString("\n\n") }

    fun clear() = synchronized(entries) { entries.clear() }
}
