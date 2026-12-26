package com.arslan.clonecat.shortcut

import android.content.Context
import com.arslan.clonecat.device.UserType

object UserColors {

    val palette = listOf(
        0xFFEF6C00.toInt(),
        0xFFD81B60.toInt(),
        0xFF6A1B9A.toInt(),
        0xFF1565C0.toInt(),
        0xFF00897B.toInt(),
        0xFF2E7D32.toInt(),
        0xFFF9A825.toInt(),
        0xFF546E7A.toInt(),
        0xFFB71C1C.toInt(),
        0xFFE53935.toInt(),
        0xFFFF7043.toInt(),
        0xFF8D6E63.toInt(),
        0xFF5D4037.toInt(),
        0xFF9E9D24.toInt(),
        0xFF558B2F.toInt(),
        0xFF00ACC1.toInt(),
        0xFF0277BD.toInt(),
        0xFF3F51B5.toInt(),
        0xFF283593.toInt(),
        0xFF7E57C2.toInt(),
        0xFFAB47BC.toInt(),
        0xFFAD1457.toInt(),
        0xFFF06292.toInt(),
        0xFF424242.toInt(),
        0xFF00695C.toInt()
    )

    fun of(context: Context, userId: Int, type: UserType): Int =
        prefs(context).getInt("color:$userId", ShortcutIcon.colorFor(type))

    fun set(context: Context, userId: Int, color: Int) {
        prefs(context).edit().putInt("color:$userId", color).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences("clonecat_ui", Context.MODE_PRIVATE)
}
