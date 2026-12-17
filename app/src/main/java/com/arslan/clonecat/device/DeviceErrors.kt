package com.arslan.clonecat.device

import android.content.Context
import com.arslan.clonecat.R
import com.arslan.clonecat.shell.ShellResult

object DeviceErrors {

    private val messages = listOf(
        "install_failed_user_restricted" to R.string.error_user_restricted,
        "maximum user limit" to R.string.error_user_limit,
        "cannot add more" to R.string.error_user_limit,
        "couldn't create user" to R.string.error_user_limit,
        "unable to install on cloned user" to R.string.error_clone_blocked,
        "not running" to R.string.error_user_stopped,
        "not unlocked" to R.string.error_user_stopped,
        "do not have permission" to R.string.error_no_permission,
        "security exception" to R.string.error_no_permission,
        "no such user" to R.string.error_no_user,
        "bad user number" to R.string.error_no_user,
        "unknown package" to R.string.error_unknown_package
    )

    fun explain(context: Context, result: ShellResult): String {
        val text = result.output.ifBlank { context.getString(R.string.error_exit_code, result.exitCode) }
        val message = messages.firstOrNull { (needle, _) -> text.contains(needle, ignoreCase = true) }
        return message?.let { context.getString(it.second) } ?: text
    }
}
