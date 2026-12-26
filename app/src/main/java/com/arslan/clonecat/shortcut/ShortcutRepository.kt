package com.arslan.clonecat.shortcut

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import com.arslan.clonecat.device.AppRepository
import com.arslan.clonecat.device.DeviceUser
import com.arslan.clonecat.device.UserType
import com.arslan.clonecat.ui.FreezeActivity
import com.arslan.clonecat.ui.UserAppsActivity
import com.arslan.clonecat.ui.LaunchProxyActivity

object ShortcutRepository {

    private const val PREFS = "clonecat_shortcuts"
    private const val KEY_IDS = "pinned_ids"

    fun idFor(userId: Int, pkg: String) = "u$userId:$pkg"

    fun screenIdFor(userId: Int) = "f$userId"

    fun freezeIdFor(userId: Int) = "z$userId"

    fun powerIdFor(userId: Int) = "w$userId"

    fun isSupported(context: Context): Boolean =
        context.getSystemService(ShortcutManager::class.java)?.isRequestPinShortcutSupported == true

    suspend fun pin(
        context: Context,
        user: DeviceUser,
        pkg: String,
        component: String?
    ): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false

        return request(context, manager, build(context, user, pkg, component))
    }

    suspend fun pinUserScreen(context: Context, user: DeviceUser): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false
        return request(context, manager, buildUserScreen(context, user))
    }

    suspend fun pinFreeze(context: Context, user: DeviceUser): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false
        return request(context, manager, buildFreeze(context, user))
    }

    suspend fun pinPower(context: Context, user: DeviceUser): Boolean {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false
        return request(context, manager, buildFreeze(context, user, power = true))
    }

    private fun request(context: Context, manager: ShortcutManager, shortcut: ShortcutInfo): Boolean {
        if (isPinned(manager, shortcut.id)) {
            return runCatching { manager.updateShortcuts(listOf(shortcut)); true }.getOrDefault(false)
        }
        val requested = runCatching { manager.requestPinShortcut(shortcut, null) }.getOrDefault(false)
        if (requested) remember(context, shortcut.id)
        return requested
    }

    suspend fun build(
        context: Context,
        user: DeviceUser,
        pkg: String,
        component: String?
    ): ShortcutInfo {
        val id = idFor(user.id, pkg)
        val label = ShortcutCustomization.name(context, id)
            ?: AppRepository.label(context, user.id, pkg)
        val icon = AppRepository.icon(context, user.id, pkg)
        val target = component ?: rememberedComponent(context, id)
        if (target != null) prefs(context).edit().putString("comp:$id", target).apply()

        val intent = Intent(context, LaunchProxyActivity::class.java).apply {
            action = LaunchProxyActivity.ACTION_LAUNCH
            `package` = context.packageName
            setClassName(context.packageName, LaunchProxyActivity::class.java.name)
            data = android.net.Uri.parse("clonecat://launch/${user.id}/$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(LaunchProxyActivity.EXTRA_USER_ID, user.id)
            putExtra(LaunchProxyActivity.EXTRA_PACKAGE, pkg)
            putExtra(LaunchProxyActivity.EXTRA_COMPONENT, target)
            putExtra(LaunchProxyActivity.EXTRA_USER_TYPE, user.type.name)
            putExtra(LaunchProxyActivity.EXTRA_USER_LABEL, user.label(context))
        }

        return ShortcutInfo.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel("$label · ${user.label(context)}")
            .setIcon(ShortcutIcon.custom(context, id) ?: ShortcutIcon.of(context, pkg, icon, user, ShortcutCustomization.ring(context, id), ShortcutCustomization.uid(context, id)))
            .setIntent(intent)
            .build()
    }

    suspend fun buildUserScreen(context: Context, user: DeviceUser): ShortcutInfo {
        val intent = Intent(context, UserAppsActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            `package` = context.packageName
            data = android.net.Uri.parse("clonecat://user/${user.id}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            putExtra(UserAppsActivity.EXTRA_USER_ID, user.id)
            putExtra(UserAppsActivity.EXTRA_USER_NAME, user.label(context))
            putExtra(UserAppsActivity.EXTRA_USER_TYPE, user.type.name)
        }

        val id = screenIdFor(user.id)
        val label = ShortcutCustomization.name(context, id) ?: user.label(context)

        return ShortcutInfo.Builder(context, id)
            .setShortLabel(label)
            .setLongLabel(context.getString(com.arslan.clonecat.R.string.user_apps_long_label, label))
            .setIcon(ShortcutIcon.custom(context, id) ?: ShortcutIcon.userScreen(context, user, ShortcutCustomization.uid(context, id)))
            .setIntent(intent)
            .build()
    }

    fun buildFreeze(context: Context, user: DeviceUser, power: Boolean = false): ShortcutInfo {
        val intent = Intent(context, FreezeActivity::class.java).apply {
            action = FreezeActivity.ACTION_TOGGLE
            `package` = context.packageName
            data = android.net.Uri.parse("clonecat://${if (power) "power" else "freeze"}/${user.id}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(FreezeActivity.EXTRA_USER_ID, user.id)
            putExtra(FreezeActivity.EXTRA_POWER, power)
        }

        val id = if (power) powerIdFor(user.id) else freezeIdFor(user.id)
        val labelRes = if (power) com.arslan.clonecat.R.string.power_shortcut_label else com.arslan.clonecat.R.string.freeze_shortcut_label
        val label = ShortcutCustomization.name(context, id) ?: context.getString(labelRes, user.label(context))

        return ShortcutInfo.Builder(context, id)
            .setShortLabel(label)
            .setIcon(ShortcutIcon.custom(context, id) ?: ShortcutIcon.freeze(context, user))
            .setIntent(intent)
            .build()
    }

    suspend fun refreshUser(context: Context, user: DeviceUser) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val updated = ids(context).mapNotNull { id ->
            when {
                id == screenIdFor(user.id) -> buildUserScreen(context, user)
                id == freezeIdFor(user.id) -> buildFreeze(context, user)
                id == powerIdFor(user.id) -> buildFreeze(context, user, power = true)
                id.startsWith("u${user.id}:") -> build(context, user, id.substringAfter(':'), null)
                else -> null
            }
        }
        if (updated.isNotEmpty()) runCatching { manager.updateShortcuts(updated) }
    }

    suspend fun sync(context: Context, users: List<DeviceUser>, appsByUser: Map<Int, Set<String>>) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val known = ids(context)
        if (known.isEmpty()) return

        val usersById = users.associateBy { it.id }
        val alive = mutableListOf<ShortcutInfo>()
        val stale = mutableListOf<String>()

        known.forEach { id ->
            if (id[0] in "fzw") {
                val user = id.drop(1).toIntOrNull()?.let { usersById[it] }
                if (user == null) stale.add(id) else alive.add(buildScreen(context, id, user))
                return@forEach
            }
            val userId = id.removePrefix("u").substringBefore(':').toIntOrNull()
            val pkg = id.substringAfter(':', "")
            val user = userId?.let { usersById[it] }
            if (user == null || pkg.isEmpty() || appsByUser[user.id]?.contains(pkg) != true) {
                stale.add(id)
                return@forEach
            }
            alive.add(build(context, user, pkg, null))
        }

        if (alive.isNotEmpty()) runCatching { manager.updateShortcuts(alive) }
        if (stale.isNotEmpty()) {
            runCatching {
                manager.disableShortcuts(stale, context.getString(com.arslan.clonecat.R.string.shortcut_stale))
            }
            forget(context, stale)
        }
    }

    private suspend fun buildScreen(context: Context, id: String, user: DeviceUser): ShortcutInfo =
        when (id[0]) {
            'z' -> buildFreeze(context, user)
            'w' -> buildFreeze(context, user, power = true)
            else -> buildUserScreen(context, user)
        }

    private fun isPinned(manager: ShortcutManager, id: String): Boolean =
        runCatching { manager.pinnedShortcuts.any { it.id == id && it.isEnabled } }.getOrDefault(false)

    private fun rememberedComponent(context: Context, id: String): String? =
        prefs(context).getString("comp:$id", null)

    fun ids(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_IDS, emptySet()).orEmpty()

    private fun remember(context: Context, id: String) {
        val updated = ids(context).toMutableSet().apply { add(id) }
        prefs(context).edit().putStringSet(KEY_IDS, updated).apply()
    }

    private fun forget(context: Context, removed: Collection<String>) {
        val updated = ids(context).toMutableSet().apply { removeAll(removed.toSet()) }
        prefs(context).edit().apply {
            putStringSet(KEY_IDS, updated)
            removed.forEach { remove("comp:$it") }
            apply()
        }
        removed.forEach { ShortcutCustomization.clear(context, it) }
    }

    fun typeOf(name: String?): UserType =
        runCatching { UserType.valueOf(name ?: "") }.getOrDefault(UserType.OTHER)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
