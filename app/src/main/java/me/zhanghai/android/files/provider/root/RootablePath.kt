/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.root

import java.io.IOException
import java8.nio.file.Path
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat

interface RootablePath {
    fun isRootRequired(isAttributeAccess: Boolean): Boolean
}

private val rootStrategy: RootStrategy
    get() {
        if (isRunningAsRoot) return RootStrategy.NEVER
        if (!Settings.REQUEST_ROOT_PERMISSION.valueCompat || LibSuFileServiceLauncher.isInFailureCooldown()) {
            return RootStrategy.NEVER
        }
        return Settings.ROOT_STRATEGY.valueCompat
    }

@Throws(IOException::class)
fun <T, R> callRootable(path: Path, isAttributeAccess: Boolean, localObject: T, rootObject: T, block: T.() -> R): R {
    path as? RootablePath ?: throw IllegalArgumentException("$path is not a RootablePath")
    return when (rootStrategy) {
        RootStrategy.NEVER -> localObject.block()
        RootStrategy.AUTOMATIC -> if (path.isRootRequired(isAttributeAccess)) {
            runCatching { rootObject.block() }.getOrElse { error -> runCatching { localObject.block() }.getOrElse { throw error } }
        } else {
            runCatching { localObject.block() }.getOrElse { error -> runCatching { rootObject.block() }.getOrElse { throw error } }
        }
        RootStrategy.ALWAYS -> runCatching { rootObject.block() }.getOrElse { localObject.block() }
    }
}

@Throws(IOException::class)
fun <T, R> callRootable(
    path1: Path,
    path2: Path,
    isAttributeAccess: Boolean,
    localObject: T,
    rootObject: T,
    block: T.() -> R
): R {
    path1 as? RootablePath ?: throw IllegalArgumentException("$path1 is not a RootablePath")
    path2 as? RootablePath ?: throw IllegalArgumentException("$path2 is not a RootablePath")
    return when (rootStrategy) {
        RootStrategy.NEVER -> localObject.block()
        RootStrategy.AUTOMATIC -> if (path1.isRootRequired(isAttributeAccess) || path2.isRootRequired(isAttributeAccess)) {
            runCatching { rootObject.block() }.getOrElse { error -> runCatching { localObject.block() }.getOrElse { throw error } }
        } else {
            runCatching { localObject.block() }.getOrElse { error -> runCatching { rootObject.block() }.getOrElse { throw error } }
        }
        RootStrategy.ALWAYS -> runCatching { rootObject.block() }.getOrElse { localObject.block() }
    }
}
