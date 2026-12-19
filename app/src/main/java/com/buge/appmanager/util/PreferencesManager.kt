// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

object PreferencesManager {

    private const val PREFS_NAME = "app_preferences"
    private const val THEME_MODE_KEY = "theme_mode"
    private const val SHOW_SYSTEM_APPS_KEY = "show_system_apps"
    private const val SHOW_UNDECLARED_ACTIVITIES_KEY = "show_undeclared_activities"
    private const val SHOW_DISABLED_APPS_KEY = "show_disabled_apps"
    private const val SHOW_RECENT_SEARCH_KEY = "show_recent_search"
    private const val RECENT_SETTINGS_KEY = "recent_settings"
    private const val DEFAULT_PAGE_KEY = "default_page"
    private const val ALLOW_SYSTEM_OPS_KEY = "allow_system_ops"
    private const val LOGGING_ENABLED_KEY = "logging_enabled"
    private const val FAVORITE_APPS_KEY = "favorite_apps"
    private const val AUTO_UPDATE_KEY = "auto_update"
    private const val HIDE_NAV_LABELS_KEY = "hide_nav_labels"
    private const val NEW_ICON_KEY = "new_icon"
    private const val INSTALLER_NAME_KEY = "installer_name"
    private const val UPDATE_METHOD_KEY = "update_method"
    private const val UPDATE_SOURCE_KEY = "update_source"
    private const val SHIZUKU_PROVIDER_KEY = "shizuku_provider"
    private const val DYNAMIC_COLOR_KEY = "dynamic_color"
    private const val AUTH_MODE_KEY = "auth_mode"
    private const val ROOT_SU_PATH_KEY = "root_su_path"
    private const val ASSISTANT_BACKUP_KEY = "assistant_backup_key"
    private const val VOICE_INTERACTION_BACKUP_KEY = "voice_interaction_backup_key"
    private const val ASSISTANT_BACKUP_EXISTS_KEY = "assistant_backup_exists_key"
    private const val BACKUP_ENABLED_KEY = "backup_enabled"
    private const val BACKUP_INTERVAL_HOURS_KEY = "backup_interval_hours"
    private const val BACKUP_LOCATION_KEY = "backup_location"
    private const val AUTO_BACKUP_ON_LAUNCH_KEY = "auto_backup_on_launch"
    private const val BACKUP_CONTENT_MODE_KEY = "backup_content_mode"
    private const val INSTALL_INSTALLER_NAME_KEY = "install_installer_name"
    private const val INSTALL_ALLOW_DOWNGRADE_KEY = "install_allow_downgrade"
    private const val INSTALL_ALLOW_TEST_KEY = "install_allow_test"
    private const val INSTALL_ALLOW_SYSTEM_KEY = "install_allow_system"
    private const val INSTALL_ALL_USERS_KEY = "install_all_users"
    private const val WELCOME_COMPLETED_KEY = "welcome_completed"
    private const val APP_SOURCE_KEY = "app_source"
    private const val DANGEROUS_PACKAGES_WARNING_KEY = "dangerous_packages_warning"
    private const val LOGCAT_SAVE_LOCATION_KEY = "logcat_save_location"
    private const val LOG_CLEAR_TIMESTAMP_KEY = "log_clear_timestamp"
    private const val LOG_FILTER_TYPES_KEY = "log_filter_types"

    const val AUTH_MODE_SHIZUKU = "shizuku"
    const val AUTH_MODE_DHIZUKU = "dhizuku"
    const val AUTH_MODE_ROOT = "root"
    const val AUTH_MODE_ADB_COMMAND = "adb_command"
    const val DEFAULT_SU_PATH = "su"

    const val BACKUP_CONTENT_SETTINGS = "settings"
    const val BACKUP_CONTENT_APP_LIST = "app_list"
    const val BACKUP_CONTENT_BOTH = "both"

