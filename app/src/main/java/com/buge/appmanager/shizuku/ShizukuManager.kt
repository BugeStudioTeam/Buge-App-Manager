// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.shizuku

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.buge.appmanager.adb.AdbShellClient
import com.buge.appmanager.dhizuku.DhizukuManager
import com.buge.appmanager.root.RootManager
import com.buge.appmanager.util.AppGlobals
import com.buge.appmanager.util.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

object ShizukuManager {
    private const val TAG = "ShizukuManager"
    private const val REQUEST_CODE = 1001

    private const val KEY_ASSISTANT = "assistant"
    private const val KEY_VOICE_INTERACTION = "voice_interaction_service"
    private const val ASSIST_LAUNCH_WINDOW_MS = 2000L

    private val SHELL_METACHARS = Regex("""[;|&`$()><\n\r\t'"]""")

    private fun isSafeShellArg(arg: String, label: String): Boolean {
        return if (SHELL_METACHARS.containsMatchIn(arg)) {
            Log.w(TAG, "Rejected unsafe $label containing shell metacharacters")
            false
        } else {
            true
        }
    }

    fun isShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            Log.w(TAG, "Shizuku not available: ${e.message}")
            false
        }
    }

    fun hasShizukuPermission(): Boolean {
        return try {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error checking Shizuku permission: ${e.message}")
            false
        }
    }

    fun requestShizukuPermission() {
        try {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting Shizuku permission: ${e.message}")
        }
    }

    fun isRootMode(): Boolean {
        return try {
            PreferencesManager.getAuthMode(AppGlobals.applicationContext) == PreferencesManager.AUTH_MODE_ROOT
        } catch (e: Exception) {
            Log.w(TAG, "Error reading auth mode: ${e.message}")
            false
        }
    }

    fun isDhizukuMode(): Boolean {
        return try {
            PreferencesManager.getAuthMode(AppGlobals.applicationContext) == PreferencesManager.AUTH_MODE_DHIZUKU
        } catch (e: Exception) {
            Log.w(TAG, "Error reading auth mode: ${e.message}")
            false
        }
    }

    fun isShizukuMode(): Boolean {
        return try {
            PreferencesManager.getAuthMode(AppGlobals.applicationContext) == PreferencesManager.AUTH_MODE_SHIZUKU
        } catch (e: Exception) {
            Log.w(TAG, "Error reading auth mode: ${e.message}")
            false
        }
    }

    fun isAdbCommandMode(): Boolean {
        return try {
            PreferencesManager.getAuthMode(AppGlobals.applicationContext) == PreferencesManager.AUTH_MODE_ADB_COMMAND
        } catch (e: Exception) {
            Log.w(TAG, "Error reading auth mode: ${e.message}")
            false
        }
    }

    fun isAdbCommandAvailable(): Boolean {
        return try {
            AdbShellClient.isServiceRunning(AppGlobals.applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "Error checking adb command service: ${e.message}")
            false
        }
    }

    private fun getRootSuPath(): String {
        return try {
            PreferencesManager.getRootSuPath(AppGlobals.applicationContext)
        } catch (e: Exception) {
            PreferencesManager.DEFAULT_SU_PATH
        }
    }

    fun isRootAvailable(): Boolean {
        return try {
            RootManager.isSuBinaryAvailable(getRootSuPath())
        } catch (e: Exception) {
            Log.w(TAG, "Error checking root availability: ${e.message}")
            false
        }
    }

    fun isDhizukuAuthorized(): Boolean {
        return try {
            DhizukuManager.isDhizukuAuthorized()
        } catch (e: Exception) {
            Log.w(TAG, "Error checking Dhizuku authorization: ${e.message}")
            false
        }
    }

    fun isAuthorized(): Boolean {
        return when {
            isRootMode() -> isRootAvailable()
            isDhizukuMode() -> isDhizukuAuthorized()
            isAdbCommandMode() -> isAdbCommandAvailable()
            else -> isShizukuAvailable() && hasShizukuPermission()
        }
    }

    fun requestAuthorization() {
        when {
            isRootMode() -> {
            }
            isDhizukuMode() -> {
                DhizukuManager.requestDhizukuPermission()
            }
            isAdbCommandMode() -> {
            }
            else -> {
                requestShizukuPermission()
            }
        }
    }

    fun ensureDhizukuBound() {
        try {
            if (isDhizukuMode()) {
                DhizukuManager.init(AppGlobals.applicationContext)
            }
        } catch (e: Exception) {
            Log.w(TAG, "ensureDhizukuBound error: ${e.message}")
        }
    }

    suspend fun executeCommand(command: String): ShizukuResult {
        return when {
            isRootMode() -> RootManager.executeCommand(command, getRootSuPath())
            isDhizukuMode() -> {
                val result = DhizukuManager.executeCommand(command)
                ShizukuResult(result.success, result.output, result.error)
            }
            isAdbCommandMode() -> withContext(Dispatchers.IO) {
                AdbShellClient.execute(AppGlobals.applicationContext, command)
            }
            else -> executeViaShizuku(command)
        }
    }

    private suspend fun executeViaShizuku(command: String): ShizukuResult = withContext(Dispatchers.IO) {
        if (!isShizukuAvailable()) {
            return@withContext ShizukuResult(false, "", "Shizuku is not running")
        }
        if (!hasShizukuPermission()) {
            return@withContext ShizukuResult(false, "", "Shizuku permission not granted")
        }
        try {
            val newProcessMethod: Method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            newProcessMethod.isAccessible = true

            val process = newProcessMethod.invoke(
                null, arrayOf("sh", "-c", command), null, null
            ) as Process

            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val error = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
            val exitCode = process.waitFor()

            if (exitCode == 0) {
                ShizukuResult(true, output.trim(), "")
            } else {
                ShizukuResult(false, output.trim(), error.trim().ifEmpty { "Exit code: $exitCode" })
            }
        } catch (e: Exception) {
            Log.e(TAG, "Command execution failed: ${e.message}", e)
            ShizukuResult(false, "", "Exception: ${e.message ?: "Unknown error"}")
        }
    }

    suspend fun getAllWriteSettingsStatus(): Map<String, Boolean> = withContext(Dispatchers.IO) {
        val result = mutableMapOf<String, Boolean>()
        val packagesResult = executeCommand("pm list packages | cut -d':' -f2")
        if (packagesResult.success) {
            val packages = packagesResult.output.lines().filter { it.isNotEmpty() }
            for (pkg in packages) {
                val status = getWriteSettingsStatus(pkg)
                if (status != null) {
                    result[pkg] = status
                }
            }
        }
        result
    }

    suspend fun grantPermission(packageName: String, permission: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                val success = DhizukuManager.setPermissionState(packageName, permission, true)
                if (success) ShizukuResult(true, "", "")
                else ShizukuResult(false, "", "Dhizuku setPermissionGrantState failed")
            }
        }

        return when (permission) {
            "android.permission.WRITE_SETTINGS" -> {
                executeCommand("appops set $packageName WRITE_SETTINGS allow")
            }
            "android.permission.SYSTEM_ALERT_WINDOW" -> {
                executeCommand("appops set $packageName SYSTEM_ALERT_WINDOW allow")
            }
            "android.permission.REQUEST_INSTALL_PACKAGES" -> {
                executeCommand("appops set $packageName REQUEST_INSTALL_PACKAGES allow")
            }
            "android.permission.VIBRATE" -> {
                executeCommand("appops set $packageName VIBRATE allow")
            }
            "android.permission.READ_CLIPBOARD" -> {
                executeCommand("appops set $packageName READ_CLIPBOARD allow")
            }
            "android.permission.MANAGE_EXTERNAL_STORAGE" -> {
                grantManageExternalStorage(packageName)
            }
            else -> {
                executeCommand("pm grant $packageName $permission")
            }
        }
    }

    suspend fun revokePermission(packageName: String, permission: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                val success = DhizukuManager.setPermissionState(packageName, permission, false)
                if (success) ShizukuResult(true, "", "")
                else ShizukuResult(false, "", "Dhizuku setPermissionGrantState failed")
            }
        }

        return when (permission) {
            "android.permission.WRITE_SETTINGS" -> {
                executeCommand("appops set $packageName WRITE_SETTINGS deny")
            }
            "android.permission.SYSTEM_ALERT_WINDOW" -> {
                executeCommand("appops set $packageName SYSTEM_ALERT_WINDOW deny")
            }
            "android.permission.REQUEST_INSTALL_PACKAGES" -> {
                executeCommand("appops set $packageName REQUEST_INSTALL_PACKAGES deny")
            }
            "android.permission.VIBRATE" -> {
                executeCommand("appops set $packageName VIBRATE ignore")
            }
            "android.permission.READ_CLIPBOARD" -> {
                executeCommand("appops set $packageName READ_CLIPBOARD ignore")
            }
            "android.permission.MANAGE_EXTERNAL_STORAGE" -> {
                revokeManageExternalStorage(packageName)
            }
            else -> {
                executeCommand("pm revoke $packageName $permission")
            }
        }
    }

    private suspend fun grantManageExternalStorage(packageName: String): ShizukuResult {
        val result = executeCommand("appops set $packageName MANAGE_EXTERNAL_STORAGE allow")
        if (result.success) {
            executeCommand("cmd appops set $packageName MANAGE_EXTERNAL_STORAGE allow")
        }
        return result
    }

    private suspend fun revokeManageExternalStorage(packageName: String): ShizukuResult {
        val result = executeCommand("appops set $packageName MANAGE_EXTERNAL_STORAGE deny")
        if (result.success) {
            executeCommand("cmd appops set $packageName MANAGE_EXTERNAL_STORAGE deny")
        }
        return result
    }

    suspend fun getManageExternalStorageStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName MANAGE_EXTERNAL_STORAGE")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking MANAGE_EXTERNAL_STORAGE: ${e.message}")
            null
        }
    }

    suspend fun getWriteSettingsStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName WRITE_SETTINGS")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking WRITE_SETTINGS: ${e.message}")
            null
        }
    }

    suspend fun getOverlayStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName SYSTEM_ALERT_WINDOW")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking SYSTEM_ALERT_WINDOW: ${e.message}")
            null
        }
    }

    suspend fun getInstallUnknownAppsStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName REQUEST_INSTALL_PACKAGES")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking REQUEST_INSTALL_PACKAGES: ${e.message}")
            null
        }
    }

    suspend fun getVibrateStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName VIBRATE")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("ignore") -> false
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking VIBRATE: ${e.message}")
            null
        }
    }

    suspend fun getReadClipboardStatus(packageName: String): Boolean? {
        return try {
            val result = executeCommand("appops get $packageName READ_CLIPBOARD")
            if (result.success) {
                when {
                    result.output.contains("allow") -> true
                    result.output.contains("ignore") -> false
                    result.output.contains("deny") -> false
                    else -> null
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking READ_CLIPBOARD: ${e.message}")
            null
        }
    }

    suspend fun forceStop(packageName: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                DhizukuManager.forceStopApp(packageName)
            }
        }

        return executeCommand("am force-stop $packageName")
    }

    suspend fun clearData(packageName: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                DhizukuManager.clearAppUserData(packageName)
            }
        }

        return executeCommand("pm clear $packageName")
    }

    suspend fun disableApp(packageName: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                DhizukuManager.setApplicationEnabled(packageName, false)
            }
        }

        return executeCommand("pm disable-user --user 0 $packageName")
    }

    suspend fun enableApp(packageName: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                DhizukuManager.setApplicationEnabled(packageName, true)
            }
        }

        return executeCommand("pm enable $packageName")
    }

    suspend fun uninstallApp(packageName: String): ShizukuResult {
        if (!isSafeShellArg(packageName, "packageName")) {
            return ShizukuResult(false, "", "Unsafe package name")
        }

        if (isDhizukuMode()) {
            return withContext(Dispatchers.IO) {
                DhizukuManager.uninstallApp(packageName)
            }
        }

        return executeCommand("pm uninstall --user 0 $packageName")
    }

    suspend fun launchUnexportedViaShizuku(packageName: String, className: String): ShizukuResult {
        if (!isShizukuAvailable()) {
            return ShizukuResult(false, "", "Shizuku is not running")
        }
        if (!hasShizukuPermission()) {
            return ShizukuResult(false, "", "Shizuku permission not granted")
        }

        val context = AppGlobals.applicationContext
        var needsRestore = false
        try {
            if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
                val grant = executeViaShizuku("pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                if (!grant.success) {
                    return ShizukuResult(false, "", "Failed to grant WRITE_SECURE_SETTINGS: ${grant.error.ifBlank { "unknown error" }}")
                }
            }

            val resolver = context.contentResolver
            val originalAssistant = Settings.Secure.getString(resolver, KEY_ASSISTANT)
            val originalVoiceInteraction = Settings.Secure.getString(resolver, KEY_VOICE_INTERACTION)
            PreferencesManager.setAssistantBackup(context, originalAssistant, originalVoiceInteraction)
            needsRestore = true

            val component = ComponentName(packageName, className)
            Settings.Secure.putString(resolver, KEY_ASSISTANT, component.flattenToString())
            Settings.Secure.putString(resolver, KEY_VOICE_INTERACTION, "")

            val injected = executeViaShizuku("input keyevent ${KeyEvent.KEYCODE_ASSIST}")
            delay(ASSIST_LAUNCH_WINDOW_MS)

            return if (injected.success) {
                ShizukuResult(true, "", "")
            } else {
                ShizukuResult(false, "", injected.error.ifBlank { "Failed to inject assist key" })
            }
        } catch (e: Exception) {
            Log.e(TAG, "Shizuku launch failed: ${e.message}", e)
            return ShizukuResult(false, "", "Exception: ${e.message ?: "Unknown error"}")
        } finally {
            if (needsRestore) {
                restoreAssistantBackup(context)
            }
        }
    }

    fun restoreAssistantBackup(context: Context = AppGlobals.applicationContext) {
        val backup = try {
            PreferencesManager.getAssistantBackup(context)
        } catch (e: Exception) {
            Log.w(TAG, "Error reading assistant backup: ${e.message}")
            null
        } ?: return

        try {
            if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
                return
            }
            val resolver = context.contentResolver
            Settings.Secure.putString(resolver, KEY_ASSISTANT, backup.first)
            Settings.Secure.putString(resolver, KEY_VOICE_INTERACTION, backup.second)
            PreferencesManager.clearAssistantBackup(context)
            Log.d(TAG, "Restored assistant backup")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore assistant backup: ${e.message}", e)
        }
    }
}

data class ShizukuResult(
    val success: Boolean,
    val output: String,
    val error: String
)
