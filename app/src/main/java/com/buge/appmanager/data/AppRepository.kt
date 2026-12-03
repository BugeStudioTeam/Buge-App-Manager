// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.data

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.buge.appmanager.model.AppFilter
import com.buge.appmanager.model.AppInfo
import com.buge.appmanager.model.AppSortOrder
import com.buge.appmanager.model.PermissionInfo
import com.buge.appmanager.shizuku.ShizukuManager
import com.buge.appmanager.util.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

class AppRepository(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    companion object {
        private const val TAG = "AppRepository"

        private var sizeCache: MutableMap<String, Long> = mutableMapOf()
        private var cacheTimestamp: Long = 0
        private val CACHE_TTL_MS = 5000L

        val PERMISSION_MICROPHONE = listOf(
            "android.permission.RECORD_AUDIO"
        )
        val PERMISSION_CAMERA = listOf(
            "android.permission.CAMERA"
        )
        val PERMISSION_LOCATION = listOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION"
        )
        val PERMISSION_BACKGROUND_LOCATION = listOf(
            "android.permission.ACCESS_BACKGROUND_LOCATION"
        )
        val PERMISSION_CONTACTS = listOf(
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.GET_ACCOUNTS"
        )
        val PERMISSION_STORAGE = listOf(
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )
        val PERMISSION_PHONE = listOf(
            "android.permission.READ_PHONE_STATE",
            "android.permission.CALL_PHONE",
            "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALL_LOG",
            "android.permission.ADD_VOICEMAIL",
            "android.permission.USE_SIP",
            "android.permission.PROCESS_OUTGOING_CALLS"
        )
        val PERMISSION_SMS = listOf(
            "android.permission.SEND_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_WAP_PUSH",
            "android.permission.RECEIVE_MMS"
        )
        val PERMISSION_CALENDAR = listOf(
            "android.permission.READ_CALENDAR",
            "android.permission.WRITE_CALENDAR"
        )
        val PERMISSION_SENSORS = listOf(
            "android.permission.BODY_SENSORS",
            "android.permission.BODY_SENSORS_BACKGROUND"
        )
        val PERMISSION_ACTIVITY = listOf(
            "android.permission.ACTIVITY_RECOGNITION"
        )
        val PERMISSION_NEARBY = listOf(
            "android.permission.BLUETOOTH_SCAN",
            "android.permission.BLUETOOTH_CONNECT",
            "android.permission.BLUETOOTH_ADVERTISE",
            "android.permission.UWB_RANGING"
        )
        val PERMISSION_NOTIFICATIONS = listOf(
            "android.permission.POST_NOTIFICATIONS"
        )
        val PERMISSION_MEDIA_IMAGES = listOf(
            "android.permission.READ_MEDIA_IMAGES"
        )
        val PERMISSION_MEDIA_VIDEO = listOf(
            "android.permission.READ_MEDIA_VIDEO"
        )
        val PERMISSION_MEDIA_AUDIO = listOf(
            "android.permission.READ_MEDIA_AUDIO"
        )
        val PERMISSION_OVERLAY = listOf(
            "android.permission.SYSTEM_ALERT_WINDOW"
        )
        val PERMISSION_INSTALL_UNKNOWN_APPS = listOf(
            "android.permission.REQUEST_INSTALL_PACKAGES"
        )
        val PERMISSION_MANAGE_STORAGE = listOf(
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )
        val PERMISSION_WRITE_SETTINGS = listOf(
            "android.permission.WRITE_SETTINGS"
        )
        val PERMISSION_VIBRATE = listOf(
            "android.permission.VIBRATE"
        )
        val PERMISSION_CLIPBOARD = listOf(
            "android.permission.READ_CLIPBOARD"
        )
        val ALL_DANGEROUS_PERMISSIONS = (
            PERMISSION_MICROPHONE + PERMISSION_CAMERA + PERMISSION_LOCATION +
            PERMISSION_BACKGROUND_LOCATION + PERMISSION_CONTACTS + PERMISSION_STORAGE +
            PERMISSION_PHONE + PERMISSION_SMS + PERMISSION_CALENDAR + PERMISSION_SENSORS +
            PERMISSION_ACTIVITY + PERMISSION_NEARBY + PERMISSION_NOTIFICATIONS +
            PERMISSION_MEDIA_IMAGES + PERMISSION_MEDIA_VIDEO + PERMISSION_MEDIA_AUDIO +
            PERMISSION_OVERLAY + PERMISSION_INSTALL_UNKNOWN_APPS + PERMISSION_MANAGE_STORAGE +
            PERMISSION_WRITE_SETTINGS + PERMISSION_VIBRATE
        ).toSet()

        val APPOP_PERMISSIONS = setOf(
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.VIBRATE",
            "android.permission.READ_CLIPBOARD"
        )

        val APPOP_ONLY_PERMISSIONS = setOf(
            "android.permission.MANAGE_EXTERNAL_STORAGE"
        )

        val DHIZUKU_UNSUPPORTED_PERMISSIONS = setOf(
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.WRITE_SETTINGS",
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            "android.permission.READ_CLIPBOARD"
        )
    }

    private fun getSpecialPermissionStatus(packageName: String, permission: String): Boolean? {
        return try {
            when (permission) {
                "android.permission.SYSTEM_ALERT_WINDOW" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val appOps = context.getSystemService(AppOpsManager::class.java)
                        val uid = pm.getApplicationInfo(packageName, 0).uid
                        val mode = appOps.checkOpNoThrow(
                            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                            uid,
                            packageName
                        )
                        mode == AppOpsManager.MODE_ALLOWED
                    } else {
                        true
                    }
                }
                "android.permission.REQUEST_INSTALL_PACKAGES" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val appOps = context.getSystemService(AppOpsManager::class.java)
                        val uid = pm.getApplicationInfo(packageName, 0).uid
                        val mode = appOps.checkOpNoThrow(
                            "android:request_install_packages",
                            uid,
                            packageName
                        )
                        mode == AppOpsManager.MODE_ALLOWED
                    } else {
                        true
                    }
                }
                "android.permission.VIBRATE" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val appOps = context.getSystemService(AppOpsManager::class.java)
                        val uid = pm.getApplicationInfo(packageName, 0).uid
                        val mode = appOps.checkOpNoThrow(
                            "android:vibrate",
                            uid,
                            packageName
                        )
                        mode == AppOpsManager.MODE_ALLOWED
                    } else {
                        true
                    }
                }
                "android.permission.READ_CLIPBOARD" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val appOps = context.getSystemService(AppOpsManager::class.java)
                        val uid = pm.getApplicationInfo(packageName, 0).uid
                        val mode = appOps.checkOpNoThrow(
                            "android:read_clipboard",
                            uid,
                            packageName
                        )
                        mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
                    } else {
                        true
                    }
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "getSpecialPermissionStatus error for $packageName / $permission: ${e.message}")
            null
        }
    }

    suspend fun getManageExternalStorageStatus(packageName: String): Boolean? {
        return try {
            ShizukuManager.getManageExternalStorageStatus(packageName)
        } catch (e: Exception) {
            Log.w(TAG, "Error getting MANAGE_EXTERNAL_STORAGE status: ${e.message}")
            null
        }
    }

    private suspend fun getAppTotalSize(packageName: String): Long = withContext(Dispatchers.IO) {
        try {
            withTimeout(3000L) {
                var totalSize = 0L

                try {
                    val appInfo = pm.getApplicationInfo(packageName, 0)
                    val apkFile = File(appInfo.sourceDir)
                    if (apkFile.exists()) {
                        totalSize += apkFile.length()
                    }
                } catch (e: Exception) {
                }

                try {
                    val result = ShizukuManager.executeCommand("du -s /data/data/$packageName 2>/dev/null | cut -f1")
                    if (result.success && result.output.isNotEmpty()) {
                        val sizeKB = result.output.trim().toLongOrNull()
                        if (sizeKB != null && sizeKB > 0) {
                            totalSize += sizeKB * 1024
                        }
                    }
                } catch (e: Exception) {
                }

                totalSize
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Timeout getting size for $packageName, using APK size only")
            try {
                val appInfo = pm.getApplicationInfo(packageName, 0)
                val apkFile = File(appInfo.sourceDir)
                if (apkFile.exists()) {
                    apkFile.length()
                } else {
                    0L
                }
            } catch (e2: Exception) {
                0L
            }
        } catch (e: Exception) {
            0L
        }
    }

    private suspend fun getAppSizesBatch(apps: List<AppInfo>): Map<String, Long> = withContext(Dispatchers.IO) {
        if (apps.isEmpty()) return@withContext emptyMap()

        val now = System.currentTimeMillis()
        if (now - cacheTimestamp < CACHE_TTL_MS && sizeCache.isNotEmpty()) {
            val result = mutableMapOf<String, Long>()
            for (app in apps) {
                sizeCache[app.packageName]?.let {
                    result[app.packageName] = it
                }
            }
            if (result.size == apps.size) {
                return@withContext result
            }
        }

        val deferred = apps.map { app ->
            async {
                val size = getAppTotalSize(app.packageName)
                app.packageName to size
            }
        }

        try {
            val results = deferred.awaitAll()
            val resultMap = results.toMap()
            sizeCache.putAll(resultMap)
            cacheTimestamp = System.currentTimeMillis()
            resultMap
        } catch (e: Exception) {
            Log.w(TAG, "Batch size fetch failed: ${e.message}")
            sizeCache.filterKeys { pk -> apps.any { it.packageName == pk } }
        }
    }

    fun clearSizeCache() {
        sizeCache.clear()
        cacheTimestamp = 0
    }

    suspend fun getInstalledApps(
        filter: AppFilter = AppFilter.ALL,
        sortOrder: AppSortOrder = AppSortOrder.NAME,
        searchQuery: String = "",
        showSystemApps: Boolean = false,
        showDisabledApps: Boolean = true
    ): List<AppInfo> = withContext(Dispatchers.IO) {
        try {
            val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }

            var apps = mutableListOf<AppInfo>()

            for (pkg in packages) {
                try {
                    val appInfo = pkg.applicationInfo
                    if (appInfo == null) continue

                    val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val isEnabled = appInfo.enabled

                    val appName = try {
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (e: Exception) {
                        pkg.packageName
                    }

                    val versionName = pkg.versionName ?: "Unknown"
                    val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pkg.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        pkg.versionCode.toLong()
                    }

                    val icon = try {
                        pm.getApplicationIcon(pkg.packageName)
                    } catch (e: Exception) {
                        null
                    }

                    val targetSdkVersion = appInfo.targetSdkVersion
                    val minSdkVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        appInfo.minSdkVersion
                    } else {
                        0
                    }

                    val apkPath = appInfo.sourceDir ?: ""

                    val app = AppInfo(
                        packageName = pkg.packageName,
                        appName = appName,
                        versionName = versionName,
                        versionCode = versionCode,
                        icon = icon,
                        isSystemApp = isSystem,
                        isEnabled = isEnabled,
                        installTime = pkg.firstInstallTime,
                        updateTime = pkg.lastUpdateTime,
                        targetSdkVersion = targetSdkVersion,
                        minSdkVersion = minSdkVersion,
                        apkPath = apkPath
                    )

                    apps.add(app)
                } catch (e: Exception) {
                    Log.w(TAG, "Error processing package ${pkg.packageName}: ${e.message}")
                }
            }

            apps = when (filter) {
                AppFilter.ALL -> {
                    if (showSystemApps) apps else apps.filter { !it.isSystemApp }.toMutableList()
                }
                AppFilter.USER -> apps.filter { !it.isSystemApp }.toMutableList()
                AppFilter.SYSTEM -> apps.filter { it.isSystemApp }.toMutableList()
                AppFilter.FAVORITE -> apps.filter { PreferencesManager.isFavoriteApp(context, it.packageName) }.toMutableList()
                AppFilter.DISABLED -> apps.filter { !it.isEnabled }.toMutableList()
            }

            if (!showDisabledApps) {
                apps = apps.filter { it.isEnabled }.toMutableList()
            }

            if (searchQuery.isNotEmpty()) {
                apps = apps.filter {
                    it.appName.contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
                }.toMutableList()
            }

            apps = when (sortOrder) {
                AppSortOrder.NAME -> apps.sortedBy { it.appName.lowercase() }.toMutableList()
                AppSortOrder.INSTALL_DATE -> apps.sortedByDescending { it.installTime }.toMutableList()
                AppSortOrder.SIZE -> {
                    val sizeMap = getAppSizesBatch(apps)
                    apps.sortedByDescending { sizeMap[it.packageName] ?: 0L }.toMutableList()
                }
            }

            apps
        } catch (e: Exception) {
            Log.e(TAG, "Error getting installed apps: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getAppPermissions(packageName: String): List<PermissionInfo> = withContext(Dispatchers.IO) {
        try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
            val requestedPermissions = pkgInfo?.requestedPermissions ?: return@withContext emptyList()
            val permissionFlags = pkgInfo.requestedPermissionsFlags ?: return@withContext emptyList()

            val permissions = mutableListOf<PermissionInfo>()

            val hasWriteSettingsInManifest = requestedPermissions.contains("android.permission.WRITE_SETTINGS")
            val hasOverlayInManifest = requestedPermissions.contains("android.permission.SYSTEM_ALERT_WINDOW")
            val hasInstallUnknownInManifest = requestedPermissions.contains("android.permission.REQUEST_INSTALL_PACKAGES")
            val hasManageStorageInManifest = requestedPermissions.contains("android.permission.MANAGE_EXTERNAL_STORAGE")
            val hasVibrateInManifest = requestedPermissions.contains("android.permission.VIBRATE")

            val isDhizuku = ShizukuManager.isDhizukuMode()

            for (index in requestedPermissions.indices) {
                val permName = requestedPermissions[index]

                if (isDhizuku && permName in DHIZUKU_UNSUPPORTED_PERMISSIONS) {
                    continue
                }

                val isGranted = when {
                    permName == "android.permission.MANAGE_EXTERNAL_STORAGE" -> {
                        if (hasManageStorageInManifest) {
                            getManageExternalStorageStatus(packageName) ?: false
                        } else {
                            false
                        }
                    }
                    permName in APPOP_PERMISSIONS -> {
                        getSpecialPermissionStatus(packageName, permName) ?: false
                    }
                    else -> {
                        (permissionFlags[index] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    }
                }

                val isDangerous = try {
                    val permInfo = @Suppress("DEPRECATION") pm.getPermissionInfo(permName, 0)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        permInfo.protection == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
                    } else {
                        false
                    }
                } catch (e: Exception) {
                    false
                }

                val isSpecial = permName in APPOP_PERMISSIONS
                val isAppOpOnly = permName in APPOP_ONLY_PERMISSIONS

                permissions.add(
                    PermissionInfo(
                        name = permName,
                        isGranted = isGranted,
                        isRuntime = isDangerous || isSpecial || isAppOpOnly,
                        isDangerous = isDangerous || isSpecial || isAppOpOnly
                    )
                )
            }

            if (hasWriteSettingsInManifest && !isDhizuku) {
                val writeSettingsStatus = ShizukuManager.getWriteSettingsStatus(packageName)
                permissions.add(
                    PermissionInfo(
                        name = "android.permission.WRITE_SETTINGS",
                        isGranted = writeSettingsStatus ?: false,
                        isRuntime = true,
                        isDangerous = true
                    )
                )
            }

            if (hasOverlayInManifest && !isDhizuku && !permissions.any { it.name == "android.permission.SYSTEM_ALERT_WINDOW" }) {
                val overlayStatus = ShizukuManager.getOverlayStatus(packageName)
                permissions.add(
                    PermissionInfo(
                        name = "android.permission.SYSTEM_ALERT_WINDOW",
                        isGranted = overlayStatus ?: false,
                        isRuntime = true,
                        isDangerous = true
                    )
                )
            }

            if (hasInstallUnknownInManifest && !isDhizuku && !permissions.any { it.name == "android.permission.REQUEST_INSTALL_PACKAGES" }) {
                val installStatus = ShizukuManager.getInstallUnknownAppsStatus(packageName)
                permissions.add(
                    PermissionInfo(
                        name = "android.permission.REQUEST_INSTALL_PACKAGES",
                        isGranted = installStatus ?: false,
                        isRuntime = true,
                        isDangerous = true
                    )
                )
            }

            if (hasVibrateInManifest && !permissions.any { it.name == "android.permission.VIBRATE" }) {
                val vibrateStatus = getSpecialPermissionStatus(packageName, "android.permission.VIBRATE")
                permissions.add(
                    PermissionInfo(
                        name = "android.permission.VIBRATE",
                        isGranted = vibrateStatus ?: false,
                        isRuntime = true,
                        isDangerous = true
                    )
                )
            }

            if (!isDhizuku && !permissions.any { it.name == "android.permission.READ_CLIPBOARD" }) {
                val clipboardStatus = getSpecialPermissionStatus(packageName, "android.permission.READ_CLIPBOARD")
                permissions.add(
                    PermissionInfo(
                        name = "android.permission.READ_CLIPBOARD",
                        isGranted = clipboardStatus ?: true,
                        isRuntime = true,
                        isDangerous = true
                    )
                )
            }

            permissions.sortedWith(compareByDescending<PermissionInfo> { it.isDangerous }.thenBy { it.name })
        } catch (e: Exception) {
            Log.e(TAG, "Error getting permissions for $packageName: ${e.message}")
            emptyList()
        }
    }

    suspend fun hasPermissionInManifest(packageName: String, permission: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            }
            val requestedPermissions = pkgInfo?.requestedPermissions ?: emptyArray()
            requestedPermissions.contains(permission)
        } catch (e: Exception) {
            Log.w(TAG, "Error checking manifest permission for $packageName / $permission: ${e.message}")
            false
        }
    }

    suspend fun getAppsWithPermission(permission: String): List<Pair<AppInfo, Boolean>> =
        withContext(Dispatchers.IO) {
            try {
                val allApps = getInstalledApps()
                val result = mutableListOf<Pair<AppInfo, Boolean>>()
                for (app in allApps) {
                    try {
                        val isGranted = when (permission) {
                            "android.permission.MANAGE_EXTERNAL_STORAGE" -> {
                                getManageExternalStorageStatus(app.packageName) ?: false
                            }
                            "android.permission.WRITE_SETTINGS" -> {
                                ShizukuManager.getWriteSettingsStatus(app.packageName) ?: false
                            }
                            "android.permission.SYSTEM_ALERT_WINDOW" -> {
                                ShizukuManager.getOverlayStatus(app.packageName) ?: false
                            }
                            "android.permission.REQUEST_INSTALL_PACKAGES" -> {
                                ShizukuManager.getInstallUnknownAppsStatus(app.packageName) ?: false
                            }
                            "android.permission.VIBRATE" -> {
                                getSpecialPermissionStatus(app.packageName, "android.permission.VIBRATE") ?: false
                            }
                            "android.permission.READ_CLIPBOARD" -> {
                                getSpecialPermissionStatus(app.packageName, "android.permission.READ_CLIPBOARD") ?: true
                            }
                            else -> {
                                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    pm.getPackageInfo(
                                        app.packageName,
                                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                                    )
                                } else {
                                    @Suppress("DEPRECATION")
                                    pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                                }
                                val permissions = pkgInfo?.requestedPermissions ?: continue
                                val permFlags = pkgInfo.requestedPermissionsFlags ?: continue
                                val permIndex = permissions.indexOf(permission)
                                if (permIndex >= 0) {
                                    getSpecialPermissionStatus(app.packageName, permission)
                                        ?: ((permFlags[permIndex] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0)
                                } else {
                                    continue
                                }
                            }
                        }
                        result.add(Pair(app, isGranted))
                    } catch (e: Exception) {
                        Log.w(TAG, "Error checking permission for ${app.packageName}: ${e.message}")
                    }
                }
                result.sortedBy { it.first.appName.lowercase() }
            } catch (e: Exception) {
                Log.e(TAG, "Error getting apps with permission $permission: ${e.message}")
                emptyList()
            }
        }

    suspend fun getAppsWithPermissionCategory(
        permissions: List<String>,
        showSystemApps: Boolean = false
    ): List<Pair<AppInfo, Map<String, Boolean>>> = withContext(Dispatchers.IO) {
        try {
            val isDhizuku = ShizukuManager.isDhizukuMode()
            val filteredPermissions = if (isDhizuku) {
                permissions.filter { it !in DHIZUKU_UNSUPPORTED_PERMISSIONS }
            } else {
                permissions
            }

            if (filteredPermissions.isEmpty()) {
                return@withContext emptyList()
            }

            val allApps = getInstalledApps(showSystemApps = showSystemApps)
            val result = mutableListOf<Pair<AppInfo, Map<String, Boolean>>>()

            for (app in allApps) {
                val appPermMap = mutableMapOf<String, Boolean>()

                for (targetPerm in filteredPermissions) {
                    val hasInManifest = if (targetPerm == "android.permission.READ_CLIPBOARD") {
                        true
                    } else {
                        hasPermissionInManifest(app.packageName, targetPerm)
                    }

                    if (hasInManifest) {
                        val isGranted = when (targetPerm) {
                            "android.permission.WRITE_SETTINGS" -> {
                                ShizukuManager.getWriteSettingsStatus(app.packageName) ?: false
                            }
                            "android.permission.SYSTEM_ALERT_WINDOW" -> {
                                ShizukuManager.getOverlayStatus(app.packageName) ?: false
                            }
                            "android.permission.REQUEST_INSTALL_PACKAGES" -> {
                                ShizukuManager.getInstallUnknownAppsStatus(app.packageName) ?: false
                            }
                            "android.permission.MANAGE_EXTERNAL_STORAGE" -> {
                                getManageExternalStorageStatus(app.packageName) ?: false
                            }
                            "android.permission.VIBRATE" -> {
                                getSpecialPermissionStatus(app.packageName, "android.permission.VIBRATE") ?: false
                            }
                            "android.permission.READ_CLIPBOARD" -> {
                                getSpecialPermissionStatus(app.packageName, "android.permission.READ_CLIPBOARD") ?: true
                            }
                            else -> {
                                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    pm.getPackageInfo(
                                        app.packageName,
                                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                                    )
                                } else {
                                    @Suppress("DEPRECATION")
                                    pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                                }

                                val requestedPerms = pkgInfo?.requestedPermissions ?: emptyArray()
                                val permFlags = pkgInfo?.requestedPermissionsFlags ?: IntArray(0)

                                val idx = requestedPerms.indexOf(targetPerm)
                                if (idx >= 0 && idx < permFlags.size) {
                                    getSpecialPermissionStatus(app.packageName, targetPerm)
                                        ?: ((permFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0)
                                } else {
                                    false
                                }
                            }
                        }
                        appPermMap[targetPerm] = isGranted
                    }
                }

                if (appPermMap.isNotEmpty()) {
                    result.add(Pair(app, appPermMap))
                }
            }

            result.sortedBy { it.first.appName.lowercase() }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting apps with permission category: ${e.message}")
            emptyList()
        }
    }
}