    private fun getPreferences(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun setThemeMode(context: Context, mode: Int) {
        getPreferences(context).edit().putInt(THEME_MODE_KEY, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun getThemeMode(context: Context): Int {
        return getPreferences(context).getInt(
            THEME_MODE_KEY,
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        )
    }

    fun setShowSystemApps(context: Context, show: Boolean) {
        getPreferences(context).edit().putBoolean(SHOW_SYSTEM_APPS_KEY, show).apply()
    }

    fun getShowSystemApps(context: Context): Boolean {
        return getPreferences(context).getBoolean(SHOW_SYSTEM_APPS_KEY, false)
    }

    fun setShowUndeclaredActivities(context: Context, show: Boolean) {
        getPreferences(context).edit().putBoolean(SHOW_UNDECLARED_ACTIVITIES_KEY, show).apply()
    }

    fun getShowUndeclaredActivities(context: Context): Boolean {
        return getPreferences(context).getBoolean(SHOW_UNDECLARED_ACTIVITIES_KEY, true)
    }

    fun setShowDisabledApps(context: Context, show: Boolean) {
        getPreferences(context).edit().putBoolean(SHOW_DISABLED_APPS_KEY, show).apply()
    }

    fun getShowDisabledApps(context: Context): Boolean {
        return getPreferences(context).getBoolean(SHOW_DISABLED_APPS_KEY, true)
    }

    fun setShowRecentSearch(context: Context, show: Boolean) {
        getPreferences(context).edit().putBoolean(SHOW_RECENT_SEARCH_KEY, show).apply()
    }

    fun getShowRecentSearch(context: Context): Boolean {
        return getPreferences(context).getBoolean(SHOW_RECENT_SEARCH_KEY, false)
    }

    fun setRecentSettings(context: Context, value: String) {
        getPreferences(context).edit().putString(RECENT_SETTINGS_KEY, value).apply()
    }

    fun getRecentSettings(context: Context): String {
        return getPreferences(context).getString(RECENT_SETTINGS_KEY, "") ?: ""
    }

    fun setDefaultPage(context: Context, page: String) {
        getPreferences(context).edit().putString(DEFAULT_PAGE_KEY, page).apply()
    }

    fun getDefaultPage(context: Context): String {
        return getPreferences(context).getString(DEFAULT_PAGE_KEY, "apps") ?: "apps"
    }

    fun setAllowSystemOps(context: Context, allow: Boolean) {
        getPreferences(context).edit().putBoolean(ALLOW_SYSTEM_OPS_KEY, allow).apply()
    }

    fun getAllowSystemOps(context: Context): Boolean {
        return getPreferences(context).getBoolean(ALLOW_SYSTEM_OPS_KEY, true)
    }

    fun setLoggingEnabled(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(LOGGING_ENABLED_KEY, enabled).apply()
    }

    fun getLoggingEnabled(context: Context): Boolean {
        return getPreferences(context).getBoolean(LOGGING_ENABLED_KEY, false)
    }

    fun addFavoriteApp(context: Context, packageName: String) {
        val favorites = getFavoriteApps(context).toMutableSet()
        favorites.add(packageName)
        saveFavoriteApps(context, favorites)
    }

    fun removeFavoriteApp(context: Context, packageName: String) {
        val favorites = getFavoriteApps(context).toMutableSet()
        favorites.remove(packageName)
        saveFavoriteApps(context, favorites)
    }

    fun isFavoriteApp(context: Context, packageName: String): Boolean {
        return getFavoriteApps(context).contains(packageName)
    }

    fun getFavoriteApps(context: Context): Set<String> {
        val json = getPreferences(context).getString(FAVORITE_APPS_KEY, "[]")
        return try {
            val gson = com.google.gson.Gson()
            val type = object : com.google.gson.reflect.TypeToken<Set<String>>() {}.type
            gson.fromJson(json, type) ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun setFavoriteApps(context: Context, favorites: Set<String>) {
        saveFavoriteApps(context, favorites)
    }

    private fun saveFavoriteApps(context: Context, favorites: Set<String>) {
        val gson = com.google.gson.Gson()
        val json = gson.toJson(favorites)
        getPreferences(context).edit().putString(FAVORITE_APPS_KEY, json).apply()
    }

    fun setAutoUpdate(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(AUTO_UPDATE_KEY, enabled).apply()
    }

    fun getAutoUpdate(context: Context): Boolean {
        return getPreferences(context).getBoolean(AUTO_UPDATE_KEY, true)
    }

    fun setHideNavLabels(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(HIDE_NAV_LABELS_KEY, enabled).apply()
    }

    fun getHideNavLabels(context: Context): Boolean {
        return getPreferences(context).getBoolean(HIDE_NAV_LABELS_KEY, false)
    }

    fun setNewIcon(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(NEW_ICON_KEY, enabled).apply()
    }

    fun getNewIcon(context: Context): Boolean {
        return getPreferences(context).getBoolean(NEW_ICON_KEY, true)
    }

    fun setInstallerName(context: Context, name: String) {
        getPreferences(context).edit().putString(INSTALLER_NAME_KEY, name).apply()
    }

    fun getInstallerName(context: Context): String {
        return getPreferences(context).getString(INSTALLER_NAME_KEY, "") ?: ""
    }

    fun setUpdateMethod(context: Context, method: String) {
        getPreferences(context).edit().putString(UPDATE_METHOD_KEY, method).apply()
    }

    fun getUpdateMethod(context: Context): String {
        return getPreferences(context).getString(UPDATE_METHOD_KEY, "browser") ?: "browser"
    }

    fun setUpdateSource(context: Context, source: String) {
        getPreferences(context).edit().putString(UPDATE_SOURCE_KEY, source).apply()
    }

    fun getUpdateSource(context: Context): String {
        return getPreferences(context).getString(UPDATE_SOURCE_KEY, "GitHub") ?: "GitHub"
    }

    fun setShizukuProvider(context: Context, provider: String) {
        getPreferences(context).edit().putString(SHIZUKU_PROVIDER_KEY, provider).apply()
    }

    fun getShizukuProvider(context: Context): String {
        return getPreferences(context).getString(SHIZUKU_PROVIDER_KEY, "moe.shizuku.privileged.api") ?: "moe.shizuku.privileged.api"
    }

    fun setAuthMode(context: Context, mode: String) {
        getPreferences(context).edit().putString(AUTH_MODE_KEY, mode).apply()
    }

    fun getAuthMode(context: Context): String {
        return getPreferences(context).getString(AUTH_MODE_KEY, AUTH_MODE_SHIZUKU) ?: AUTH_MODE_SHIZUKU
    }

    fun setRootSuPath(context: Context, suPath: String) {
        getPreferences(context).edit().putString(ROOT_SU_PATH_KEY, suPath).apply()
    }

    fun getRootSuPath(context: Context): String {
        return getPreferences(context).getString(ROOT_SU_PATH_KEY, DEFAULT_SU_PATH) ?: DEFAULT_SU_PATH
    }

    fun setDynamicColor(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(DYNAMIC_COLOR_KEY, enabled).apply()
    }

    fun getDynamicColor(context: Context): Boolean {
        return getPreferences(context).getBoolean(DYNAMIC_COLOR_KEY, false)
    }

    fun setAssistantBackup(context: Context, assistant: String?, voiceInteraction: String?) {
        val editor = getPreferences(context).edit()
        if (assistant == null && voiceInteraction == null) {
            editor.remove(ASSISTANT_BACKUP_EXISTS_KEY)
            editor.remove(ASSISTANT_BACKUP_KEY)
            editor.remove(VOICE_INTERACTION_BACKUP_KEY)
        } else {
            editor.putBoolean(ASSISTANT_BACKUP_EXISTS_KEY, true)
            editor.putString(ASSISTANT_BACKUP_KEY, assistant ?: "")
            editor.putString(VOICE_INTERACTION_BACKUP_KEY, voiceInteraction ?: "")
        }
        editor.apply()
    }

    fun getAssistantBackup(context: Context): Pair<String?, String?>? {
        val prefs = getPreferences(context)
        if (!prefs.getBoolean(ASSISTANT_BACKUP_EXISTS_KEY, false)) {
            return null
        }
        val assistant = prefs.getString(ASSISTANT_BACKUP_KEY, null)?.ifEmpty { null }
        val voiceInteraction = prefs.getString(VOICE_INTERACTION_BACKUP_KEY, null)?.ifEmpty { null }
        return Pair(assistant, voiceInteraction)
    }

    fun clearAssistantBackup(context: Context) {
        val editor = getPreferences(context).edit()
        editor.remove(ASSISTANT_BACKUP_EXISTS_KEY)
        editor.remove(ASSISTANT_BACKUP_KEY)
        editor.remove(VOICE_INTERACTION_BACKUP_KEY)
        editor.apply()
    }

    fun setBackupEnabled(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(BACKUP_ENABLED_KEY, enabled).apply()
    }

    fun getBackupEnabled(context: Context): Boolean {
        return getPreferences(context).getBoolean(BACKUP_ENABLED_KEY, false)
    }

    fun setBackupIntervalHours(context: Context, hours: Int) {
        getPreferences(context).edit().putInt(BACKUP_INTERVAL_HOURS_KEY, hours).apply()
    }

    fun getBackupIntervalHours(context: Context): Int {
        return getPreferences(context).getInt(BACKUP_INTERVAL_HOURS_KEY, 0)
    }

    fun setBackupLocation(context: Context, uri: String) {
        getPreferences(context).edit().putString(BACKUP_LOCATION_KEY, uri).apply()
    }

    fun getBackupLocation(context: Context): String {
        return getPreferences(context).getString(BACKUP_LOCATION_KEY, "") ?: ""
    }

    fun setAutoBackupOnLaunch(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(AUTO_BACKUP_ON_LAUNCH_KEY, enabled).apply()
    }

    fun getAutoBackupOnLaunch(context: Context): Boolean {
        return getPreferences(context).getBoolean(AUTO_BACKUP_ON_LAUNCH_KEY, false)
    }

    fun setBackupContentMode(context: Context, mode: String) {
        getPreferences(context).edit().putString(BACKUP_CONTENT_MODE_KEY, mode).apply()
    }

    fun getBackupContentMode(context: Context): String {
        return getPreferences(context).getString(BACKUP_CONTENT_MODE_KEY, BACKUP_CONTENT_SETTINGS) ?: BACKUP_CONTENT_SETTINGS
    }

    fun setInstallInstallerName(context: Context, name: String) {
        getPreferences(context).edit().putString(INSTALL_INSTALLER_NAME_KEY, name).apply()
    }

    fun getInstallInstallerName(context: Context): String {
        return getPreferences(context).getString(INSTALL_INSTALLER_NAME_KEY, "") ?: ""
    }

    fun setInstallAllowDowngrade(context: Context, allow: Boolean) {
        getPreferences(context).edit().putBoolean(INSTALL_ALLOW_DOWNGRADE_KEY, allow).apply()
    }

    fun getInstallAllowDowngrade(context: Context): Boolean {
        return getPreferences(context).getBoolean(INSTALL_ALLOW_DOWNGRADE_KEY, false)
    }

    fun setInstallAllowTest(context: Context, allow: Boolean) {
        getPreferences(context).edit().putBoolean(INSTALL_ALLOW_TEST_KEY, allow).apply()
    }

    fun getInstallAllowTest(context: Context): Boolean {
        return getPreferences(context).getBoolean(INSTALL_ALLOW_TEST_KEY, true)
    }

    fun setInstallAllowSystem(context: Context, allow: Boolean) {
        getPreferences(context).edit().putBoolean(INSTALL_ALLOW_SYSTEM_KEY, allow).apply()
    }

    fun getInstallAllowSystem(context: Context): Boolean {
        return getPreferences(context).getBoolean(INSTALL_ALLOW_SYSTEM_KEY, false)
    }

    fun setInstallAllUsers(context: Context, all: Boolean) {
        getPreferences(context).edit().putBoolean(INSTALL_ALL_USERS_KEY, all).apply()
    }

    fun getInstallAllUsers(context: Context): Boolean {
        return getPreferences(context).getBoolean(INSTALL_ALL_USERS_KEY, false)
    }

    fun setWelcomeCompleted(context: Context, completed: Boolean) {
        getPreferences(context).edit().putBoolean(WELCOME_COMPLETED_KEY, completed).apply()
    }

    fun isWelcomeCompleted(context: Context): Boolean {
        return getPreferences(context).getBoolean(WELCOME_COMPLETED_KEY, false)
    }

    fun setAppSource(context: Context, source: String) {
        getPreferences(context).edit().putString(APP_SOURCE_KEY, source).apply()
    }

    fun getAppSource(context: Context): String {
        return getPreferences(context).getString(APP_SOURCE_KEY, "GitHub") ?: "GitHub"
    }

    fun setDangerousPackagesWarning(context: Context, enabled: Boolean) {
        getPreferences(context).edit().putBoolean(DANGEROUS_PACKAGES_WARNING_KEY, enabled).apply()
    }

    fun getDangerousPackagesWarning(context: Context): Boolean {
        return getPreferences(context).getBoolean(DANGEROUS_PACKAGES_WARNING_KEY, false)
    }

    fun setLogcatSaveLocation(context: Context, uri: String) {
        getPreferences(context).edit().putString(LOGCAT_SAVE_LOCATION_KEY, uri).apply()
    }

    fun getLogcatSaveLocation(context: Context): String {
        return getPreferences(context).getString(LOGCAT_SAVE_LOCATION_KEY, "") ?: ""
    }

    fun setLogClearTimestamp(context: Context, timestamp: Long) {
        getPreferences(context).edit().putLong(LOG_CLEAR_TIMESTAMP_KEY, timestamp).apply()
    }

    fun getLogClearTimestamp(context: Context): Long {
        return getPreferences(context).getLong(LOG_CLEAR_TIMESTAMP_KEY, 0L)
    }

    fun setLogFilterTypes(context: Context, types: Set<String>) {
        getPreferences(context).edit().putStringSet(LOG_FILTER_TYPES_KEY, types).apply()
    }

    fun getLogFilterTypes(context: Context): Set<String>? {
        val prefs = getPreferences(context)
        if (!prefs.contains(LOG_FILTER_TYPES_KEY)) {
            return null
        }
        return prefs.getStringSet(LOG_FILTER_TYPES_KEY, null)
    }
}
