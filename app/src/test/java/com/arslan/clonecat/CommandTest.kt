package com.arslan.clonecat

import com.arslan.clonecat.cmd.AdbCommandBuilder
import com.arslan.clonecat.device.CommandLog
import com.arslan.clonecat.device.UserType
import com.arslan.clonecat.shell.ShellResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CommandTest {

    @Test
    fun userNameIsShellQuoted() {
        assertEquals(
            "pm create-user --profileOf 0 --managed 'a'\\''; reboot'",
            AdbCommandBuilder.createUser("a'; reboot", UserType.MANAGED).argv
        )
    }

    @Test
    fun renamedUserIsShellQuoted() {
        assertEquals("pm rename-user 10 'a'\\''; reboot'", AdbCommandBuilder.renameUser(10, "a'; reboot").argv)
    }

    @Test
    fun credentialNeverReachesLog() {
        CommandLog.add(AdbCommandBuilder.unlockUser(11, "4821"), ShellResult(1, "Old password '4821' didn't match", ""))
        assertFalse(CommandLog.text().contains("4821"))
    }
}
