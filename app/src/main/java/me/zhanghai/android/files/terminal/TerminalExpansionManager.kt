/*
 * Copyright (c) 2026 OpenManager
 * All Rights Reserved.
 */

package me.zhanghai.android.files.terminal

import me.zhanghai.android.files.util.localizedText
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import java.util.Locale
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.provider.root.DeadManProtectionManager
import me.zhanghai.android.files.terminal.tracer.ScriptTracerPreferences
import me.zhanghai.android.files.theme.custom.OpenManagerPalette
import me.zhanghai.android.files.util.createInstallPackageIntent

object TerminalExpansionManager {
    const val OM_TERMEX_PACKAGE = "com.y.om.termex"
    const val TERMEX_PACKAGE = "bin.mt.termex"
    private val SUPPORTED_PACKAGES = listOf(OM_TERMEX_PACKAGE, TERMEX_PACKAGE)
    const val GUARD_RC_NAME = "om_guard.sh"

    private const val EXTENDED_SYSTEM_PATH =
        "/system/bin:/system/xbin:/vendor/bin:/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/sbin:/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk"

    data class LaunchConfig(
        val executable: String,
        val cwd: String,
        val args: Array<String>,
        val env: Array<String>,
        val isTermex: Boolean,
        val isRoot: Boolean
    )

    fun resolveDeviceArchPair(): Pair<String, String> {
        val abi = Build.SUPPORTED_ABIS.firstOrNull()?.lowercase(Locale.US) ?: "arm64-v8a"
        return when {
            abi.contains("arm64") || abi.contains("aarch64") -> "arm64-v8a" to "aarch64"
            abi.contains("armeabi") || abi == "arm" -> "armeabi-v7a" to "arm"
            abi.contains("x86_64") -> "x86_64" to "x86_64"
            abi.contains("x86") || abi.contains("i686") -> "x86" to "i686"
            else -> "arm64-v8a" to "aarch64"
        }
    }

