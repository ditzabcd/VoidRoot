/*
 * Copyright (c) 2026 OpenManager
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.root

import android.content.Context
import android.content.pm.PackageManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** Detects the root implementation available to the app. Root access is provided by libsu. */
object SuperuserDetector {
    @Volatile
    var cachedStatus: SuperuserStatus? = null

    fun invalidateCache() {
        cachedStatus = null
        runCatching { LibSuFileServiceLauncher.resetCooldown() }
        runCatching {
            if (Shell.isAppGrantedRoot() != true) Shell.getCachedShell()?.close()
        }
    }

    enum class SuperuserType(val displayName: String, val iconRes: Int, val description: String) {
        KERNEL_SU("KernelSU", R.drawable.ic_root_kernelsu, "KernelSU superuser access"),
        KERNEL_SU_NEXT("KernelSU Next", R.drawable.ic_root_kernelsu_next, "KernelSU Next superuser access"),
        MAGISK("Magisk", R.drawable.ic_root_magisk, "Magisk superuser access"),
        MAGISK_DELTA("Magisk Delta (Kitsune)", R.drawable.ic_root_magisk_delta, "Magisk Delta / Kitsune superuser access"),
        APATCH("APatch", R.drawable.ic_root_apatch, "APatch superuser access"),
        BAKA_SU("Baka-SU", R.drawable.ic_root_bakasu, "Baka-SU superuser access"),
        DFROOT("DFRoot (Jailbreak)", R.drawable.ic_root_dfroot, "DFRoot superuser access"),
        GENERIC_ROOT("Superuser (su)", R.drawable.ic_root_generic, "Generic su superuser access"),
        NONE("No Superuser", R.drawable.ic_shield_locked, "Normal app permissions")
    }

    data class SuperuserStatus(
        val type: SuperuserType,
        val isRootGranted: Boolean,
        val isRootEnabledInSettings: Boolean = true,
        val hasDfRoot: Boolean = false,
        val suVersion: String? = null,
        val managerPackage: String? = null,
        val detectedBinaryPath: String? = null
    ) {
        val title: String
            get() = when {
                !isRootEnabledInSettings && type != SuperuserType.NONE -> "${type.displayName} (Disabled)"
                !isRootEnabledInSettings -> "Standard Mode (Root disabled)"
                isRootGranted -> "Superuser: ${type.displayName}"
                type != SuperuserType.NONE -> "${type.displayName} (Unauthorized)"
                hasDfRoot -> "DFRoot (Unauthorized)"
                else -> "Standard Mode (No Root)"
            }

        val subtitle: String
            get() = when {
                !isRootEnabledInSettings -> "Root request is disabled in Settings > Home"
                isRootGranted -> "Administrative privileges active for system operations"
                type != SuperuserType.NONE -> "Manager installed but permission not granted"
                hasDfRoot -> "DFRoot detected but permission is not granted"
                else -> "Standard storage and application permissions"
            }

        val statusTag: String
            get() = when {
                !isRootEnabledInSettings && type != SuperuserType.NONE -> "DISABLED"
                isRootGranted -> "ROOT"
                hasDfRoot -> "EXPLOIT"
                else -> "STANDARD"
            }
    }

    suspend fun detect(context: Context, forceRefresh: Boolean = false): SuperuserStatus =
        withContext(Dispatchers.IO) {
            if (forceRefresh) invalidateCache()
            cachedStatus?.takeUnless { forceRefresh }?.let { return@withContext it }

            val pm = context.packageManager
            val rootEnabled = runCatching { Settings.REQUEST_ROOT_PERMISSION.valueCompat }.getOrDefault(true)
            val hasDfRoot = detectDfRoot(pm)
            val suVersion = if (rootEnabled) getSuVersionFast() else null
            val rootGranted = rootEnabled && testRootExecutionSafe()
            val suAvailable = rootGranted || suVersion != null ||
                runCatching { LibSuFileServiceLauncher.isSuAvailable() }.getOrDefault(false)
            val (identified, managerPackage, binaryPath) =
                identifySuperuserType(pm, suVersion, suAvailable)
            val type = when {
                identified != SuperuserType.NONE -> identified
                hasDfRoot -> SuperuserType.DFROOT
                suGrantedOrAvailable(rootGranted, suAvailable) -> SuperuserType.GENERIC_ROOT
                else -> SuperuserType.NONE
            }
            SuperuserStatus(type, rootGranted, rootEnabled, hasDfRoot, suVersion, managerPackage, binaryPath)
                .also { cachedStatus = it }
        }

