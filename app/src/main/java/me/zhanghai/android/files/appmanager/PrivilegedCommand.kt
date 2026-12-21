/*
 * Copyright (c) 2026 OpenManager
 * All Rights Reserved.
 */

package me.zhanghai.android.files.appmanager

import com.topjohnwu.superuser.Shell

/** Runs app-management commands through the app's libsu root shell. */
object PrivilegedCommand {
    enum class Via { ROOT, NONE }

    class Result(val isSuccess: Boolean, val via: Via, val output: String)

    fun available(): Via = if (Shell.isAppGrantedRoot() == true) Via.ROOT else Via.NONE

    /** Blocking: call it off the main thread. */
    fun run(command: String): Result {
        if (available() != Via.ROOT) return Result(false, Via.NONE, "")
        val result = Shell.cmd(command).exec()
        return Result(result.isSuccess, Via.ROOT, (result.out + result.err).joinToString("\n"))
    }
}