    fun getInstalledTermexPackage(context: Context = application): String? {
        for (pkg in SUPPORTED_PACKAGES) {
            try {
                context.packageManager.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun isTermexInstalled(context: Context = application): Boolean =
        getInstalledTermexPackage(context) != null

    fun getTermexVersion(context: Context = application): String? {
        val pkg = getInstalledTermexPackage(context) ?: return null
        return try {
            val info = context.packageManager.getPackageInfo(pkg, 0)
            val name = info.versionName ?: "3.10"
            val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64"
            "$name $abi"
        } catch (_: Exception) {
            null
        }
    }

    fun isRootAvailable(): Boolean {
        return try {
            me.zhanghai.android.files.provider.root.LibSuFileServiceLauncher.isSuAvailable() ||
                (com.topjohnwu.superuser.Shell.isAppGrantedRoot() == true)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Finds bash executable either from the extension native library dir or extracted in filesDir/termex/bin.
     */
    fun getBashExecutable(context: Context = application): File? {
        val pkg = getInstalledTermexPackage(context) ?: return null
        try {
            val pkgInfo = context.packageManager.getPackageInfo(pkg, 0)
            val nativeLibDir = pkgInfo.applicationInfo?.nativeLibraryDir ?: ""
            val apkPath = pkgInfo.applicationInfo?.sourceDir ?: ""

            val termexDir = File(context.filesDir, "termex")
            val binDir = File(termexDir, "bin").apply { mkdirs() }
            File(termexDir, "lib").apply { mkdirs() }

            // 1. Check native library directory (bash, libbash.so)
            val candidates = arrayOf(
                File(nativeLibDir, "libbash.so"),
                File(nativeLibDir, "bash")
            )
            for (cand in candidates) {
                if (cand.exists() && cand.canExecute()) {
                    return cand
                }
            }

            // 2. Check private termex/bin/bash
            val privateBash = File(binDir, "bash")
            if (privateBash.exists() && privateBash.canExecute() && privateBash.length() > 0) {
                return privateBash
            }

            // 3. Extract bash or libbash.so from extension APK if available
            if (apkPath.isNotEmpty() && File(apkPath).exists()) {
                extractTermexBinary(apkPath, "bash", privateBash)
                if (privateBash.exists() && privateBash.length() > 0) {
                    privateBash.setReadable(true, false)
                    privateBash.setExecutable(true, false)
                    return privateBash
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun isBashAvailable(context: Context = application): Boolean {
        return getBashExecutable(context) != null
    }

    /**
     * Ensures standalone command-line tools (such as apktool and bash) are deployed
     * in context.filesDir/bin and marked executable.
     */
    fun ensureBinTools(context: Context): File {
        val binDir = File(context.filesDir, "bin").apply { mkdirs() }

        // 1. Record application APK path for app_process CLASSPATH lookup
        val appApkPath = context.applicationInfo?.sourceDir ?: ""
        if (appApkPath.isNotEmpty() && File(appApkPath).exists()) {
            try {
                val apkPathFile = File(binDir, ".apk_path")
                if (!apkPathFile.exists() || apkPathFile.readText() != appApkPath) {
                    apkPathFile.writeText(appApkPath)
                }
            } catch (_: Throwable) {}
        }

        // 2. Deploy or update standalone 'apktool' CLI wrapper script
        val apktoolFile = File(binDir, "apktool")
        val apktoolContent = """
            #!/system/bin/sh
            # OpenManager Standalone Apktool CLI for Android (ART Native)
            BIN_DIR="${'$'}(cd "${'$'}(dirname "${'$'}0")" && pwd)"
            APK_PATH="${'$'}(cat "${'$'}BIN_DIR/.apk_path" 2>/dev/null)"
            if [ -z "${'$'}APK_PATH" ] || [ ! -f "${'$'}APK_PATH" ]; then
                APK_PATH="${'$'}(pm path ${context.packageName} 2>/dev/null | head -n 1 | cut -d: -f2)"
            fi
            if [ -z "${'$'}APK_PATH" ] || [ ! -f "${'$'}APK_PATH" ]; then
                APK_PATH="${'$'}(pm path me.zhanghai.android.files 2>/dev/null | head -n 1 | cut -d: -f2)"
            fi
            if [ -z "${'$'}APK_PATH" ] || [ ! -f "${'$'}APK_PATH" ]; then
                echo "Error: OpenManager APK not found on device." >&2
                exit 1
            fi
            export CLASSPATH="${'$'}APK_PATH"
            exec /system/bin/app_process /system/bin me.zhanghai.android.files.filelist.ApktoolCli "${'$'}@"
        """.trimIndent() + "\n"

        try {
            if (!apktoolFile.exists() || apktoolFile.readText() != apktoolContent) {
                apktoolFile.writeText(apktoolContent)
            }
            apktoolFile.setReadable(true, false)
            apktoolFile.setExecutable(true, false)
        } catch (_: Throwable) {}

        // 3. Aggressively purge any legacy files or scripts (rm, rmdir, om_tracer, bash, etc.) from binDir.
        // Android 10+ (targetSdk 29+) SELinux strictly blocks untrusted apps from executing
        // scripts or binaries from internal storage (app_data_file) via execve (W^X violation).
        // Only apktool and .apk_path are allowed in binDir. Any other file is deleted immediately.
        binDir.listFiles()?.forEach { file ->
            if (file.name != "apktool" && file.name != ".apk_path") {
                try {
                    file.setWritable(true, false)
                    val deleted = file.delete()
                    if (!deleted || file.exists()) {
                        try {
                            file.writeBytes(ByteArray(0))
                        } catch (_: Throwable) {}
                        val trashFile = File(binDir, ".trash_${System.currentTimeMillis()}_${file.name}")
                        file.renameTo(trashFile)
                        trashFile.delete()
                    }
                } catch (_: Throwable) {}
            }
        }
        // Root only for a legacy file the loop above could not delete: this ran on the main thread
        // for every new tab, and with su present but not granted yet it waited for the root prompt.
        val remaining = binDir.list()?.toSet() ?: emptySet()
        val leftovers = listOf("rm", "rmdir", "om_tracer").filter { it in remaining }
        if (leftovers.isNotEmpty() && isRootAvailable()) {
            try {
                com.topjohnwu.superuser.Shell.cmd(
                    "rm -f " + leftovers.joinToString(" ") { "'${binDir.absolutePath}/$it'" } + " 2>/dev/null || true"
                ).exec()
            } catch (_: Throwable) {}
        }

        return binDir
    }

    /** The tools of libom_box.so (native/om-box): each name is a link to it, it runs by argv[0]. */
    private val OM_BOX_TOOLS = listOf(
        "om-box", "base64", "cat", "egrep", "fgrep", "find", "grep", "head", "ls", "sha256sum",
        "stat", "tail", "tar", "unzstd", "xxd", "zstd", "zstdcat"
    )

    /**
     * Links every om-box tool name to nativeLibraryDir/libom_box.so in files/om-box/bin. The links
     * live in app data but point at the installed library, so SELinux lets them run (a copy would
     * not). The folder goes at the end of PATH: toybox keeps its tools, om-box adds what is missing
     * (zstd, xxd on old releases...) and `om-box <tool>` always reaches its own version.
     * The library moves with every update (/data/app/~~random/), so stale links are replaced.
     */
    fun ensureOmBox(context: Context): File? {
        val lib = File(context.applicationInfo?.nativeLibraryDir ?: return null, "libom_box.so")
        if (!lib.isFile) return null
        val dir = File(context.filesDir, "om-box/bin")
        if (!dir.isDirectory && !dir.mkdirs()) return null
        var linked = 0
        for (tool in OM_BOX_TOOLS) {
            val link = File(dir, tool)
            try {
                val current = try { android.system.Os.readlink(link.path) } catch (_: Throwable) { null }
                if (current != lib.path) {
                    link.delete()
                    android.system.Os.symlink(lib.path, link.path)
                }
                linked++
            } catch (e: Throwable) {
                android.util.Log.w("OMBox", "Could not link $tool: $e")
            }
        }
        if (me.zhanghai.android.files.BuildConfig.DEBUG) {
            android.util.Log.d("OMBox", "Linked $linked tools in ${dir.path} -> ${lib.path}")
        }
        return if (linked > 0) dir else null
    }

    private fun ensureShellInitScript(context: Context): File {
        val initFile = File(context.filesDir, "om_shell_rc.sh")
        try {
            val rcContent = """
                alias ll='ls -la'
                alias la='ls -A'
                alias l='ls -CF'
                alias cls='clear'
                alias ..='cd ..'
                alias ...='cd ../..'
                export LANG=en_US.UTF-8
                export COLORTERM=truecolor

                # Destructive-command guard (POSIX, shared with child sh): see om_guard.sh.
                [ -n "${'$'}OM_GUARD_RC" ] && [ -f "${'$'}OM_GUARD_RC" ] && . "${'$'}OM_GUARD_RC"

                if [ -n "${'$'}OM_TERMEX_NATIVE_DIR" ] && [ -d "${'$'}OM_TERMEX_NATIVE_DIR" ]; then
                    for _om_cmd in grep gawk sed find tar gzip bzip2 xz unzip curl diff patch nano; do
                        if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_${'$'}{_om_cmd}.so" ]; then
                            eval "${'$'}{_om_cmd}() { \"${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_${'$'}{_om_cmd}.so\" \"\${'$'}@\"; }"
                            export -f "${'$'}_om_cmd" 2>/dev/null || true
                        fi
                    done
                    if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_grep.so" ]; then
                        egrep() { "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_grep.so" -E "${'$'}@"; }
                        fgrep() { "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_grep.so" -F "${'$'}@"; }
                        export -f egrep fgrep 2>/dev/null || true
                    fi
                    if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_gawk.so" ]; then
                        awk() { "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_gawk.so" "${'$'}@"; }
                        export -f awk 2>/dev/null || true
                    fi
                    if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_gzip.so" ]; then
                        gunzip() { "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_gzip.so" -d "${'$'}@"; }
                        export -f gunzip 2>/dev/null || true
                    fi
                    if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_bzip2.so" ]; then
                        bunzip2() { "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_bzip2.so" -d "${'$'}@"; }
                        export -f bunzip2 2>/dev/null || true
                    fi
                    if [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_coreutils.so" ]; then
                        for _om_applet in head tail sort uniq wc cut tr base64 sha256sum md5sum realpath stat seq tee; do
                            eval "${'$'}{_om_applet}() { \"${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_coreutils.so\" --coreutils-prog=${'$'}{_om_applet} \"\${'$'}@\"; }"
                            export -f "${'$'}_om_applet" 2>/dev/null || true
                        done
                    fi
                    if [ -n "${'$'}PREFIX" ] && [ -f "${'$'}PREFIX/etc/bash.bashrc" ]; then
                        . "${'$'}PREFIX/etc/bash.bashrc" 2>/dev/null || true
                    fi
                fi

                # Termex replaces find with its native build above: keep it guarded.
                if [ -n "${'$'}OM_TERMEX_NATIVE_DIR" ] && [ -x "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_find.so" ]; then
                    find() {
                        case " ${'$'}* " in
                            *" -delete "*|*" -exec "*|*" -execdir "*|*" -ok "*) _om_guard find "${'$'}@" || return 1 ;;
                        esac
                        "${'$'}OM_TERMEX_NATIVE_DIR/libom_cmd_find.so" "${'$'}@"
                    }
                fi

                export -f _om_is_root _om_policy_on _om_guard _om_outside_user rm rmdir unlink find dd mv cp install chmod chown chgrp chcon ln truncate mount insmod modprobe rmmod busybox toybox mkfs mke2fs make_ext4fs wipefs blkdiscard flash_image 2>/dev/null || true
            """.trimIndent() + "\n"
            if (!initFile.exists() || initFile.readText() != rcContent) {
                initFile.writeText(rcContent)
                initFile.setReadable(true, false)
            }
            val guardFile = File(context.filesDir, GUARD_RC_NAME)
            val guardContent = """
                # OpenManager command guard: risky commands ask the app *before* running.
                # The app answers through ${'$'}OM_GUARD_DIR (see CommandGuardServer); nothing is printed unless
                # something is blocked. Without root Android already protects the system, so only recursive
                # deletions (which can wipe the user's own files) are looked at, and nothing else waits.
                # Asked once per shell (not exported: a root shell started from a user one must re-check).
                _om_is_root() {
                    [ "${'$'}{OM_GUARD_SIM_ROOT:-0}" = "1" ] && return 0
                    [ "${'$'}{_om_uid:=${'$'}(id -u 2>/dev/null || echo 0)}" = "0" ]
                }

                # The script's own deletion rule (Ask / Block): every deletion, and every copy, move or
                # truncate that replaces an existing file, is asked about, with or without root.
                _om_policy_on() {
                    case "${'$'}{OM_SCRIPT_POLICY:-}" in
                        BLOCK) return 0 ;;
                        # Without root "Ask" only asks about massive deletions (only the user's files are at stake).
                        ASK) _om_is_root; return ${'$'}? ;;
                    esac
                    return 1
                }

                _om_guard() {
                    [ "${'$'}{OM_GUARD_ON:-0}" = "1" ] && [ -n "${'$'}OM_GUARD_DIR" ] && [ -d "${'$'}OM_GUARD_DIR" ] || return 0
                    if ! _om_is_root && ! _om_policy_on; then
                        _om_c="${'$'}1"
                        case "${'$'}_om_c" in busybox|toybox) _om_c="${'$'}2" ;; esac
                        case "${'$'}_om_c" in
                            rm)
                                _om_r=0
                                for _om_a in "${'$'}@"; do
                                    case "${'$'}_om_a" in
                                        --) break ;;
                                        --recursive) _om_r=1 ;;
                                        --*) ;;
                                        -*[rR]*) _om_r=1 ;;
                                    esac
                                done
                                [ "${'$'}_om_r" = "1" ] || return 0 ;;
                            find) ;;
                            *) return 0 ;;
                        esac
                    fi
                    _om_id="${'$'}${'$'}_${'$'}{RANDOM:-0}_${'$'}(date +%s 2>/dev/null)"
                    printf '%s\0' "@om2" "${'$'}{OM_GUARD_SIM_ROOT:-0}" "${'$'}PWD" "${'$'}@" > "${'$'}OM_GUARD_DIR/.q_${'$'}_om_id" 2>/dev/null || return 0
                    command mv -f "${'$'}OM_GUARD_DIR/.q_${'$'}_om_id" "${'$'}OM_GUARD_DIR/req.${'$'}_om_id" 2>/dev/null || return 0
                    _om_t=0
                    while [ ! -f "${'$'}OM_GUARD_DIR/ans.${'$'}_om_id" ]; do
                        if [ "${'$'}_om_t" -ge 40 ] && [ -f "${'$'}OM_GUARD_DIR/req.${'$'}_om_id" ]; then
                            command rm -f "${'$'}OM_GUARD_DIR/req.${'$'}_om_id" 2>/dev/null
                            # Root and a script's own rule fail closed; otherwise only user files are at stake.
                            ! _om_is_root && ! _om_policy_on && return 0
                            echo "[OpenManager] Protection unavailable, blocked: ${'$'}*" >&2
                            return 1
                        fi
                        [ "${'$'}_om_t" -ge 2400 ] && break
                        sleep 0.05 2>/dev/null || sleep 1
                        _om_t=${'$'}((_om_t + 1))
                    done
                    _om_ans=${'$'}(cat "${'$'}OM_GUARD_DIR/ans.${'$'}_om_id" 2>/dev/null)
                    command rm -f "${'$'}OM_GUARD_DIR/ans.${'$'}_om_id" 2>/dev/null
                    case "${'$'}_om_ans" in
                        allow*) return 0 ;;
                    esac
                    echo "[OpenManager] Blocked: ${'$'}* -- ${'$'}{_om_ans#block }" >&2
                    return 1
                }

                # Root only: does this change reach outside the user's storage? (pure shell, no process started,
                # so copying files around /sdcard as root costs nothing).
                _om_outside_user() {
                    _om_is_root || return 1
                    case "${'$'}PWD" in /storage/*|/sdcard|/sdcard/*|/data/local/tmp|/data/local/tmp/*|/data/media/*) ;; *) return 0 ;; esac
                    for _om_a in "${'$'}@"; do
                        case "${'$'}_om_a" in
                            *..*) return 0 ;;
                            /storage/*|/sdcard/*|/data/local/tmp/*|/data/media/*) ;;
                            /*) return 0 ;;
                        esac
                    done
                    return 1
                }

                rm() { _om_guard rm "${'$'}@" || return 1; command rm "${'$'}@"; }
                rmdir() { _om_guard rmdir "${'$'}@" || return 1; command rmdir "${'$'}@"; }
                unlink() { _om_guard unlink "${'$'}@" || return 1; command unlink "${'$'}@"; }
                find() {
                    case " ${'$'}* " in
                        *" -delete "*|*" -exec "*|*" -execdir "*|*" -ok "*) _om_guard find "${'$'}@" || return 1 ;;
                    esac
                    command find "${'$'}@"
                }
                dd() {
                    case " ${'$'}* " in
                        *" of=/dev/"*) _om_guard dd "${'$'}@" || return 1 ;;
                        *" of="*) if _om_policy_on; then _om_guard dd "${'$'}@" || return 1; fi ;;
                    esac
                    command dd "${'$'}@"
                }
                mv() { if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard mv "${'$'}@" || return 1; fi; command mv "${'$'}@"; }
                cp() { if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard cp "${'$'}@" || return 1; fi; command cp "${'$'}@"; }
                install() { if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard install "${'$'}@" || return 1; fi; command install "${'$'}@"; }
                chmod() { if _om_outside_user "${'$'}@"; then _om_guard chmod "${'$'}@" || return 1; fi; command chmod "${'$'}@"; }
                chown() { if _om_outside_user "${'$'}@"; then _om_guard chown "${'$'}@" || return 1; fi; command chown "${'$'}@"; }
                chgrp() { if _om_outside_user "${'$'}@"; then _om_guard chgrp "${'$'}@" || return 1; fi; command chgrp "${'$'}@"; }
                chcon() { if _om_outside_user "${'$'}@"; then _om_guard chcon "${'$'}@" || return 1; fi; command chcon "${'$'}@"; }
                ln() { if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard ln "${'$'}@" || return 1; fi; command ln "${'$'}@"; }
                truncate() { if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard truncate "${'$'}@" || return 1; fi; command truncate "${'$'}@"; }
                mount() { if _om_is_root && [ ${'$'}# -gt 0 ]; then _om_guard mount "${'$'}@" || return 1; fi; command mount "${'$'}@"; }
                insmod() { if _om_is_root; then _om_guard insmod "${'$'}@" || return 1; fi; command insmod "${'$'}@"; }
                modprobe() { if _om_is_root; then _om_guard modprobe "${'$'}@" || return 1; fi; command modprobe "${'$'}@"; }
                rmmod() { if _om_is_root; then _om_guard rmmod "${'$'}@" || return 1; fi; command rmmod "${'$'}@"; }
                busybox() {
                    case "${'$'}1" in
                        rm|rmdir|unlink|find|dd|mkfs*|mke2fs|wipefs|blkdiscard) _om_guard busybox "${'$'}@" || return 1 ;;
                        mv|cp|install|ln|truncate)
                            if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard busybox "${'$'}@" || return 1; fi ;;
                        chmod|chown|chgrp|chcon)
                            if _om_outside_user "${'$'}@"; then _om_guard busybox "${'$'}@" || return 1; fi ;;
                        mount|insmod|modprobe|rmmod)
                            if _om_is_root; then _om_guard busybox "${'$'}@" || return 1; fi ;;
                    esac
                    command busybox "${'$'}@"
                }
                toybox() {
                    case "${'$'}1" in
                        rm|rmdir|unlink|find|dd|mkfs*|mke2fs|wipefs|blkdiscard) _om_guard toybox "${'$'}@" || return 1 ;;
                        mv|cp|install|ln|truncate)
                            if _om_outside_user "${'$'}@" || _om_policy_on; then _om_guard toybox "${'$'}@" || return 1; fi ;;
                        chmod|chown|chgrp|chcon)
                            if _om_outside_user "${'$'}@"; then _om_guard toybox "${'$'}@" || return 1; fi ;;
                        mount|insmod|modprobe|rmmod)
                            if _om_is_root; then _om_guard toybox "${'$'}@" || return 1; fi ;;
                    esac
                    command toybox "${'$'}@"
                }
                mkfs() { _om_guard mkfs "${'$'}@" || return 1; command mkfs "${'$'}@"; }
                mke2fs() { _om_guard mke2fs "${'$'}@" || return 1; command mke2fs "${'$'}@"; }
                make_ext4fs() { _om_guard make_ext4fs "${'$'}@" || return 1; command make_ext4fs "${'$'}@"; }
                wipefs() { _om_guard wipefs "${'$'}@" || return 1; command wipefs "${'$'}@"; }
                blkdiscard() { _om_guard blkdiscard "${'$'}@" || return 1; command blkdiscard "${'$'}@"; }
                flash_image() { _om_guard flash_image "${'$'}@" || return 1; command flash_image "${'$'}@"; }

                # Android's sh (mksh) ignores ${'$'}ENV when running a script, so "sh script.sh" would start
                # unguarded: load the guard first, then run the script in that shell.
                sh() {
                    if [ "${'$'}{OM_GUARD_ON:-0}" != "1" ] || [ -z "${'$'}OM_GUARD_RC" ]; then command sh "${'$'}@"; return; fi
                    case "${'$'}1" in
                        -c) shift; export _OM_C="${'$'}1"; shift
                            command sh -c '. "${'$'}OM_GUARD_RC" 2>/dev/null; eval "${'$'}_OM_C"' "${'$'}@" ;;
                        # Code from a pipe ("printf 'rm x' | sh -s"): read it, then run it guarded.
                        ""|-s) if [ -t 0 ]; then command sh "${'$'}@"; else
                                [ "${'$'}1" = "-s" ] && shift
                                export _OM_C="${'$'}(cat)"
                                command sh -c '. "${'$'}OM_GUARD_RC" 2>/dev/null; eval "${'$'}_OM_C"' sh "${'$'}@"
                            fi ;;
                        -*) command sh "${'$'}@" ;;
                        */*) command sh -c '. "${'$'}OM_GUARD_RC" 2>/dev/null; . "${'$'}0"' "${'$'}@" ;;
                        *) command sh -c '. "${'$'}OM_GUARD_RC" 2>/dev/null; . "./${'$'}0"' "${'$'}@" ;;
                    esac
                }
            """.trimIndent() + "\n"
            if (!guardFile.exists() || guardFile.readText() != guardContent) {
                guardFile.writeText(guardContent)
                guardFile.setReadable(true, false)
            }
        } catch (_: Throwable) {}
        return initFile
    }

    fun prepareLaunchConfig(
        context: Context,
        forceRoot: Boolean? = null,
        forceTermex: Boolean? = null,
        overrideCwd: String? = null,
        initialCommand: String? = null,
        activeScriptPath: String? = null
    ): LaunchConfig {
        val initScript = ensureShellInitScript(context)
        val tracerEnabled = ScriptTracerPreferences.isTracerEnabled(context, activeScriptPath)
        val deletionPolicy = ScriptTracerPreferences.getDeletionPolicy(context, activeScriptPath)
        val deadManActive = DeadManProtectionManager.isDeadManProtectionActive(context)
        val dfrootActive = DeadManProtectionManager.isDfrootProtectionActive(context)
        // Always on: without root it only looks at recursive deletions (massive ones ask), with root
        // Dead Man / DFRoot / the script's policy decide. Everything else returns in the shell.
        val guardOn = true
        val guardDir = me.zhanghai.android.files.terminal.tracer.CommandGuardServer.ensureStarted(context)
        me.zhanghai.android.files.terminal.tracer.CommandGuardServer.onNewSession()
        val guardRc = File(context.filesDir, GUARD_RC_NAME).absolutePath
        // Also exported inside the command line: su implementations may drop the environment.
        // ASK / BLOCK: the shell guard asks about every deletion and replaced file (see _om_policy_on).
        val scriptPolicy = when (ScriptTracerPreferences.scriptRule(context, activeScriptPath)) {
            ScriptTracerPreferences.DeletionPolicy.ASK -> "ASK"
            ScriptTracerPreferences.DeletionPolicy.BLOCK_ALL -> "BLOCK"
            ScriptTracerPreferences.DeletionPolicy.ALLOW_ALL -> "ALLOW"
            null -> "DEFAULT"
        }
        val guardExports = "export OM_GUARD_ON=${if (guardOn) 1 else 0} " +
            "OM_GUARD_DIR='${guardDir.absolutePath}' OM_GUARD_RC='$guardRc' OM_SCRIPT_POLICY=$scriptPolicy; "
        val tracerEnv = arrayOf(
            "OM_GUARD_ON=" + (if (guardOn) "1" else "0"),
            "OM_GUARD_DIR=" + guardDir.absolutePath,
            "OM_GUARD_RC=" + guardRc,
            "OM_SCRIPT_POLICY=" + scriptPolicy,
            "OM_TRACER_DISABLED=" + (if (tracerEnabled) "0" else "1"),
            "OM_DELETION_POLICY=" + deletionPolicy.name,
            "OM_ACTIVE_SCRIPT_PATH=" + (activeScriptPath ?: ""),
            "OM_DEAD_MAN_ACTIVE=" + (if (deadManActive) "1" else "0"),
            "BASH_ENV=" + initScript.absolutePath,
            "ENV=" + initScript.absolutePath
        )
        val asRoot = forceRoot ?: TerminalSettings.isRootSession(context)
        val useTermex = forceTermex ?: (isTermexInstalled(context) && !asRoot)
        val targetCwd = overrideCwd ?: TerminalSettings.getStartPath(context)
        val validCwd = if (File(targetCwd).isDirectory) targetCwd else "/storage/emulated/0"
        val escapedCwd = validCwd.replace("'", "'\\''")
        val histFile = File(context.filesDir, ".om_shell_history").absolutePath
        val binDir = ensureBinTools(context)
        val omBoxPath = ensureOmBox(context)?.let { ":${it.absolutePath}" } ?: ""

        val shellCmd = if (initialCommand != null) {
            "$guardExports. '${initScript.absolutePath}' 2>/dev/null; cd '$escapedCwd' && ($initialCommand); _mt_status=\$?; exit \$_mt_status"
        } else null

        if (asRoot && isRootAvailable()) {
            val env = arrayOf(
                "TERM=xterm-256color",
                "COLORTERM=truecolor",
                "LANG=en_US.UTF-8",
                "HOME=$validCwd",
                "TMPDIR=${context.cacheDir.absolutePath}",
                "HISTFILE=$histFile",
                "ENV=${initScript.absolutePath}",
                "PATH=$EXTENDED_SYSTEM_PATH:${binDir.absolutePath}$omBoxPath"
            ) + tracerEnv
            val args = if (shellCmd != null) {
                arrayOf("su", "-c", shellCmd)
            } else {
                // Interactive root shell that still loads the rc (and the guard) through ENV.
                arrayOf("su", "-c", "${guardExports}export ENV='${initScript.absolutePath}'; exec /system/bin/sh -i")
            }
            return LaunchConfig(
                executable = "su",
                cwd = validCwd,
                args = args,
                env = env,
                isTermex = false,
                isRoot = true
            )
        }

        val installedPkg = getInstalledTermexPackage(context)
        if (useTermex && installedPkg != null) {
            try {
                val pkgInfo = context.packageManager.getPackageInfo(installedPkg, 0)
                val nativeLibDir = pkgInfo.applicationInfo?.nativeLibraryDir ?: ""
                val apkPath = pkgInfo.applicationInfo?.sourceDir ?: ""

                val termexDir = File(context.filesDir, "termex")
                val libDir = File(termexDir, "lib")
                libDir.mkdirs()

                if (installedPkg == TERMEX_PACKAGE) {
                    // Legacy bin.mt.termex auxiliary libraries live under lib/<abi>/lib/
                    val marker = File(libDir, "libandroid-support.so")
                    if (!marker.exists() || marker.length() == 0L) {
                        extractTermexAuxLibraries(apkPath, libDir, termexDir)
                    }
                } else {
                    val bashrcMarker = File(termexDir, "etc/bash.bashrc")
                    if (!bashrcMarker.exists()) {
                        extractTermexAuxLibraries(apkPath, libDir, termexDir)
                    }
                }

                val bashBin = getBashExecutable(context)
                if (bashBin != null && bashBin.exists()) {
                    val prompt = "\$([ \$? == 0 ] && echo '\\[\\e[1;32m\\]' || echo '\\[\\e[1;31m\\]')\$([ \$UID == 0 ] && echo '#' || echo '➜') \\[\\e[1;36m\\]\\w\\[\\e[m\\] "
                    val env = arrayOf(
                        "PREFIX=${termexDir.absolutePath}",
                        "LD_LIBRARY_PATH=$nativeLibDir:${libDir.absolutePath}",
                        "OM_TERMEX_NATIVE_DIR=$nativeLibDir",
                        "PATH=$nativeLibDir:$EXTENDED_SYSTEM_PATH:${binDir.absolutePath}$omBoxPath",
                        "SHELL=${bashBin.absolutePath}",
                        "TERM=xterm-256color",
                        "COLORTERM=truecolor",
                        "LANG=en_US.UTF-8",
                        "HOME=$validCwd",
                        "TMPDIR=${context.cacheDir.absolutePath}",
                        "HISTFILE=$histFile",
                        "ENV=${initScript.absolutePath}",
                        "PS1=$prompt"
                    ) + tracerEnv
                    val args = if (shellCmd != null) {
                        arrayOf("bash", "--norc", "-c", shellCmd)
                    } else {
                        arrayOf("bash", "--rcfile", initScript.absolutePath, "-i")
                    }
                    return LaunchConfig(
                        executable = bashBin.absolutePath,
                        cwd = validCwd,
                        args = args,
                        env = env,
                        isTermex = true,
                        isRoot = false
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Standard Android shell fallback (mksh / sh)
        val env = arrayOf(
            "PATH=$EXTENDED_SYSTEM_PATH:${binDir.absolutePath}$omBoxPath",
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=en_US.UTF-8",
            "HOME=$validCwd",
            "TMPDIR=${context.cacheDir.absolutePath}",
            "HISTFILE=$histFile",
            "ENV=${initScript.absolutePath}",
            "PS1=➜ \${PWD##*/} \$ "
        ) + tracerEnv
        val args = if (shellCmd != null) {
            arrayOf("sh", "-c", shellCmd)
        } else {
            arrayOf("sh", "-i")
        }
        return LaunchConfig(
            executable = "/system/bin/sh",
            cwd = validCwd,
            args = args,
            env = env,
            isTermex = false,
            isRoot = false
        )
    }

    private fun extractTermexAuxLibraries(apkPath: String, libDir: File, termexDir: File) {
        if (apkPath.isEmpty() || !File(apkPath).exists()) return
        try {
            ZipFile(File(apkPath)).use { zip ->
                val entries = zip.entries()
                val isArm64 = Build.SUPPORTED_ABIS.any { it.contains("arm64") }
                val targetPrefix = if (isArm64) "lib/arm64-v8a/lib/" else "lib/armeabi-v7a/lib/"

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name.startsWith(targetPrefix)) {
                        var fileName = entry.name.substring(targetPrefix.length)
                        if (fileName.contains("/")) {
                            fileName = fileName.substringAfterLast("/")
                        }
                        if (fileName.endsWith(".rename")) {
                            fileName = fileName.removeSuffix(".rename")
                        } else if (fileName.endsWith(".link")) {
                            fileName = fileName.removeSuffix(".link")
                        }
                        val outFile = File(libDir, fileName)
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(outFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        outFile.setReadable(true, false)
                        outFile.setExecutable(true, false)
                    } else if (entry.name == "assets/etc/bash.bashrc") {
                        val etcDir = File(termexDir, "etc")
                        etcDir.mkdirs()
                        val rcFile = File(etcDir, "bash.bashrc")
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(rcFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun extractTermexBinary(apkPath: String, binaryName: String, destinationFile: File) {
        try {
            ZipFile(File(apkPath)).use { zip ->
                val entries = zip.entries()
                val isArm64 = Build.SUPPORTED_ABIS.any { it.contains("arm64") }
                val targetAbi = if (isArm64) "arm64-v8a" else "armeabi-v7a"

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    if (name.contains(targetAbi) && (name.endsWith("/$binaryName") || name.endsWith("/lib$binaryName.so"))) {
                        destinationFile.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(destinationFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        destinationFile.setReadable(true, false)
                        destinationFile.setExecutable(true, false)
                        return
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Scans storage for any existing Termex / Linux extension APK.
     */
    fun findLocalTermexApk(context: Context = application): File? {
        val searchDirs = listOfNotNull(
            File("/storage/emulated/0/Download"),
            File("/storage/emulated/0/Downloads"),
            File("/sdcard/Download"),
            File("/sdcard/Downloads"),
            context.getExternalFilesDir(null),
            File("/sdcard")
        )

        for (dir in searchDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val found = dir.listFiles { f ->
                f.isFile && f.extension.equals("apk", ignoreCase = true) &&
                    (f.name.contains("termex", ignoreCase = true) ||
                        f.name.contains("mterm", ignoreCase = true))
            }?.firstOrNull()
            if (found != null && found.length() > 0) {
                return found
            }
        }
        return null
    }

    /**
     * Launches system PackageInstaller via OpenManager's custom FileProvider.
     */
    fun installApkFile(activity: Activity, apkFile: File): Boolean {
        return try {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Paths.get(apkFile.absolutePath).fileProviderUri
            } else {
                Uri.fromFile(apkFile)
            }
            val intent = uri.createInstallPackageIntent()
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(intent)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(
                activity,
                activity.getString(R.string.om_termex_installer_error_format, e.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
            false
        }
    }

    /** Shows the local extension APK, if present, for explicit system-installer handoff. */
    fun showExpansionInstallerDialog(activity: Activity, onInstalled: (() -> Unit)? = null) {
        val density = activity.resources.displayMetrics.density
        val palette = OpenManagerPalette.from(activity)
        val localApk = findLocalTermexApk(activity)

        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padH = (24 * density).toInt()
            val padTop = (12 * density).toInt()
            val padBottom = (4 * density).toInt()
            setPadding(padH, padTop, padH, padBottom)
        }

        val tvDesc = TextView(activity).apply {
            text = activity.getString(R.string.om_termex_dialog_desc)
            setTextColor(palette.textSecondary)
            textSize = 14f
        }
        layout.addView(tvDesc)

        var dialogRef: AlertDialog? = null
        if (localApk != null) {
            val mb = String.format(Locale.US, "%.1f", localApk.length() / (1024.0 * 1024.0))
            val btnLocal = Button(activity).apply {
                text = activity.getString(R.string.om_termex_install_local_format, localApk.name, mb)
                setBackgroundColor(palette.accentColor)
                setTextColor(palette.onAccentColor)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = (16 * density).toInt()
                layoutParams = lp
                setOnClickListener {
                    dialogRef?.dismiss()
                    if (installApkFile(activity, localApk)) {
                        // This only confirms that Android's installer was opened, not that the
                        // user accepted or completed installation.
                        onInstalled?.invoke()
                    }
                }
            }
            layout.addView(btnLocal)
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.om_termex_dialog_title)
            .setView(layout)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialogRef = dialog
        dialog.show()
    }

}
