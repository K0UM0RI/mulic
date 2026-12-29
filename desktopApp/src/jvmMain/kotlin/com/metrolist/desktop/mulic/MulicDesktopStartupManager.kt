/*
 * Mulic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.desktop.mulic

import com.metrolist.desktop.utils.AppLogger
import com.metrolist.desktop.utils.MINIMIZED_ARGUMENT
import com.metrolist.shared.utils.OsUtil
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Manages Windows startup registration under HKCU\Software\Microsoft\Windows\CurrentVersion\Run.
 */
object MulicDesktopStartupManager {
    private const val TAG = "StartupManager"
    private const val RUN_KEY = """HKCU\Software\Microsoft\Windows\CurrentVersion\Run"""
    private const val VALUE_NAME = "Mulic"
    private const val REG_TIMEOUT_SECONDS = 10L

    fun isSupported(): Boolean = OsUtil.isWindows && resolveExecutablePath() != null

    fun apply(
        launchAtStartup: Boolean,
        launchMinimizedToTray: Boolean,
    ): Boolean {
        if (!OsUtil.isWindows) return false
        return if (launchAtStartup) {
            val executable = resolveExecutablePath()
            if (executable == null) {
                AppLogger.warning(TAG, "Cannot enable launch at startup: packaged executable path not found")
                return false
            }
            val commandValue =
                if (launchMinimizedToTray) {
                    "\"$executable\" $MINIMIZED_ARGUMENT"
                } else {
                    "\"$executable\""
                }
            runRegCommand(
                listOf("reg.exe", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", commandValue, "/f"),
                action = "register startup entry",
            )
        } else {
            runRegCommand(
                listOf("reg.exe", "delete", RUN_KEY, "/v", VALUE_NAME, "/f"),
                action = "remove startup entry",
                allowNotFound = true,
            )
        }
    }

    internal fun resolveExecutablePath(): String? {
        val jpackagePath = System.getProperty("jpackage.app-path")?.takeIf(String::isNotBlank)
        if (jpackagePath != null && isPackagedExecutable(jpackagePath)) {
            return File(jpackagePath).absolutePath
        }
        val processCommand =
            runCatching {
                ProcessHandle
                    .current()
                    .info()
                    .command()
                    .orElse(null)
            }.getOrNull()
        if (processCommand != null && isPackagedExecutable(processCommand)) {
            return File(processCommand).absolutePath
        }
        return null
    }

    private fun isPackagedExecutable(path: String): Boolean {
        val file = File(path)
        if (!file.isFile) return false
        val name = file.name.lowercase()
        return name.endsWith(".exe") && name != "java.exe" && name != "javaw.exe"
    }

    private fun runRegCommand(
        command: List<String>,
        action: String,
        allowNotFound: Boolean = false,
    ): Boolean =
        runCatching {
            val process =
                ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val finished = process.waitFor(REG_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                AppLogger.warning(TAG, "Timed out trying to $action")
                return@runCatching false
            }
            val exitCode = process.exitValue()
            if (exitCode == 0) {
                AppLogger.info(TAG, "Successfully completed: $action")
                return@runCatching true
            }
            if (allowNotFound && output.contains("unable to find", ignoreCase = true)) {
                return@runCatching true
            }
            AppLogger.warning(TAG, "Failed to $action (exit=$exitCode): $output")
            false
        }.getOrElse { error ->
            AppLogger.warning(TAG, "Error trying to $action", error)
            false
        }
}
