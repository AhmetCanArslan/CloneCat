package com.arslan.clonecat.cmd

import android.annotation.SuppressLint
import android.os.Build
import com.arslan.clonecat.device.UserType
import org.lsposed.hiddenapibypass.HiddenApiBypass

data class DeviceCommand(val argv: String, val label: String, val secret: Boolean = false)

object AdbCommandBuilder {

    fun listUsers() = DeviceCommand("pm list users", "List users")

    fun dumpUsers() = DeviceCommand("dumpsys user", "Dump user types")

    fun listThirdParty(userId: Int) =
        DeviceCommand("pm list packages -3 -U --user $userId", "List 3rd-party apps of user $userId")

    fun listSystem(userId: Int) =
        DeviceCommand("pm list packages -s -U --user $userId", "List system apps of user $userId")

    fun dumpsysPackages() = DeviceCommand(
        "dumpsys package packages | grep -oE " +
            "'Package \\[[^]]+]|appId=[0-9]+|userId=[0-9]+|pkgFlags=\\[[^]]*]|" +
            "privateFlags=\\[[^]]*]|User [0-9]+:|installed=[a-z]+|Shared users:'",
        "Scan packages via dumpsys"
    )

    fun isInstalled(userId: Int, pkg: String) =
        DeviceCommand("pm list packages --user $userId $pkg", "Check $pkg in user $userId")

    fun listFrozen(userId: Int) =
        DeviceCommand("pm list packages -d --user $userId", "List frozen apps of user $userId")

    fun freeze(userId: Int, pkg: String) =
        DeviceCommand("pm disable-user --user $userId $pkg", "Freeze $pkg in user $userId")

    fun unfreeze(userId: Int, pkg: String) =
        DeviceCommand("pm enable --user $userId $pkg", "Unfreeze $pkg in user $userId")

    fun installExisting(userId: Int, pkg: String) =
        DeviceCommand("pm install-existing --user $userId $pkg", "Clone $pkg into user $userId")

    fun uninstall(userId: Int, pkg: String, keepData: Boolean) = DeviceCommand(
        "pm uninstall ${if (keepData) "-k " else ""}--user $userId $pkg",
        "Remove $pkg from user $userId"
    )

    fun appInfo(userId: Int, pkg: String) = DeviceCommand(
        "am start --user $userId -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$pkg",
        "Open app info of $pkg in user $userId"
    )

    fun installCreate(userId: Int, pkg: String) = DeviceCommand(
        "pm install-create --user $userId -r -t -d -i com.android.vending",
        "Create install session for $pkg in user $userId"
    )

    fun installWrite(sessionId: String, splitName: String, path: String) = DeviceCommand(
        "pm install-write $sessionId $splitName $path",
        "Write $splitName into session $sessionId"
    )

    fun installCommit(sessionId: String) =
        DeviceCommand("pm install-commit $sessionId", "Commit session $sessionId")

    fun installAbandon(sessionId: String) =
        DeviceCommand("pm install-abandon $sessionId", "Abandon session $sessionId")

    fun installerOf(pkg: String) =
        DeviceCommand("pm list packages -i --user 0 $pkg", "Installer of $pkg")

    fun apkPath(userId: Int, pkg: String) =
        DeviceCommand("pm path --user $userId $pkg", "APK path of $pkg")

    fun queryLauncherActivities(userId: Int, pkg: String) = DeviceCommand(
        "cmd package query-activities --user $userId --brief " +
            "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p $pkg",
        "Resolve launcher activity of $pkg"
    )

    fun resolveLauncherActivity(userId: Int, pkg: String) = DeviceCommand(
        "cmd package resolve-activity --user $userId --brief " +
            "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p $pkg",
        "Resolve default launcher activity of $pkg"
    )

    fun startActivity(userId: Int, component: String) =
        DeviceCommand("am start --user $userId -n $component", "Launch $component in user $userId")

    fun startUser(userId: Int) = DeviceCommand(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "am start-user -w $userId" else "am start-user $userId",
        "Start user $userId"
    )

    fun stopUser(userId: Int) = DeviceCommand("am stop-user -f $userId", "Stop user $userId")

    fun forceStop(userId: Int, pkg: String) =
        DeviceCommand("am force-stop --user $userId $pkg", "Force stop $pkg in user $userId")

    fun createUser(name: String, type: UserType): DeviceCommand {
        val options = when (type) {
            UserType.MANAGED -> "--profileOf 0 --managed "
            UserType.CLONE -> "--profileOf 0 --user-type android.os.usertype.profile.CLONE "
            else -> ""
        }
        return DeviceCommand("pm create-user $options${q(name)}", "Create ${type.name} user")
    }

    fun renameUser(userId: Int, name: String) =
        DeviceCommand("pm rename-user $userId ${q(name)}", "Rename user $userId")

    fun removeUser(userId: Int) = DeviceCommand("pm remove-user $userId", "Remove user $userId")

    fun switchUser(userId: Int) = DeviceCommand("am switch-user $userId", "Switch to user $userId")

    fun unlockUser(userId: Int, credential: String) = DeviceCommand(
        "cmd lock_settings verify --user $userId --old $credential",
        "Unlock user $userId",
        secret = true
    )

    @delegate:SuppressLint("SoonBlockedPrivateApi")
    private val quietModeCode by lazy {
        HiddenApiBypass.addHiddenApiExemptions("Landroid/os/IUserManager")
        Class.forName("android.os.IUserManager\$Stub")
            .getDeclaredField("TRANSACTION_requestQuietModeEnabled")
            .apply { isAccessible = true }
            .getInt(null)
    }

    fun requestUnlockPrompt(userId: Int) = DeviceCommand(
        "service call user $quietModeCode s16 com.android.shell i32 0 i32 $userId i32 0 i32 0",
        "Ask to unlock user $userId"
    )

    fun listFiles(userId: Int, relDir: String): DeviceCommand {
        val prefix = "/storage/emulated/$userId/$relDir"
        val where = "_data LIKE '${prefix.replace("'", "''")}%'"
        return DeviceCommand(
            "content query --user $userId --uri content://media/external/file " +
                "--projection _id:_data:_display_name:mime_type:_size --where ${q(where)}",
            "List files of user $userId in $relDir"
        )
    }

    fun insertFile(userId: Int, displayName: String, relDir: String, mime: String) = DeviceCommand(
        "content insert --user $userId --uri content://media/external/file " +
            "--bind ${q("_display_name:s:$displayName")} " +
            "--bind ${q("relative_path:s:${relDir.ifEmpty { "/" }}")} " +
            "--bind ${q("mime_type:s:$mime")}",
        "Create $displayName in user $userId"
    )

    fun renameFile(userId: Int, id: Long, displayName: String) = DeviceCommand(
        "content update --user $userId --uri content://media/external/file/$id " +
            "--bind ${q("_display_name:s:$displayName")}",
        "Rename file $id of user $userId"
    )

    fun deleteFile(userId: Int, id: Long) = DeviceCommand(
        "content delete --user $userId --uri content://media/external/file/$id",
        "Delete file $id of user $userId"
    )

    fun copyFileStream(sourceUser: Int, sourceId: Long, targetUser: Int, targetId: Long) = DeviceCommand(
        "content read --user $sourceUser --uri content://media/external/file/$sourceId | " +
            "content write --user $targetUser --uri content://media/external/file/$targetId",
        "Copy file $sourceId from user $sourceUser to file $targetId of user $targetUser"
    )

    fun readFileBase64(userId: Int, id: Long) = DeviceCommand(
        "content read --user $userId --uri content://media/external/file/$id | base64",
        "Read file $id of user $userId"
    )

    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"
}
