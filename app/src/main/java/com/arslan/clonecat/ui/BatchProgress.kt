package com.arslan.clonecat.ui

import android.app.Activity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

suspend fun <T> Activity.runBatch(title: Int, items: List<T>, name: (T) -> String, action: suspend (T) -> Unit): Boolean {
    if (items.isEmpty()) return true
    var cancelled = false
    val dialog = MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setMessage(" ")
        .setCancelable(false)
        .setNegativeButton(android.R.string.cancel) { _, _ -> cancelled = true }
        .show()
    try {
        items.forEachIndexed { index, item ->
            if (cancelled) return false
            dialog.setMessage("${index + 1}/${items.size}\n${name(item)}")
            action(item)
        }
    } finally {
        dialog.dismiss()
    }
    return true
}

fun Activity.showFailures(title: Int, failures: List<String>) {
    MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setMessage(failures.joinToString("\n\n"))
        .setPositiveButton(android.R.string.ok, null)
        .show()
}
