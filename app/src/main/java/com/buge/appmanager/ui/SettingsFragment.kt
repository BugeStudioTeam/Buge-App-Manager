// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.buge.appmanager.AboutUsActivity
import com.buge.appmanager.AppearanceActivity
import com.buge.appmanager.BackupActivity
import com.buge.appmanager.BackupSettingsActivity
import com.buge.appmanager.BaseActivity
import com.buge.appmanager.CustomLabelsActivity
import com.buge.appmanager.InstallAppsActivity
import com.buge.appmanager.LogViewerActivity
import com.buge.appmanager.OptionalPermissionsActivity
import com.buge.appmanager.MainActivity
import com.buge.appmanager.R
import com.buge.appmanager.RestoreAppsActivity
import com.buge.appmanager.UpdateOptionsActivity
import com.buge.appmanager.adb.AdbShellScriptGenerator
import com.buge.appmanager.databinding.FragmentSettingsBinding
import com.buge.appmanager.dhizuku.DhizukuManager
import com.buge.appmanager.shizuku.ShizukuManager
import com.buge.appmanager.util.DangerousPackageChecker
import com.buge.appmanager.util.FontOverrideHelper
import com.buge.appmanager.util.LocaleManager
import com.buge.appmanager.util.LogManager
import com.buge.appmanager.util.PreferencesManager
import com.buge.appmanager.util.SnackbarHelper
import com.buge.appmanager.util.SpringAnimationHelper
import com.buge.appmanager.util.UpdateChecker
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.Locale