    private fun suGrantedOrAvailable(granted: Boolean, available: Boolean) = granted || available

    internal fun safeFileExists(path: String): Boolean = runCatching { File(path).exists() }.getOrDefault(false)

    internal fun identifySuperuserType(
        pm: PackageManager,
        suVersion: String?,
        isSuAvailable: Boolean = false
    ): Triple<SuperuserType, String?, String?> {
        val version = suVersion?.uppercase() ?: ""
        val hasKsuDriver = safeFileExists("/dev/kernelsu") || safeFileExists("/dev/ksunext")
        val hasKsuDir = safeFileExists("/data/adb/ksu")
        val hasKsuNextDir = safeFileExists("/data/adb/ksun")
        val hasKsud = safeFileExists("/system/bin/ksud") || safeFileExists("/data/adb/ksu/bin/ksud")
        if (version.contains("NEXT") || version.contains("RESUKISU") || hasKsuNextDir ||
            isPkgInstalled(pm, "com.resukisu.resukisu") || isPkgInstalled(pm, "org.kernelsu.next") ||
            isPkgInstalled(pm, "com.rifsxd.ksunext") || isPkgInstalled(pm, "org.tiann.kernelsu.next")) {
            val pkg = listOf(
                "com.resukisu.resukisu", "com.rifsxd.ksunext", "org.tiann.kernelsu.next", "org.kernelsu.next"
            ).firstOrNull { isPkgInstalled(pm, it) }
            return Triple(SuperuserType.KERNEL_SU_NEXT, pkg, "/data/adb/ksun")
        }
        if (hasKsuDriver || hasKsuDir || hasKsud || version.contains("KERNELSU") ||
            isPkgInstalled(pm, "me.weishu.kernelsu") || isPkgInstalled(pm, "org.kernelsu")) {
            val pkg = if (isPkgInstalled(pm, "org.kernelsu")) "org.kernelsu" else "me.weishu.kernelsu"
            return Triple(SuperuserType.KERNEL_SU, pkg, "/data/adb/ksu")
        }

        val hasApatch = safeFileExists("/dev/apatch") || safeFileExists("/data/adb/ap") ||
            safeFileExists("/system/bin/apd") || safeFileExists("/data/adb/ap/bin/apd")
        if (hasApatch || version.contains("APATCH") || version.contains("APD") ||
            isPkgInstalled(pm, "me.bmax.apatch")) {
            return Triple(SuperuserType.APATCH, "me.bmax.apatch", "/data/adb/ap")
        }
        if (safeFileExists("/data/adb/magisk/delta") || version.contains("DELTA") ||
            version.contains("KITSUNE") || isPkgInstalled(pm, "io.github.huskydg.magisk")) {
            return Triple(SuperuserType.MAGISK_DELTA, "io.github.huskydg.magisk", "/data/adb/magisk")
        }
        if (safeFileExists("/data/adb/magisk") || version.contains("MAGISK") ||
            isPkgInstalled(pm, "com.topjohnwu.magisk")) {
            return Triple(SuperuserType.MAGISK, "com.topjohnwu.magisk", "/data/adb/magisk")
        }
        if (safeFileExists("/data/adb/bakasu") || safeFileExists("/system/bin/bakasu") ||
            version.contains("BAKA") || isPkgInstalled(pm, "com.shatyuka.bakasu") ||
            isPkgInstalled(pm, "io.github.shatyuka.bakasu")) {
            return Triple(SuperuserType.BAKA_SU, "com.shatyuka.bakasu", "/data/adb/bakasu")
        }
        if (version.contains("DFROOT") || version.contains("DIRTYFLAG") || detectDfRoot(pm)) {
            return Triple(SuperuserType.DFROOT, "df.root", "/data/local/tmp/dfroot")
        }
        if (isSuAvailable || suVersion != null || safeFileExists("/system/bin/su") ||
            safeFileExists("/system/xbin/su") || safeFileExists("/sbin/su")) {
            val path = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su").firstOrNull(::safeFileExists) ?: "su"
            return Triple(SuperuserType.GENERIC_ROOT, null, path)
        }
        return Triple(SuperuserType.NONE, null, null)
    }