private const val MAX_RECENT = 8

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: SettingsAdapter
    private var fontApplied = false
    private var pendingLanguageCode: String? = null

    private var savedScrollPosition: Int = 0
    private var savedScrollOffset: Int = 0

    private var allSettingItems: MutableList<SettingItem> = mutableListOf()
    private var currentQuery: String = ""
    private var showingRecent = false
    private var searchBoxActive = false

    private data class RecentSetting(
        val title: String,
        val subtitle: String,
        val iconRes: Int,
        val isSubPage: Boolean,
        val targetClass: String?
    )

    private data class SubPageEntry(
        val title: String,
        val subtitle: String,
        val iconRes: Int,
        val targetClass: Class<*>
    )

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            updateShizukuStatus()
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.shizuku_authorized))
            LogManager.info(requireContext(), "Shizuku authorized")
        } else {
            updateShizukuStatus()
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.shizuku_not_authorized))
            LogManager.warning(requireContext(), "Shizuku authorization failed")
        }
    }

    private val dhizukuConnectionListener = {
        if (isAdded && view != null) {
            binding.root.post { updateShizukuStatus() }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        DhizukuManager.addConnectionListener(dhizukuConnectionListener)

        setupBackPressedCallback()
        setupSearch()
        setupRecyclerView()
        runSpringEnterAnimation()
    }

    override fun onResume() {
        super.onResume()
        if (activity is BaseActivity && !fontApplied) {
            FontOverrideHelper.applyToActivity(activity as BaseActivity)
            fontApplied = true
        }
        updateShizukuStatus()
        refreshGoogleServiceStatus()
        restoreScrollPosition()
    }

    override fun onPause() {
        super.onPause()
        saveScrollPosition()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        DhizukuManager.removeConnectionListener(dhizukuConnectionListener)
        _binding = null
    }

    private fun setupBackPressedCallback() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val searchText = binding.searchEditText.text.toString()
                if (searchText.isNotEmpty()) {
                    if (PreferencesManager.getShowRecentSearch(requireContext())) {
                        searchBoxActive = true
                    }
                    binding.searchEditText.setText("")
                    currentQuery = ""
                    binding.btnClearSearch.visibility = View.GONE
                    applySearchFilter()
                } else if (showingRecent) {
                    searchBoxActive = false
                    binding.searchEditText.clearFocus()
                    applySearchFilter()
                } else {
                    isEnabled = false
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)
    }

    private fun buildSubPageEntries(): List<SubPageEntry> {
        val list = mutableListOf<SubPageEntry>()

        list.add(SubPageEntry(
            getString(R.string.pref_theme),
            getString(R.string.pref_theme) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_theme,
            AppearanceActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.pref_language),
            getString(R.string.pref_language) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_language,
            AppearanceActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.pref_default_page),
            getString(R.string.pref_default_page) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_home_page,
            AppearanceActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.dynamic_color),
            getString(R.string.dynamic_color) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_colorize,
            AppearanceActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.hide_nav_labels),
            getString(R.string.hide_nav_labels) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_hidebar,
            AppearanceActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.color_theme),
            getString(R.string.color_theme) + " / " + getString(R.string.appearance_settings),
            R.drawable.ic_color,
            AppearanceActivity::class.java
        ))

        list.add(SubPageEntry(
            getString(R.string.backup_app_settings),
            getString(R.string.backup_app_settings) + " / " + getString(R.string.title_backup),
            R.drawable.ic_settings,
            BackupActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.backup_app_list),
            getString(R.string.backup_app_list) + " / " + getString(R.string.title_backup),
            R.drawable.ic_apps,
            BackupActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.import_app_settings),
            getString(R.string.import_app_settings) + " / " + getString(R.string.title_backup),
            R.drawable.ic_import,
            BackupActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.backup_auto_settings),
            getString(R.string.backup_auto_settings) + " / " + getString(R.string.title_backup),
            R.drawable.ic_backup,
            BackupActivity::class.java
        ))

        list.add(SubPageEntry(
            getString(R.string.backup_enable),
            getString(R.string.backup_enable) + " / " + getString(R.string.backup_auto_settings),
            R.drawable.ic_backup,
            BackupSettingsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.backup_auto_on_launch),
            getString(R.string.backup_auto_on_launch) + " / " + getString(R.string.backup_auto_settings),
            R.drawable.ic_autoupdate,
            BackupSettingsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.backup_content),
            getString(R.string.backup_content) + " / " + getString(R.string.backup_auto_settings),
            R.drawable.ic_settings,
            BackupSettingsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.backup_location),
            getString(R.string.backup_location) + " / " + getString(R.string.backup_auto_settings),
            R.drawable.ic_storage,
            BackupSettingsActivity::class.java
        ))

        list.add(SubPageEntry(
            getString(R.string.update_method_browser),
            getString(R.string.update_method_browser) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_update,
            UpdateOptionsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.update_method_silent),
            getString(R.string.update_method_silent) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_update,
            UpdateOptionsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.update_method_local),
            getString(R.string.update_method_local) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_update,
            UpdateOptionsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.installer_name),
            getString(R.string.installer_name) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_settings,
            UpdateOptionsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.check_for_update),
            getString(R.string.check_for_update) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_update,
            UpdateOptionsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.save),
            getString(R.string.save) + " / " + getString(R.string.title_update_options),
            R.drawable.ic_check,
            UpdateOptionsActivity::class.java
        ))

        list.add(SubPageEntry(
            getString(R.string.install_installer_name),
            getString(R.string.install_installer_name) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_settings,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_allow_downgrade),
            getString(R.string.install_allow_downgrade) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_download,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_allow_test_packages),
            getString(R.string.install_allow_test_packages) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_download,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_allow_system_apps),
            getString(R.string.install_allow_system_apps) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_system_apps,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_all_users),
            getString(R.string.install_all_users) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_apps,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_add_apk),
            getString(R.string.install_add_apk) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_add,
            InstallAppsActivity::class.java
        ))
        list.add(SubPageEntry(
            getString(R.string.install_button),
            getString(R.string.install_button) + " / " + getString(R.string.title_install_apps),
            R.drawable.ic_download,
            InstallAppsActivity::class.java
        ))

        return list
    }

    private fun setupSearch() {
        val searchEditText = binding.searchEditText
        val btnClear = binding.btnClearSearch

        searchEditText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                if (PreferencesManager.getShowRecentSearch(requireContext())) {
                    searchBoxActive = true
                    if (currentQuery.isEmpty()) {
                        applySearchFilter()
                    }
                }
            } else {
                searchBoxActive = false
            }
        }

        searchEditText.setOnClickListener {
            if (currentQuery.isEmpty() &&
                PreferencesManager.getShowRecentSearch(requireContext())) {
                searchBoxActive = true
                searchEditText.requestFocus()
                applySearchFilter()
            }
        }

        searchEditText.addTextChangedListener { text ->
            currentQuery = text?.toString()?.trim() ?: ""
            btnClear.visibility = if (currentQuery.isNotEmpty()) View.VISIBLE else View.GONE
            applySearchFilter()
        }

        btnClear.setOnClickListener {
            if (PreferencesManager.getShowRecentSearch(requireContext())) {
                searchBoxActive = true
            }
            searchEditText.setText("")
            currentQuery = ""
            searchEditText.requestFocus()
            applySearchFilter()
        }

        searchEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.hideSoftInputFromWindow(searchEditText.windowToken, 0)
                searchEditText.clearFocus()
                true
            } else {
                false
            }
        }
    }

    private fun applySearchFilter() {
        if (!::adapter.isInitialized) return

        val shouldShowRecent = currentQuery.isEmpty() &&
            PreferencesManager.getShowRecentSearch(requireContext()) &&
            searchBoxActive &&
            loadRecentSettings().isNotEmpty()

        val filtered: MutableList<SettingItem> = if (currentQuery.isEmpty()) {
            if (shouldShowRecent) {
                buildRecentItems()
            } else {
                allSettingItems.toMutableList()
            }
        } else {
            val query = currentQuery.lowercase(Locale.getDefault())
            val result = mutableListOf<SettingItem>()

            for (item in allSettingItems) {
                when (item) {
                    is SettingItem.Normal -> {
                        if (item.title.lowercase(Locale.getDefault()).contains(query) ||
                            item.subtitle.lowercase(Locale.getDefault()).contains(query)
                        ) {
                            result.add(item)
                        }
                    }
                    is SettingItem.SwitchItem -> {
                        if (item.title.lowercase(Locale.getDefault()).contains(query)) {
                            result.add(item)
                        }
                    }
                    is SettingItem.AboutMore -> {
                        if (item.title.lowercase(Locale.getDefault()).contains(query) ||
                            item.subtitle.lowercase(Locale.getDefault()).contains(query)
                        ) {
                            result.add(item)
                        }
                    }
                    else -> {}
                }
            }

            for (entry in buildSubPageEntries()) {
                if (entry.title.lowercase(Locale.getDefault()).contains(query) ||
                    entry.subtitle.lowercase(Locale.getDefault()).contains(query)
                ) {
                    result.add(
                        SettingItem.Normal(
                            entry.title,
                            entry.subtitle,
                            entry.iconRes,
                            isSubPage = true,
                            targetClass = entry.targetClass
                        )
                    )
                }
            }

            result
        }

        showingRecent = shouldShowRecent
        adapter.items.clear()
        adapter.items.addAll(filtered)
        adapter.notifyDataSetChanged()

        binding.recyclerView.post {
            binding.recyclerView.scrollToPosition(0)
            updateShizukuStatus()
        }
    }

    private fun loadRecentSettings(): List<RecentSetting> {
        val raw = PreferencesManager.getRecentSettings(requireContext())
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                RecentSetting(
                    title = obj.optString("title"),
                    subtitle = obj.optString("subtitle"),
                    iconRes = obj.optInt("iconRes"),
                    isSubPage = obj.optBoolean("isSubPage"),
                    targetClass = obj.optString("targetClass").takeIf { it.isNotEmpty() }
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveRecentSettings(items: List<RecentSetting>) {
        val array = JSONArray()
        items.forEach { entry ->
            array.put(JSONObject().apply {
                put("title", entry.title)
                put("subtitle", entry.subtitle)
                put("iconRes", entry.iconRes)
                put("isSubPage", entry.isSubPage)
                put("targetClass", entry.targetClass ?: "")
            })
        }
        PreferencesManager.setRecentSettings(requireContext(), array.toString())
    }

    private fun recordRecentSetting(item: SettingItem) {
        val normal = item as? SettingItem.Normal ?: return
        val entry = RecentSetting(
            title = normal.title,
            subtitle = normal.subtitle,
            iconRes = normal.iconRes,
            isSubPage = normal.isSubPage,
            targetClass = normal.targetClass?.name
        )
        val items = loadRecentSettings().toMutableList()
        items.removeAll { it.title == entry.title && it.isSubPage == entry.isSubPage }
        items.add(0, entry)
        while (items.size > MAX_RECENT) {
            items.removeAt(items.size - 1)
        }
        saveRecentSettings(items)
    }

    private fun clearRecentSettings() {
        PreferencesManager.setRecentSettings(requireContext(), "[]")
        applySearchFilter()
    }

    private fun buildRecentItems(): MutableList<SettingItem> {
        val items = mutableListOf<SettingItem>()
        items.add(SettingItem.Header(getString(R.string.recent_search_title)))
        loadRecentSettings().forEach { entry ->
            val target = entry.targetClass?.let { className ->
                runCatching { Class.forName(className) }.getOrNull()
            }
            items.add(
                SettingItem.Normal(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    iconRes = entry.iconRes,
                    isSubPage = entry.isSubPage,
                    targetClass = target
                )
            )
        }
        items.add(
            SettingItem.Normal(
                title = getString(R.string.clear_search_history),
                subtitle = getString(R.string.clear_search_history_summary),
                iconRes = R.drawable.ic_delete
            )
        )
        return items
    }

    private fun saveScrollPosition() {
        val layoutManager = binding.recyclerView.layoutManager as? LinearLayoutManager
        layoutManager?.let {
            savedScrollPosition = it.findFirstVisibleItemPosition()
            val firstView = it.findViewByPosition(savedScrollPosition)
            savedScrollOffset = firstView?.top ?: 0
        }
    }

    private fun restoreScrollPosition() {
        if (currentQuery.isNotEmpty()) return
        if (savedScrollPosition > 0) {
            binding.recyclerView.post {
                val layoutManager = binding.recyclerView.layoutManager as? LinearLayoutManager
                layoutManager?.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
            }
        }
    }

    private fun setupRecyclerView() {
        if (!isAdded || view == null) return
        allSettingItems = buildSettingItems()
        val items = allSettingItems.toMutableList()

        adapter = SettingsAdapter(
            items = items,
            onItemClick = { item ->
                if (item is SettingItem.Normal && item.title == getString(R.string.clear_search_history)) {
                    clearRecentSettings()
                    return@SettingsAdapter
                }
                recordRecentSetting(item)
                if (item is SettingItem.Normal && item.isSubPage && item.targetClass != null) {
                    startActivity(Intent(requireContext(), item.targetClass))
                    return@SettingsAdapter
                }

                saveScrollPosition()
                when (item) {
                    is SettingItem.Normal -> {
                        when {
                            item.title == getString(R.string.pref_theme) -> showThemeDialog()
                            item.title == getString(R.string.pref_language) -> showLanguageDialog()
                            item.title == getString(R.string.pref_default_page) -> showDefaultPageDialog()
                            item.title == getString(R.string.pref_logging) -> {
                                startActivity(Intent(requireContext(), LogViewerActivity::class.java))
                                LogManager.info(requireContext(), "Opened log viewer")
                            }
                            item.title == getString(R.string.more_options) -> {
                                startActivity(Intent(requireContext(), AppearanceActivity::class.java))
                            }
                            item.title == getString(R.string.pref_restore_apps) -> {
                                startActivity(Intent(requireContext(), RestoreAppsActivity::class.java))
                            }
                            item.title == getString(R.string.pref_install_apps) -> {
                                startActivity(Intent(requireContext(), InstallAppsActivity::class.java))
                            }
                            item.title == getString(R.string.pref_update_options) -> {
                                startActivity(Intent(requireContext(), UpdateOptionsActivity::class.java))
                            }
                            item.title == getString(R.string.pref_custom_labels) -> {
                                startActivity(Intent(requireContext(), CustomLabelsActivity::class.java))
                            }
                            item.title == getString(R.string.pref_optional_permissions) -> {
                                startActivity(Intent(requireContext(), OptionalPermissionsActivity::class.java))
                            }
                            item.title == getString(R.string.pref_shizuku_provider) -> {
                                showShizukuProviderDialog()
                            }
                            item.title == getString(R.string.pref_auth_mode) -> {
                                showAuthModeDialog()
                            }
                            item.title == getString(R.string.pref_root_su_path) -> {
                                showRootSuPathDialog()
                            }
                            item.title == getString(R.string.pref_backup) -> {
                                startActivity(Intent(requireContext(), BackupActivity::class.java))
                            }
                        }
                    }
                    is SettingItem.About -> {
                        showAboutDialog()
                    }
                    is SettingItem.AboutMore -> {
                        startActivity(Intent(requireContext(), AboutUsActivity::class.java))
                    }
                    else -> {}
                }
            },
            onSwitchChange = { switchItem, isChecked ->
                when {
                    switchItem.title == getString(R.string.pref_show_disabled_apps) -> {
                        PreferencesManager.setShowDisabledApps(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        LogManager.info(requireContext(), "Show disabled apps changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_show_system_apps) -> {
                        PreferencesManager.setShowSystemApps(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        updateShizukuStatus()
                        LogManager.info(requireContext(), "Show system apps changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_show_undeclared_activities) -> {
                        PreferencesManager.setShowUndeclaredActivities(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        LogManager.info(requireContext(), "Show undeclared activities changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_show_recent_search) -> {
                        PreferencesManager.setShowRecentSearch(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        if (showingRecent || (isChecked && searchBoxActive && currentQuery.isEmpty())) {
                            applySearchFilter()
                        }
                        LogManager.info(requireContext(), "Show recent search changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_allow_system_ops) -> {
                        PreferencesManager.setAllowSystemOps(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        LogManager.info(requireContext(), "Allow system app operations changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_google_services) -> {
                        handleGoogleServicesToggle(isChecked)
                    }
                    switchItem.title == getString(R.string.pref_auto_update) -> {
                        PreferencesManager.setAutoUpdate(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        LogManager.info(requireContext(), "Auto update changed to $isChecked")
                    }
                    switchItem.title == getString(R.string.pref_dangerous_packages_warning) -> {
                        PreferencesManager.setDangerousPackagesWarning(requireContext(), isChecked)
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                        if (isChecked) {
                            DangerousPackageChecker.invalidateCache()
                            val count = DangerousPackageChecker.getDangerousPackages(requireContext()).size
                            LogManager.info(requireContext(), "Dangerous package warning enabled", "Loaded $count packages")
                        }
                        LogManager.info(requireContext(), "Dangerous packages warning changed to $isChecked")
                    }
                }
            },
            onStorageGrantClick = {
                grantStoragePermission()
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter

        binding.recyclerView.post {
            if (isAdded && view != null) {
                updateShizukuStatus()
                restoreScrollPosition()
            }
        }
    }

    private fun refreshGoogleServiceStatus() {
        if (!::adapter.isInitialized) return
        val items = allSettingItems

        val gmsAvailable = isGmsAvailable()
        val gmsEnabled = if (gmsAvailable) checkGmsStatus() else false

        for (i in items.indices) {
            val item = items[i]
            if (item is SettingItem.SwitchItem &&
                item.title == getString(R.string.pref_google_services)) {
                items[i] = item.copy(isChecked = gmsEnabled, isEnabled = gmsAvailable)
                break
            }
        }

        val adapterItems = adapter.items
        for (i in adapterItems.indices) {
            val item = adapterItems[i]
            if (item is SettingItem.SwitchItem &&
                item.title == getString(R.string.pref_google_services)) {
                adapterItems[i] = item.copy(isChecked = gmsEnabled, isEnabled = gmsAvailable)
                adapter.notifyItemChanged(i)
                break
            }
        }
    }

    private fun updateGoogleServiceSwitch(enable: Boolean) {
        if (!::adapter.isInitialized) return
        val items = adapter.items
        if (items.isEmpty()) return

        for (i in items.indices) {
            val item = items[i]
            if (item is SettingItem.SwitchItem &&
                item.title == getString(R.string.pref_google_services)) {
                items[i] = item.copy(isChecked = enable)
                adapter.notifyItemChanged(i)
                break
            }
        }
    }

    private fun showShizukuProviderDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_shizuku_provider, null)
        val inputEditText = dialogView.findViewById<TextInputEditText>(R.id.provider_input)

        val currentProvider = PreferencesManager.getShizukuProvider(requireContext())
        inputEditText?.setText(currentProvider)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.shizuku_provider_title)
            .setView(dialogView)
            .setPositiveButton(R.string.confirm) { _, _ ->
                val newProvider = inputEditText?.text?.toString()?.trim() ?: ""
                if (newProvider.isNotEmpty()) {
                    PreferencesManager.setShizukuProvider(requireContext(), newProvider)
                    SnackbarHelper.showSnackbar(binding.root, "Shizuku provider updated")
                    LogManager.info(requireContext(), "Shizuku provider changed", newProvider)
                    updateShizukuStatus()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.shizuku_provider_restore_default) { _, _ ->
                PreferencesManager.setShizukuProvider(requireContext(), getString(R.string.shizuku_provider_default))
                inputEditText?.setText(getString(R.string.shizuku_provider_default))
                SnackbarHelper.showSnackbar(binding.root, "Restored default provider")
                LogManager.info(requireContext(), "Shizuku provider restored to default")
                updateShizukuStatus()
            }
            .show()
    }

    private fun showAuthModeDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val options = arrayOf(
            getString(R.string.auth_mode_shizuku),
            getString(R.string.auth_mode_dhizuku),
            getString(R.string.auth_mode_root),
            getString(R.string.auth_mode_adb_command)
        )
        val currentMode = PreferencesManager.getAuthMode(requireContext())
        val currentIndex = when (currentMode) {
            PreferencesManager.AUTH_MODE_DHIZUKU -> 1
            PreferencesManager.AUTH_MODE_ROOT -> 2
            PreferencesManager.AUTH_MODE_ADB_COMMAND -> 3
            else -> 0
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.auth_mode_title)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                val newMode = when (which) {
                    1 -> PreferencesManager.AUTH_MODE_DHIZUKU
                    2 -> PreferencesManager.AUTH_MODE_ROOT
                    3 -> PreferencesManager.AUTH_MODE_ADB_COMMAND
                    else -> PreferencesManager.AUTH_MODE_SHIZUKU
                }
                PreferencesManager.setAuthMode(requireContext(), newMode)
                dialog.dismiss()
                LogManager.info(requireContext(), "Authorization method changed", newMode)
                if (newMode == PreferencesManager.AUTH_MODE_DHIZUKU) {
                    DhizukuManager.init(requireContext())
                    ShizukuManager.ensureDhizukuBound()
                }
                rebuildSettingItems()
                if (newMode == PreferencesManager.AUTH_MODE_ADB_COMMAND) {
                    showAdbCommandDialog()
                }
            }
            .show()
    }

    private fun showAdbCommandDialog() {
        if (!isAdded || view == null) return
        val context = requireContext()
        try {
            val script = AdbShellScriptGenerator.generateScript(context)
            val cmd = AdbShellScriptGenerator.getAdbCommand(context)
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.adb_command_title)
                .setMessage(
                    getString(
                        R.string.adb_command_message,
                        cmd,
                        script.absolutePath
                    )
                )
                .setPositiveButton(R.string.adb_command_copy) { _, _ ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                    if (isAdded && view != null) {
                        SnackbarHelper.showSnackbar(binding.root, getString(R.string.adb_command_copied))
                    }
                }
                .setNegativeButton(R.string.close, null)
                .show()
        } catch (e: Exception) {
            SnackbarHelper.showSnackbar(binding.root, "Failed: ${e.message}")
            LogManager.error(context, "Failed to generate ADB script", e.message)
        }
    }

    private fun showRootSuPathDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_root_su_path, null)
        val inputEditText = dialogView.findViewById<TextInputEditText>(R.id.su_path_input)

        val currentSuPath = PreferencesManager.getRootSuPath(requireContext())
        inputEditText?.setText(currentSuPath)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.root_su_path_title)
            .setView(dialogView)
            .setPositiveButton(R.string.confirm) { _, _ ->
                val newSuPath = inputEditText?.text?.toString()?.trim() ?: ""
                val finalSuPath = if (newSuPath.isEmpty()) {
                    getString(R.string.root_su_path_default)
                } else {
                    newSuPath
                }
                PreferencesManager.setRootSuPath(requireContext(), finalSuPath)
                SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                LogManager.info(requireContext(), "su command changed", finalSuPath)
                rebuildSettingItems()
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.shizuku_provider_restore_default) { _, _ ->
                PreferencesManager.setRootSuPath(requireContext(), getString(R.string.root_su_path_default))
                inputEditText?.setText(getString(R.string.root_su_path_default))
                SnackbarHelper.showSnackbar(binding.root, getString(R.string.setting_saved))
                LogManager.info(requireContext(), "su command restored to default")
                rebuildSettingItems()
            }
            .show()
    }

    private fun rebuildSettingItems() {
        if (!::adapter.isInitialized) return
        allSettingItems = buildSettingItems()
        applySearchFilter()
        binding.recyclerView.post { updateShizukuStatus() }
    }

    private fun grantStoragePermission() {
        if (!checkShizuku()) return

        lifecycleScope.launch {
            try {
                val resultRead = ShizukuManager.executeCommand("pm grant com.buge.appmanager android.permission.READ_EXTERNAL_STORAGE")
                val resultWrite = ShizukuManager.executeCommand("pm grant com.buge.appmanager android.permission.WRITE_EXTERNAL_STORAGE")

                if (resultRead.success && resultWrite.success) {
                    SnackbarHelper.showSnackbar(binding.root, "Storage permissions granted")
                    LogManager.info(requireContext(), "Storage permissions granted")
                } else {
                    val error = if (!resultRead.success) resultRead.error else resultWrite.error
                    SnackbarHelper.showSnackbar(binding.root, "Failed to grant: $error")
                    LogManager.error(requireContext(), "Failed to grant storage permissions", error)
                }
            } catch (e: Exception) {
                SnackbarHelper.showSnackbar(binding.root, "Error: ${e.message}")
                LogManager.error(requireContext(), "Error granting storage permissions", e.message)
            }
        }
    }

    private fun checkShizuku(): Boolean {
        if (!ShizukuManager.isAuthorized()) {
            SnackbarHelper.showSnackbar(
                binding.root,
                getString(R.string.error_no_privilege),
                getString(R.string.request_auth),
                { ShizukuManager.requestAuthorization() }
            )
            return false
        }
        return true
    }

    private fun handleGoogleServicesToggle(enable: Boolean) {
        if (!enable) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.gms_disable_warning_title)
                .setMessage(R.string.gms_disable_warning_message)
                .setPositiveButton(R.string.confirm) { _, _ ->
                    disableGms()
                }
                .setNegativeButton(R.string.cancel) { dialog, _ ->
                    dialog.dismiss()
                    val currentStatus = checkGmsStatus()
                    updateGoogleServiceSwitch(currentStatus)
                    restoreScrollPosition()
                }
                .show()
        } else {
            enableGms()
        }
    }

    private fun disableGms() {
        lifecycleScope.launch {
            try {
                val gmsPackage = "com.google.android.gms"
                val gsfPackage = "com.google.android.gsf"

                val result1 = ShizukuManager.disableApp(gmsPackage)
                val result2 = ShizukuManager.disableApp(gsfPackage)

                if (result1.success && result2.success) {
                    SnackbarHelper.showSnackbar(binding.root, "Google Services disabled")
                    LogManager.info(requireContext(), "Google Services disabled by user")
                    updateGoogleServiceSwitch(false)
                } else {
                    val error = when {
                        !result1.success -> result1.error
                        else -> result2.error
                    }
                    SnackbarHelper.showSnackbar(binding.root, "Failed to disable: $error")
                    LogManager.error(requireContext(), "Failed to disable Google Services", error)
                    val currentStatus = checkGmsStatus()
                    updateGoogleServiceSwitch(currentStatus)
                }
            } catch (e: Exception) {
                SnackbarHelper.showSnackbar(binding.root, "Error: ${e.message}")
                LogManager.error(requireContext(), "Error disabling Google Services", e.message)
                val currentStatus = checkGmsStatus()
                updateGoogleServiceSwitch(currentStatus)
            }
            restoreScrollPosition()
        }
    }

    private fun enableGms() {
        lifecycleScope.launch {
            try {
                val gmsPackage = "com.google.android.gms"
                val gsfPackage = "com.google.android.gsf"

                val result1 = ShizukuManager.enableApp(gmsPackage)
                val result2 = ShizukuManager.enableApp(gsfPackage)

                if (result1.success && result2.success) {
                    SnackbarHelper.showSnackbar(binding.root, "Google Services enabled")
                    LogManager.info(requireContext(), "Google Services enabled by user")
                    updateGoogleServiceSwitch(true)
                } else {
                    val error = when {
                        !result1.success -> result1.error
                        else -> result2.error
                    }
                    SnackbarHelper.showSnackbar(binding.root, "Failed to enable: $error")
                    LogManager.error(requireContext(), "Failed to enable Google Services", error)
                    val currentStatus = checkGmsStatus()
                    updateGoogleServiceSwitch(currentStatus)
                }
            } catch (e: Exception) {
                SnackbarHelper.showSnackbar(binding.root, "Error: ${e.message}")
                LogManager.error(requireContext(), "Error enabling Google Services", e.message)
                val currentStatus = checkGmsStatus()
                updateGoogleServiceSwitch(currentStatus)
            }
            restoreScrollPosition()
        }
    }

    private fun checkGmsStatus(): Boolean {
        return try {
            val packageManager = requireContext().packageManager
            val gmsPackage = "com.google.android.gms"
            val gsfPackage = "com.google.android.gsf"

            val gmsInfo = packageManager.getApplicationInfo(gmsPackage, 0)
            val gsfInfo = packageManager.getApplicationInfo(gsfPackage, 0)

            gmsInfo.enabled && gsfInfo.enabled
        } catch (e: Exception) {
            false
        }
    }

    private fun isGmsAvailable(): Boolean {
        return try {
            val packageManager = requireContext().packageManager
            val gmsPackage = "com.google.android.gms"
            packageManager.getApplicationInfo(gmsPackage, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun buildSettingItems(): MutableList<SettingItem> {
        val showSystemApps = PreferencesManager.getShowSystemApps(requireContext())
        val showUndeclared = PreferencesManager.getShowUndeclaredActivities(requireContext())
        val showDisabledApps = PreferencesManager.getShowDisabledApps(requireContext())
        val showRecentSearch = PreferencesManager.getShowRecentSearch(requireContext())
        val allowSystemOps = PreferencesManager.getAllowSystemOps(requireContext())
        val autoUpdate = PreferencesManager.getAutoUpdate(requireContext())
        val dangerousPackagesWarning = PreferencesManager.getDangerousPackagesWarning(requireContext())
        val currentTheme = PreferencesManager.getThemeMode(requireContext())
        val themeText = when (currentTheme) {
            AppCompatDelegate.MODE_NIGHT_NO -> getString(R.string.pref_theme_light)
            AppCompatDelegate.MODE_NIGHT_YES -> getString(R.string.pref_theme_dark)
            else -> getString(R.string.pref_theme_auto)
        }
        val currentLanguage = LocaleManager.getLanguage(requireContext())
        val languages = LocaleManager.getSupportedLanguages()
        val languageText = languages[currentLanguage] ?: languages[""] ?: "System Default"

        val defaultPage = PreferencesManager.getDefaultPage(requireContext())
        val defaultPageText = when (defaultPage) {
            "apps" -> getString(R.string.default_page_apps)
            "permissions" -> getString(R.string.default_page_permissions)
            "activities" -> getString(R.string.default_page_activities)
            "settings" -> getString(R.string.default_page_settings)
            else -> getString(R.string.default_page_apps)
        }

        val authMode = PreferencesManager.getAuthMode(requireContext())
        val authModeText = when (authMode) {
            PreferencesManager.AUTH_MODE_DHIZUKU -> getString(R.string.auth_mode_dhizuku)
            PreferencesManager.AUTH_MODE_ROOT -> getString(R.string.auth_mode_root)
            PreferencesManager.AUTH_MODE_ADB_COMMAND -> getString(R.string.auth_mode_adb_command)
            else -> getString(R.string.auth_mode_shizuku)
        }
        val rootSuPath = PreferencesManager.getRootSuPath(requireContext())

        val gmsAvailable = isGmsAvailable()
        val gmsEnabled = if (gmsAvailable) checkGmsStatus() else false

        return mutableListOf(
            SettingItem.Header(getString(R.string.settings_group_authorization)),
            SettingItem.Shizuku,
            SettingItem.Normal(
                getString(R.string.pref_auth_mode),
                authModeText,
                R.drawable.ic_auth_method
            ),
            SettingItem.Normal(
                getString(R.string.pref_optional_permissions),
                getString(R.string.pref_optional_permissions_summary),
                R.drawable.ic_security
            ),

            SettingItem.Header(getString(R.string.settings_group_appearance)),
            SettingItem.Normal(getString(R.string.pref_theme), themeText, R.drawable.ic_theme),
            SettingItem.Normal(getString(R.string.pref_language), languageText, R.drawable.ic_language),
            SettingItem.Normal(getString(R.string.pref_default_page), defaultPageText, R.drawable.ic_home_page),
            SettingItem.Normal(getString(R.string.more_options), getString(R.string.more_options_summary), R.drawable.ic_palette),

            SettingItem.Header(getString(R.string.settings_group_apps)),
            SettingItem.SwitchItem(
                getString(R.string.pref_google_services),
                gmsEnabled,
                R.drawable.ic_google_services,
                gmsAvailable
            ),
            SettingItem.SwitchItem(
                getString(R.string.pref_auto_update),
                autoUpdate,
                R.drawable.ic_autoupdate
            ),
            SettingItem.SwitchItem(
                getString(R.string.pref_allow_system_ops),
                allowSystemOps,
                R.drawable.ic_allow_system
            ),
            SettingItem.Normal(
                getString(R.string.pref_restore_apps),
                getString(R.string.pref_restore_apps_summary),
                R.drawable.ic_restore
            ),
            SettingItem.Normal(
                getString(R.string.pref_install_apps),
                getString(R.string.pref_install_apps_summary),
                R.drawable.ic_download
            ),
            SettingItem.Normal(
                getString(R.string.pref_update_options),
                getString(R.string.pref_update_options_summary),
                R.drawable.ic_update
            ),
            SettingItem.Normal(
                getString(R.string.pref_custom_labels),
                getString(R.string.pref_custom_labels_summary),
                R.drawable.ic_tag
            ),
            SettingItem.Normal(
                getString(R.string.pref_backup),
                getString(R.string.pref_backup_summary),
                R.drawable.ic_backup
            ),

            SettingItem.Header(getString(R.string.settings_group_advanced)),
            SettingItem.Normal(
                getString(R.string.pref_shizuku_provider),
                getString(R.string.pref_shizuku_provider_summary),
                R.drawable.ic_shizuku_icon
            ),
            SettingItem.Normal(
                getString(R.string.pref_root_su_path),
                rootSuPath,
                R.drawable.ic_command
            ),
            SettingItem.SwitchItem(
                getString(R.string.pref_dangerous_packages_warning),
                dangerousPackagesWarning,
                R.drawable.ic_warning
            ),
            SettingItem.SwitchItem(getString(R.string.pref_show_disabled_apps), showDisabledApps, R.drawable.ic_disabled_apps),
            SettingItem.SwitchItem(getString(R.string.pref_show_system_apps), showSystemApps, R.drawable.ic_system_apps),
            SettingItem.SwitchItem(getString(R.string.pref_show_undeclared_activities), showUndeclared, R.drawable.ic_undeclared),
            SettingItem.SwitchItem(getString(R.string.pref_show_recent_search), showRecentSearch, R.drawable.ic_search),
            SettingItem.Normal(getString(R.string.pref_logging), getString(R.string.pref_logging_summary), R.drawable.ic_log),

            SettingItem.Header(getString(R.string.settings_group_about)),
            SettingItem.About(getVersionName()),
            SettingItem.AboutMore(getString(R.string.about_more), getString(R.string.about_more_summary))
        )
    }

    private fun getVersionName(): String {
        return try {
            val packageInfo = requireContext().packageManager.getPackageInfo(requireContext().packageName, 0)
            "v${packageInfo.versionName}"
        } catch (e: Exception) {
            "v3.6.11"
        }
    }

    private fun updateShizukuStatus() {
        if (!isAdded || view == null) return
        try {
            val authMode = PreferencesManager.getAuthMode(requireContext())
            val isRootMode = authMode == PreferencesManager.AUTH_MODE_ROOT
            val isDhizukuMode = authMode == PreferencesManager.AUTH_MODE_DHIZUKU
            val isAdbCommandMode = authMode == PreferencesManager.AUTH_MODE_ADB_COMMAND

            val statusText: String
            val iconRes: Int
            val buttonEnabled: Boolean
            val buttonText: String
            val statusColor: Int
            val titleText: String
            val descText: String

            if (isRootMode) {
                val rootAvailable = ShizukuManager.isRootAvailable()
                if (rootAvailable) {
                    statusText = getString(R.string.root_status_ok)
                    statusColor = ContextCompat.getColor(requireContext(), R.color.color_granted)
                    iconRes = R.drawable.ic_shield
                } else {
                    statusText = getString(R.string.root_status_not_ok)
                    statusColor = ContextCompat.getColor(requireContext(), com.google.android.material.R.color.design_default_color_error)
                    iconRes = R.drawable.ic_shield_badge_x
                }
                buttonEnabled = false
                buttonText = if (rootAvailable) {
                    getString(R.string.shizuku_authorized)
                } else {
                    getString(R.string.not_authorized)
                }
                titleText = getString(R.string.root_authorization_title)
                descText = getString(R.string.root_authorization_desc)
            } else if (isDhizukuMode) {
                val isAuthorized = ShizukuManager.isDhizukuAuthorized()

                if (isAuthorized) {
                    statusText = getString(R.string.dhizuku_status_ok)
                    iconRes = R.drawable.ic_shield
                    buttonEnabled = false
                    buttonText = getString(R.string.shizuku_authorized)
                    statusColor = ContextCompat.getColor(requireContext(), R.color.color_granted)
                } else {
                    statusText = getString(R.string.dhizuku_status_no_auth)
                    iconRes = R.drawable.ic_shield_badge_x
                    buttonEnabled = true
                    buttonText = getString(R.string.dhizuku_request_auth)
                    statusColor = ContextCompat.getColor(requireContext(), com.google.android.material.R.color.design_default_color_error)
                }
                titleText = getString(R.string.dhizuku_title)
                descText = getString(R.string.dhizuku_desc)
            } else if (isAdbCommandMode) {
                val isAvailable = ShizukuManager.isAdbCommandAvailable()

                if (isAvailable) {
                    statusText = getString(R.string.adb_command_service_running)
                    iconRes = R.drawable.ic_shield
                    buttonEnabled = true
                    buttonText = getString(R.string.adb_command_show_command)
                    statusColor = ContextCompat.getColor(requireContext(), R.color.color_granted)
                } else {
                    statusText = getString(R.string.adb_command_service_not_running)
                    iconRes = R.drawable.ic_shield_badge_x
                    buttonEnabled = true
                    buttonText = getString(R.string.adb_command_show_command)
                    statusColor = ContextCompat.getColor(requireContext(), com.google.android.material.R.color.design_default_color_error)
                }
                titleText = getString(R.string.adb_command_title)
                descText = getString(R.string.adb_command_desc)
            } else {
                val isAvailable = ShizukuManager.isShizukuAvailable()
                val hasPermission = ShizukuManager.hasShizukuPermission()

                when {
                    isAvailable && hasPermission -> {
                        statusText = getString(R.string.shizuku_status_ok)
                        iconRes = R.drawable.ic_shield
                        buttonEnabled = false
                        buttonText = getString(R.string.shizuku_authorized)
                        statusColor = ContextCompat.getColor(requireContext(), R.color.color_granted)
                    }
                    isAvailable && !hasPermission -> {
                        statusText = getString(R.string.shizuku_status_no_auth)
                        iconRes = R.drawable.ic_shield_badge_x
                        buttonEnabled = true
                        buttonText = getString(R.string.shizuku_request_auth)
                        statusColor = ContextCompat.getColor(requireContext(), com.google.android.material.R.color.design_default_color_error)
                    }
                    else -> {
                        statusText = getString(R.string.shizuku_status_not_running)
                        iconRes = R.drawable.ic_shield_badge_x
                        buttonEnabled = true
                        buttonText = getString(R.string.shizuku_request_auth)
                        statusColor = ContextCompat.getColor(requireContext(), com.google.android.material.R.color.design_default_color_error)
                    }
                }
                titleText = getString(R.string.shizuku_title)
                descText = getString(R.string.shizuku_desc)
            }

            val recyclerView = binding.recyclerView
            for (i in 0 until (recyclerView.adapter?.itemCount ?: 0)) {
                val holder = recyclerView.findViewHolderForAdapterPosition(i)
                if (holder is SettingsAdapter.ShizukuViewHolder) {
                    val itemView = holder.itemView
                    val shizukuIcon = itemView.findViewById<ImageView>(R.id.shizuku_icon)
                    val shizukuTitle = itemView.findViewById<TextView>(R.id.shizuku_title)
                    val shizukuStatusText = itemView.findViewById<TextView>(R.id.shizuku_status_text)
                    val shizukuDesc = itemView.findViewById<TextView>(R.id.shizuku_desc)
                    val requestButton = itemView.findViewById<MaterialButton>(R.id.btn_request_shizuku)

                    shizukuIcon?.setImageResource(iconRes)
                    shizukuIcon?.setColorFilter(null)
                    shizukuTitle?.text = titleText
                    shizukuStatusText?.text = statusText
                    shizukuStatusText?.setTextColor(statusColor)
                    shizukuDesc?.text = descText
                    requestButton?.isEnabled = buttonEnabled
                    requestButton?.text = buttonText
                    requestButton?.setOnClickListener {
                        when {
                            isRootMode -> {
                                SnackbarHelper.showSnackbar(binding.root, getString(R.string.root_authorization_desc))
                            }
                            isDhizukuMode -> {
                                DhizukuManager.requestDhizukuPermission()
                                binding.root.postDelayed({ updateShizukuStatus() }, 800)
                            }
                            isAdbCommandMode -> {
                                showAdbCommandDialog()
                            }
                            else -> {
                                if (!ShizukuManager.isShizukuAvailable()) {
                                    showShizukuGuideDialog()
                                } else {
                                    ShizukuManager.requestShizukuPermission()
                                }
                            }
                        }
                    }
                    break
                }
            }
        } catch (e: Exception) {
        }
    }

    private fun showShizukuGuideDialog() {
        if (!isAdded || view == null) return

        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_shizuku_guide, null)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setCancelable(true)
            .create()

        val btnOpenShizuku = dialogView.findViewById<View>(R.id.btn_open_shizuku)
        val btnDownloadShizuku = dialogView.findViewById<View>(R.id.btn_download_shizuku)
        val btnCancel = dialogView.findViewById<View>(R.id.btn_cancel)

        if (btnOpenShizuku == null || btnDownloadShizuku == null || btnCancel == null) {
            dialog.dismiss()
            return
        }

        btnOpenShizuku.setOnClickListener {
            try {
                val provider = PreferencesManager.getShizukuProvider(requireContext())
                val intent = requireContext().packageManager.getLaunchIntentForPackage(provider)
                if (intent != null) {
                    startActivity(intent)
                } else {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
                    startActivity(webIntent)
                }
            } catch (e: Exception) {
                try {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
                    startActivity(webIntent)
                } catch (e2: Exception) {
                    SnackbarHelper.showSnackbar(binding.root, "Cannot open Shizuku")
                }
            }
            dialog.dismiss()
        }

        btnDownloadShizuku.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
                startActivity(intent)
            } catch (e: Exception) {
                SnackbarHelper.showSnackbar(binding.root, "Cannot open browser")
            }
            dialog.dismiss()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showThemeDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val options = arrayOf(
            getString(R.string.pref_theme_light),
            getString(R.string.pref_theme_dark),
            getString(R.string.pref_theme_auto)
        )
        val currentMode = PreferencesManager.getThemeMode(requireContext())
        val currentIndex = when (currentMode) {
            AppCompatDelegate.MODE_NIGHT_NO -> 0
            AppCompatDelegate.MODE_NIGHT_YES -> 1
            else -> 2
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pref_theme)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                val mode = when (which) {
                    0 -> AppCompatDelegate.MODE_NIGHT_NO
                    1 -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                PreferencesManager.setThemeMode(requireContext(), mode)
                AppCompatDelegate.setDefaultNightMode(mode)
                dialog.dismiss()

                val isEnglish = Locale.getDefault().language == "en"
                FontOverrideHelper.setEnglishLocaleFlag(isEnglish)
                fontApplied = false

                requireActivity().recreate()
            }
            .show()
    }

    private fun showLanguageDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val languages = LocaleManager.getSupportedLanguages()
        val options = languages.values.toTypedArray()
        val codes = languages.keys.toList()
        val currentCode = LocaleManager.getLanguage(requireContext())
        val currentIndex = codes.indexOf(currentCode).takeIf { it >= 0 } ?: 0

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pref_language)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                val selectedCode = codes[which]
                pendingLanguageCode = selectedCode
                dialog.dismiss()

                showRestartDialog(
                    title = getString(R.string.restart_required),
                    message = getString(R.string.language_changed_restart)
                ) {
                    LocaleManager.setLanguage(requireContext(), selectedCode)

                    val isEnglish = when (selectedCode) {
                        "", "en" -> true
                        else -> {
                            val locale = if (selectedCode.isEmpty()) Locale.getDefault() else Locale(selectedCode)
                            locale.language == "en"
                        }
                    }
                    FontOverrideHelper.setEnglishLocaleFlag(isEnglish)
                    fontApplied = false

                    restartApp()
                }
            }
            .show()
    }

    private fun showDefaultPageDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val options = arrayOf(
            getString(R.string.default_page_apps),
            getString(R.string.default_page_permissions),
            getString(R.string.default_page_activities),
            getString(R.string.default_page_settings)
        )
        val defaultPage = PreferencesManager.getDefaultPage(requireContext())
        val currentIndex = when (defaultPage) {
            "apps" -> 0
            "permissions" -> 1
            "activities" -> 2
            "settings" -> 3
            else -> 0
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.default_page_title)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                val page = when (which) {
                    0 -> "apps"
                    1 -> "permissions"
                    2 -> "activities"
                    3 -> "settings"
                    else -> "apps"
                }
                val oldPage = PreferencesManager.getDefaultPage(requireContext())
                PreferencesManager.setDefaultPage(requireContext(), page)
                dialog.dismiss()

                if (oldPage != page) {
                    showRestartDialog(
                        title = getString(R.string.restart_required),
                        message = getString(R.string.restart_required_message)
                    ) {
                        restartApp()
                    }
                }
            }
            .show()
    }

    private fun showRestartDialog(title: String, message: String, onConfirm: () -> Unit) {
        if (!isAdded || view == null) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(getString(R.string.restart_now)) { _, _ ->
                onConfirm.invoke()
            }
            .setNegativeButton(getString(R.string.later), null)
            .show()
    }

    private fun restartApp() {
        val intent = Intent(requireContext(), MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        requireActivity().finish()
    }

    private fun showAboutDialog() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_about, null)
        val websiteItem = view.findViewById<View>(R.id.website_item)
        val githubItem = view.findViewById<View>(R.id.github_item)
        val fdroidItem = view.findViewById<View>(R.id.fdroid_item)
        val telegramItem = view.findViewById<View>(R.id.telegram_item)
        val updateItem = view.findViewById<View>(R.id.update_item)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.about)
            .setView(view)
            .setPositiveButton(R.string.close, null)
            .show()

        websiteItem.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://bugestudioteam.github.io/appmanager")
            }
            startActivity(intent)
        }

        githubItem.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://github.com/BugeStudioTeam/Buge-App-Manager")
            }
            startActivity(intent)
        }

        fdroidItem.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://f-droid.org/packages/com.buge.appmanager/")
            }
            startActivity(intent)
        }

        telegramItem.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://t.me/bugestudio")
            }
            startActivity(intent)
        }

        updateItem.setOnClickListener {
            dialog.dismiss()
            checkForUpdate()
        }
    }

    private fun checkForUpdate() {
        if (!isAdded || view == null) return
        saveScrollPosition()
        val loadingDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.checking_for_update)
            .setMessage(R.string.please_wait)
            .setCancelable(false)
            .create()
        loadingDialog.show()

        lifecycleScope.launch {
            try {
                val releaseInfo = UpdateChecker.checkForUpdates(requireContext())
                loadingDialog.dismiss()

                if (releaseInfo != null) {
                    UpdateChecker.showUpdateDialog(
                        requireContext(),
                        releaseInfo,
                        onDownload = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(releaseInfo.apkDownloadUrl))
                            startActivity(intent)
                        }
                    )
                } else {
                    UpdateChecker.showNoUpdateDialog(requireContext())
                }
            } catch (e: Exception) {
                loadingDialog.dismiss()
                UpdateChecker.showErrorDialog(requireContext(), e.message)
            }
        }
    }

    private fun runSpringEnterAnimation() {
        if (!isAdded || view == null) return
        binding.recyclerView.alpha = 0f
        binding.recyclerView.translationY = 30f
        binding.recyclerView.post {
            if (isAdded && view != null) {
                SpringAnimationHelper.animateAlpha(binding.recyclerView, 1f)
                SpringAnimationHelper.animateTranslationY(binding.recyclerView, 0f)
                restoreScrollPosition()
            }
        }
    }
}