    fun detectDfRoot(pm: PackageManager? = null): Boolean {
        if (cachedStatus?.hasDfRoot == true || cachedStatus?.type == SuperuserType.DFROOT) return true
        val packages = listOf("df.root", "com.df.root", "org.df.root", "com.diabl0w.dfroot", "io.github.diabl0w.dfroot")
        if (pm != null && packages.any { isPkgInstalled(pm, it) }) return true
        val paths = listOf("/data/local/tmp/dfroot", "/data/local/tmp/dirtyflag", "/system/bin/dfroot", "/system/xbin/dfroot")
        return paths.any(::safeFileExists) || getSystemProperty("ro.boot.dirtyflag").let { it.isNotEmpty() && it != "0" }
    }

    fun isKernelSuDetected(pm: PackageManager? = null): Boolean {
        if (cachedStatus?.type == SuperuserType.KERNEL_SU || cachedStatus?.type == SuperuserType.KERNEL_SU_NEXT) return true
        return safeFileExists("/dev/kernelsu") || safeFileExists("/dev/ksunext") || safeFileExists("/data/adb/ksu") ||
            safeFileExists("/data/adb/ksun") || (pm != null && listOf(
            "me.weishu.kernelsu", "org.kernelsu", "com.resukisu.resukisu", "org.kernelsu.next", "com.rifsxd.ksunext"
        ).any { isPkgInstalled(pm, it) })
    }

    internal fun getSystemProperty(key: String): String = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        (clazz.getMethod("get", String::class.java).invoke(null, key) as? String)?.trim().orEmpty()
    }.getOrElse {
        runCatching {
            Runtime.getRuntime().exec(arrayOf("getprop", key)).inputStream.bufferedReader().readLine()?.trim().orEmpty()
        }.getOrDefault("")
    }

    internal fun isPkgInstalled(pm: PackageManager, packageName: String): Boolean =
        runCatching { pm.getPackageInfo(packageName, 0); true }.getOrDefault(false)

    private fun getSuVersionFast(): String? {
        for (command in listOf(arrayOf("su", "-v"), arrayOf("/system/bin/su", "-v"), arrayOf("/sbin/su", "-v"))) {
            try {
                val process = ProcessBuilder(*command).redirectErrorStream(true).start()
                if (process.waitFor(500, TimeUnit.MILLISECONDS) && process.exitValue() == 0) {
                    process.inputStream.bufferedReader().use { return it.readLine()?.trim()?.takeIf(String::isNotBlank) }
                }
                process.destroyForcibly()
            } catch (_: Throwable) {}
        }
        return null
    }

    private fun testRootExecutionSafe(): Boolean {
        if (runCatching { Shell.isAppGrantedRoot() == true }.getOrDefault(false)) return true
        return runCatching {
            val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                false
            } else {
                process.exitValue() == 0 && process.inputStream.bufferedReader().use { it.readText().contains("uid=0") }
            }
        }.getOrDefault(false)
    }
}
