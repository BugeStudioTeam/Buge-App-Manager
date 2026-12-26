// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.buge.appmanager.AppDetailActivity
import com.buge.appmanager.BaseActivity
import com.buge.appmanager.R
import com.buge.appmanager.util.MarqueeHelper
import com.buge.appmanager.adapter.AppsAdapter
import com.buge.appmanager.adapter.AppsItem
import com.buge.appmanager.databinding.FragmentAppsBinding
import com.buge.appmanager.model.AppFilter
import com.buge.appmanager.model.AppInfo
import com.buge.appmanager.model.AppSortOrder
import com.buge.appmanager.shizuku.ShizukuManager
import com.buge.appmanager.util.CustomLabelManager
import com.buge.appmanager.util.FontOverrideHelper
import com.buge.appmanager.util.LogManager
import com.buge.appmanager.util.PreferencesManager
import com.buge.appmanager.util.SnackbarHelper
import com.buge.appmanager.util.SplitPaneController
import com.buge.appmanager.viewmodel.AppsViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AppsFragment : Fragment(), AppDetailFragment.OnDetailCloseListener {

    private var _binding: FragmentAppsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AppsViewModel by viewModels()
    private lateinit var adapter: AppsAdapter
    private var fontApplied = false
    private var allApps: List<AppInfo> = emptyList()
    private var selectedLabelId: String? = null
    private var currentFilter: AppFilter = AppFilter.ALL
    private var isUpdatingChips = false
    private var isProgrammaticSearchChange = false
    private var searchQuery: String = ""

    private var tempZipFile: File? = null
    private var shareJob: Job? = null
    private var progressDialog: AlertDialog? = null
    private var isShareCancelled = false

    private var savedScrollPosition: Int = 0
    private var savedScrollOffset: Int = 0
    private var isRestoringScroll = false

    private var splitController: SplitPaneController? = null
    private var isTabletMode = false

    private val detailContainerId = 1001

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        MarqueeHelper.apply(binding.root)

        isTabletMode = isLargeScreen()

        setupSplitPane()
        setupRecyclerView()
        setupBackPressedCallback()
        setupSearch()
        setupFilters()
        setupBatchActions()
        setupLabelChips()
        setupToolbarMenu()
        observeViewModel()

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadApps()
        }
    }

    override fun onResume() {
        super.onResume()
        if (activity is BaseActivity && !fontApplied) {
            FontOverrideHelper.applyToActivity(activity as BaseActivity)
            fontApplied = true
        }
        updateDisabledChipVisibility()
        setupLabelChips()
        viewModel.loadApps()
        restoreScrollPosition()
    }

    override fun onPause() {
        super.onPause()
        saveScrollPosition()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        shareJob?.cancel()
        cleanupTempFiles()
        dismissProgressDialog()
        _binding = null
    }

    override fun onDetailClose() {
        closeDetailPane()
    }

    private fun isLargeScreen(): Boolean {
        val displayMetrics = resources.displayMetrics
        val widthDp = displayMetrics.widthPixels / displayMetrics.density
        return widthDp >= 600
    }

    private fun setupSplitPane() {
        if (!isTabletMode) {
            binding.detailPane.visibility = View.GONE
            binding.splitDivider.visibility = View.GONE
            return
        }
        splitController = SplitPaneController(
            listPane = binding.listPane,
            divider = binding.splitDivider,
            detailPane = binding.detailPane
        ) {
        }
    }

    private fun openDetailInPane(packageName: String) {
        val controller = splitController ?: return
        saveScrollPosition()
        if (binding.detailPane.id != detailContainerId) {
            binding.detailPane.id = detailContainerId
        }
        val fragment = AppDetailFragment.newInstance(packageName)
        controller.open(childFragmentManager, detailContainerId, fragment, "detail_$packageName")
    }

    private fun closeDetailPane(): Boolean {
        val controller = splitController ?: return false
        if (!controller.isOpen()) return false
        controller.close(childFragmentManager, detailContainerId)
        binding.recyclerView.post {
            val layoutManager = binding.recyclerView.layoutManager as? LinearLayoutManager
            layoutManager?.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
        }
        return true
    }

    private fun cleanupTempFiles() {
        try {
            tempZipFile?.let {
                if (it.exists()) {
                    it.delete()
                    LogManager.debug(requireContext(), "Cleaned up temp zip file", it.name)
                }
                tempZipFile = null
            }
            val cacheDir = File(requireContext().externalCacheDir ?: requireContext().cacheDir, "apk_cache")
            val files = cacheDir.listFiles { file ->
                file.name.endsWith(".zip") || file.name.endsWith(".apks") || file.name.endsWith(".apk")
            }
            files?.forEach { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
        } catch (e: Exception) {
        }
    }

    private fun dismissProgressDialog() {
        try {
            progressDialog?.dismiss()
        } catch (e: Exception) {
        }
        progressDialog = null
    }

    private fun setupRecyclerView() {
        if (!isAdded || view == null) return
        adapter = AppsAdapter(
            onAppClick = { app -> openAppDetail(app) },
            onSelectionChanged = { count ->
                updateSelectionUI(count)
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter
    }

    private fun setupBackPressedCallback() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isTabletMode && closeDetailPane()) {
                    return
                }
                if (adapter.isInSelectionMode()) {
                    adapter.clearSelection()
                    adapter.setSelectionMode(false)
                    hideBatchActionBar()
                    return
                }

                if (selectedLabelId != null) {
                    isUpdatingChips = true
                    for (i in 0 until binding.labelChipGroup.childCount) {
                        val chip = binding.labelChipGroup.getChildAt(i) as? MaterialButton
                        chip?.isChecked = false
                    }
                    selectedLabelId = null
                    isUpdatingChips = false

                    binding.filterChipGroup.check(R.id.chip_all)
                    currentFilter = AppFilter.ALL
                    applyFilter(currentFilter)
                    return
                }

                val searchText = binding.searchEditText.text.toString()
                if (searchText.isNotEmpty()) {
                    binding.searchEditText.setText("")
                    searchQuery = ""
                    applyFilter(currentFilter)
                    return
                }

                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)
    }

    private fun setupToolbarMenu() {
        binding.toolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_sort -> {
                    showSortDialog()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupSearch() {
        val searchEditText = binding.searchEditText
        val btnClear = binding.btnClearSearch

        searchEditText.addTextChangedListener { text ->
            if (adapter.isInSelectionMode()) {
                adapter.clearSelection()
                adapter.setSelectionMode(false)
                hideBatchActionBar()
            }

            searchQuery = text?.toString()?.trim() ?: ""
            btnClear.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
            if (isProgrammaticSearchChange) return@addTextChangedListener

            val labelId = selectedLabelId
            if (labelId != null) {
                applyLabelFilter(labelId)
            } else {
                applyFilter(currentFilter)
            }
        }

        btnClear.setOnClickListener {
            if (adapter.isInSelectionMode()) {
                adapter.clearSelection()
                adapter.setSelectionMode(false)
                hideBatchActionBar()
            }

            searchEditText.setText("")
            searchQuery = ""
            searchEditText.requestFocus()
            val labelId = selectedLabelId
            if (labelId != null) {
                applyLabelFilter(labelId)
            } else {
                applyFilter(currentFilter)
            }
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

    private fun setupFilters() {
        if (!isAdded || view == null) return
        binding.filterChipGroup.addOnButtonCheckedListener(
            MaterialButtonToggleGroup.OnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked || isUpdatingChips) return@OnButtonCheckedListener

                isUpdatingChips = true
                for (i in 0 until binding.labelChipGroup.childCount) {
                    val chip = binding.labelChipGroup.getChildAt(i) as? MaterialButton
                    chip?.isChecked = false
                }
                selectedLabelId = null
                isUpdatingChips = false

                val filter = when (checkedId) {
                    R.id.chip_user -> AppFilter.USER
                    R.id.chip_system -> AppFilter.SYSTEM
                    R.id.chip_disabled -> AppFilter.DISABLED
                    R.id.chip_favorite -> AppFilter.FAVORITE
                    else -> AppFilter.ALL
                }
                if (adapter.isInSelectionMode()) {
                    adapter.clearSelection()
                    adapter.setSelectionMode(false)
                    hideBatchActionBar()
                }
                clearSearchText()
                applyFilter(filter)
            }
        )

        binding.labelChipGroup.addOnButtonCheckedListener(
            MaterialButtonToggleGroup.OnButtonCheckedListener { group, checkedId, isChecked ->
                if (isUpdatingChips) return@OnButtonCheckedListener

                if (!isChecked) {
                    if (group.checkedButtonId != View.NO_ID) {
                        return@OnButtonCheckedListener
                    }
                    val previousLabelId = selectedLabelId
                    if (previousLabelId != null) {
                        isUpdatingChips = true
                        try {
                            for (i in 0 until group.childCount) {
                                val button = group.getChildAt(i) as? MaterialButton
                                if (button != null && button.tag == previousLabelId) {
                                    button.isChecked = true
                                }
                            }
                        } finally {
                            isUpdatingChips = false
                        }
                        selectCustomLabel(previousLabelId)
                    }
                    return@OnButtonCheckedListener
                }

                val button = group.findViewById<MaterialButton>(checkedId)
                    ?: return@OnButtonCheckedListener
                val labelId = button.tag as? String
                    ?: return@OnButtonCheckedListener
                selectCustomLabel(labelId)
            }
        )

        updateDisabledChipVisibility()
    }

    private fun updateDisabledChipVisibility() {
        if (!isAdded || view == null) return
        val chip = binding.filterChipGroup.findViewById<MaterialButton>(R.id.chip_disabled) ?: return
        val showDisabled = PreferencesManager.getShowDisabledApps(requireContext())
        chip.visibility = if (showDisabled) View.VISIBLE else View.GONE

        if (!showDisabled && binding.filterChipGroup.checkedButtonId == R.id.chip_disabled) {
            isUpdatingChips = true
            binding.filterChipGroup.check(R.id.chip_all)
            currentFilter = AppFilter.ALL
            isUpdatingChips = false
            applyFilter(currentFilter)
        }
    }

    private fun setupLabelChips() {
        val labels = CustomLabelManager.getLabels(requireContext())
        val chipGroup = binding.labelChipGroup

        if (selectedLabelId != null && labels.none { it.id == selectedLabelId }) {
            selectedLabelId = null
        }

        isUpdatingChips = true
        try {
            chipGroup.clearChecked()
            chipGroup.removeAllViews()

            if (labels.isNotEmpty()) {
                chipGroup.visibility = View.VISIBLE
                binding.labelDivider.visibility = View.VISIBLE

                for (label in labels) {
                    val button = layoutInflater.inflate(R.layout.button_label, chipGroup, false) as MaterialButton
                    button.text = label.name
                    button.id = View.generateViewId()
                    button.tag = label.id
                    button.isClickable = true
                    button.isFocusable = true

                    val typeface = FontOverrideHelper.getTypefaceByStyle(android.graphics.Typeface.NORMAL)
                    if (typeface != null) {
                        button.typeface = typeface
                    }

                    chipGroup.addView(button)
                    button.isChecked = selectedLabelId == label.id
                }
            } else {
                chipGroup.visibility = View.GONE
                binding.labelDivider.visibility = View.GONE
            }
        } finally {
            isUpdatingChips = false
        }
    }

    private fun selectCustomLabel(labelId: String) {
        if (!isAdded || view == null) return

        isUpdatingChips = true
        try {
            selectedLabelId = labelId
            binding.filterChipGroup.clearChecked()
        } finally {
            isUpdatingChips = false
        }

        clearSearchText()
        applyLabelFilter(labelId)
    }

    private fun clearSearchText() {
        if (!isAdded || view == null) return

        if (binding.searchEditText.text.isNullOrEmpty()) {
            searchQuery = ""
            binding.btnClearSearch.visibility = View.GONE
            return
        }

        isProgrammaticSearchChange = true
        try {
            binding.searchEditText.setText("")
        } finally {
            isProgrammaticSearchChange = false
        }
        searchQuery = ""
        binding.btnClearSearch.visibility = View.GONE
    }

    private fun applyLabelFilter(labelId: String) {
        val label = CustomLabelManager.getLabelById(requireContext(), labelId)
        if (label != null) {
            val labelApps = allApps.filter { label.appPackages.contains(it.packageName) }
            val filteredApps = if (searchQuery.isEmpty()) {
                labelApps
            } else {
                labelApps.filter {
                    it.appName.contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
                }
            }
            val items = filteredApps.map { AppsItem(it) }
            adapter.submitList(items)
            if (!isRestoringScroll) {
                binding.recyclerView.scrollToPosition(0)
            }
            val isEmpty = filteredApps.isEmpty()
            binding.emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.recyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }
    }

    private fun applyFilter(filter: AppFilter) {
        currentFilter = filter

        val filtered = when (filter) {
            AppFilter.ALL -> allApps
            AppFilter.USER -> allApps.filter { !it.isSystemApp }
            AppFilter.SYSTEM -> allApps.filter { it.isSystemApp }
            AppFilter.DISABLED -> allApps.filter { !it.isEnabled }
            AppFilter.FAVORITE -> allApps.filter { PreferencesManager.isFavoriteApp(requireContext(), it.packageName) }
        }

        val finalList = if (searchQuery.isNotEmpty()) {
            filtered.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
            }
        } else {
            filtered
        }

        val items = finalList.map { AppsItem(it) }
        adapter.submitList(items)
        if (!isRestoringScroll) {
            binding.recyclerView.scrollToPosition(0)
        }
        val isEmpty = finalList.isEmpty()
        binding.emptyState.visibility = if (isEmpty && allApps.isNotEmpty()) View.VISIBLE else View.GONE
        binding.recyclerView.visibility = if (isEmpty && allApps.isNotEmpty()) View.GONE else View.VISIBLE
        binding.swipeRefresh.isRefreshing = false
    }

    private fun setupBatchActions() {
        if (!isAdded || view == null) return

        binding.btnSelectAll.setOnClickListener {
            val itemCount = adapter.itemCount
            if (itemCount > 0) {
                adapter.selectAll()
            }
        }

        binding.btnClearSelection.setOnClickListener {
            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()
        }

        binding.btnBatchUninstall.setOnClickListener {
            val selected = adapter.getSelectedItems()
            if (selected.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.uninstall)
                .setMessage(getString(R.string.batch_uninstall_confirm, selected.size))
                .setPositiveButton(R.string.confirm) { _, _ ->
                    batchUninstall(selected)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnBatchForceStop.setOnClickListener {
            val selected = adapter.getSelectedItems()
            if (selected.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.force_stop)
                .setMessage("Force stop ${selected.size} selected app(s)?")
                .setPositiveButton(R.string.confirm) { _, _ ->
                    batchForceStop(selected)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnBatchDisable.setOnClickListener {
            val selected = adapter.getSelectedItems().filter { it.isEnabled }
            if (selected.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.disable_app)
                .setMessage("Disable ${selected.size} selected app(s)?")
                .setPositiveButton(R.string.confirm) { _, _ ->
                    batchDisable(selected)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnBatchEnable.setOnClickListener {
            val selected = adapter.getSelectedItems().filter { !it.isEnabled }
            if (selected.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.enable_app)
                .setMessage("Enable ${selected.size} selected app(s)?")
                .setPositiveButton(R.string.confirm) { _, _ ->
                    batchEnable(selected)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnBatchShare.setOnClickListener {
            val selected = adapter.getSelectedItems()
            if (selected.isEmpty()) return@setOnClickListener

            if (selected.size > 20) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Share APKs")
                    .setMessage("You are about to share ${selected.size} APKs. This may take a while and create a large zip file. Continue?")
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        batchShareApks(selected)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            } else {
                batchShareApks(selected)
            }
        }
    }

    private fun batchShareApks(apps: List<AppInfo>) {
        if (!checkShizuku()) return

        adapter.clearSelection()
        adapter.setSelectionMode(false)
        hideBatchActionBar()

        isShareCancelled = false
        shareJob?.cancel()

        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_share_progress, null)
        val progressBar = dialogView.findViewById<LinearProgressIndicator>(R.id.share_progress_bar)
        val progressText = dialogView.findViewById<TextView>(R.id.share_progress_text)
        val fileNameText = dialogView.findViewById<TextView>(R.id.share_file_name_text)

        progressDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Packaging APKs...")
            .setView(dialogView)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ ->
                isShareCancelled = true
                shareJob?.cancel()
                dismissProgressDialog()
                cleanupTempFiles()
                SnackbarHelper.showSnackbar(binding.root, "Share cancelled")
                LogManager.info(requireContext(), "APK share cancelled by user")
            }
            .show()

        binding.batchActionScroll.visibility = View.GONE
        binding.loadingOverlay.visibility = View.VISIBLE

        shareJob = lifecycleScope.launch {
            try {
                val result = createApkZipWithProgress(apps, progressBar, progressText, fileNameText)
                if (result != null && !isShareCancelled) {
                    tempZipFile = result
                    dismissProgressDialog()
                    shareZipFile(result, apps.size)
                } else if (isShareCancelled) {
                    dismissProgressDialog()
                    cleanupTempFiles()
                } else {
                    dismissProgressDialog()
                    SnackbarHelper.showSnackbar(binding.root, "Failed to create zip file")
                }
            } catch (e: Exception) {
                dismissProgressDialog()
                cleanupTempFiles()
                SnackbarHelper.showSnackbar(binding.root, "Share failed: ${e.message}")
                LogManager.error(requireContext(), "Batch share failed", e.message)
            } finally {
                binding.loadingOverlay.visibility = View.GONE
                if (!isShareCancelled) {
                    hideBatchActionBar()
                }
            }
        }
    }

    private suspend fun createApkZipWithProgress(
        apps: List<AppInfo>,
        progressBar: LinearProgressIndicator,
        progressText: TextView,
        fileNameText: TextView
    ): File? = withContext(Dispatchers.IO) {
        try {
            val cacheDir = File(requireContext().externalCacheDir ?: requireContext().cacheDir, "apk_cache").apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val zipFile = File(cacheDir, "apks_${timestamp}.zip")

            val oldZips = cacheDir.listFiles { file -> file.name.endsWith(".zip") || file.name.endsWith(".apks") || file.name.endsWith(".apk") }
            oldZips?.forEach { if (it.exists()) it.delete() }

            var successCount = 0
            var failCount = 0
            val totalApps = apps.size

            val appFiles = mutableMapOf<String, File>()

            for (app in apps) {
                if (isShareCancelled) {
                    return@withContext null
                }

                try {
                    val isSplit = isSplitApk(app.packageName)
                    val appName = app.appName
                    val safeAppName = appName
                        .replace("/", "_")
                        .replace("\\", "_")
                        .replace(":", "_")
                        .replace("?", "_")
                        .replace("*", "_")
                        .replace(" ", "_")
                        .replace("'", "_")
                        .replace("\"", "_")

                    if (isSplit) {
                        val apksFile = createSplitApkFile(app.packageName, safeAppName, cacheDir)
                        if (apksFile != null && apksFile.exists()) {
                            appFiles[app.packageName] = apksFile
                            successCount++
                        } else {
                            failCount++
                        }
                    } else {
                        val applicationInfo = requireContext().packageManager.getApplicationInfo(app.packageName, 0)
                        val sourcePath = applicationInfo.sourceDir
                        if (!sourcePath.isNullOrEmpty()) {
                            val sourceFile = File(sourcePath)
                            if (sourceFile.exists()) {
                                val apkFile = File(cacheDir, "${safeAppName}.apk")
                                sourceFile.copyTo(apkFile, overwrite = true)
                                appFiles[app.packageName] = apkFile
                                successCount++
                            } else {
                                failCount++
                            }
                        } else {
                            failCount++
                        }
                    }
                } catch (e: Exception) {
                    failCount++
                    LogManager.warning(requireContext(), "Failed to process app for sharing", "Package: ${app.packageName}, Error: ${e.message}")
                }
            }

            if (appFiles.isEmpty()) {
                LogManager.error(requireContext(), "No valid APK files to share", "Total apps: $totalApps")
                return@withContext null
            }

            val totalFiles = appFiles.size

            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                var processedFiles = 0

                for ((packageName, file) in appFiles) {
                    if (isShareCancelled) {
                        zos.close()
                        zipFile.delete()
                        return@withContext null
                    }

                    try {
                        if (!file.exists()) {
                            continue
                        }

                        val entry = ZipEntry(file.name)
                        zos.putNextEntry(entry)

                        BufferedInputStream(FileInputStream(file)).use { input ->
                            val buffer = ByteArray(8192)
                            var length: Int
                            while (input.read(buffer).also { length = it } != -1) {
                                zos.write(buffer, 0, length)
                            }
                        }
                        zos.closeEntry()
                        processedFiles++

                        val progress = (processedFiles * 100 / totalFiles)
                        withContext(Dispatchers.Main) {
                            progressBar.progress = progress
                            progressText.text = "$progress% ($processedFiles/$totalFiles)"
                            fileNameText.text = "Adding: ${file.name}"
                        }

                    } catch (e: Exception) {
                        LogManager.warning(requireContext(), "Failed to add file to zip", "File: ${file.name}, Error: ${e.message}")
                    }
                }

                LogManager.info(requireContext(), "Zip created", "Success: $successCount, Failed: $failCount, Files: $processedFiles")
            }

            if (zipFile.exists() && zipFile.length() > 0 && !isShareCancelled) {
                return@withContext zipFile
            } else {
                zipFile.delete()
                return@withContext null
            }
        } catch (e: Exception) {
            LogManager.error(requireContext(), "Failed to create zip", e.message)
            return@withContext null
        }
    }

    private suspend fun createSplitApkFile(packageName: String, safeAppName: String, cacheDir: File): File? = withContext(Dispatchers.IO) {
        try {
            val result = ShizukuManager.executeCommand("pm path $packageName")
            if (!result.success) {
                LogManager.warning(requireContext(), "Failed to get split APK paths", "Package: $packageName, Error: ${result.error}")
                return@withContext null
            }

            val apkPaths = result.output.lines()
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .filter { it.isNotEmpty() }

            if (apkPaths.isEmpty()) {
                return@withContext null
            }

            val apksFile = File(cacheDir, "${safeAppName}.apks")
            if (apksFile.exists()) {
                apksFile.delete()
            }

            ZipOutputStream(FileOutputStream(apksFile)).use { zos ->
                for (path in apkPaths) {
                    val sourceFile = File(path)
                    if (!sourceFile.exists()) {
                        continue
                    }

                    val entry = ZipEntry(sourceFile.name)
                    zos.putNextEntry(entry)

                    FileInputStream(sourceFile).use { input ->
                        val buffer = ByteArray(8192)
                        var length: Int
                        while (input.read(buffer).also { length = it } != -1) {
                            zos.write(buffer, 0, length)
                        }
                    }
                    zos.closeEntry()
                }
            }

            return@withContext if (apksFile.exists() && apksFile.length() > 0) apksFile else null
        } catch (e: Exception) {
            LogManager.warning(requireContext(), "Failed to create .apks file", "Package: $packageName, Error: ${e.message}")
            return@withContext null
        }
    }

    private suspend fun getSplitApkPaths(packageName: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val result = ShizukuManager.executeCommand("pm path $packageName")
            if (!result.success) {
                return@withContext emptyList()
            }
            result.output.lines()
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .filter { it.isNotEmpty() }
        } catch (e: Exception) {
            LogManager.warning(requireContext(), "Failed to get split APK paths", "Package: $packageName, Error: ${e.message}")
            emptyList()
        }
    }

    private fun isSplitApk(packageName: String): Boolean {
        return try {
            val appInfo = requireContext().packageManager.getApplicationInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val splitNames = appInfo.splitNames
                splitNames != null && splitNames.isNotEmpty()
            } else {
                val splitNamesField = appInfo.javaClass.getDeclaredField("splitNames")
                splitNamesField.isAccessible = true
                val splitNames = splitNamesField.get(appInfo) as? Array<String>
                splitNames != null && splitNames.isNotEmpty()
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun shareZipFile(zipFile: File, appCount: Int) {
        try {
            if (!zipFile.exists() || zipFile.length() == 0L) {
                SnackbarHelper.showSnackbar(binding.root, "Share failed: file is empty")
                cleanupTempFiles()
                return
            }

            val apkUri = FileProvider.getUriForFile(
                requireContext(),
                "com.buge.appmanager.fileprovider",
                zipFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, "${appCount} APKs")
                putExtra(Intent.EXTRA_TEXT, "${appCount} APKs shared from Buge App Manager")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = android.content.ClipData.newRawUri("APK Zip", apkUri)
            }

            val chooserIntent = Intent.createChooser(
                shareIntent,
                "Share ${appCount} APKs"
            )
            chooserIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            chooserIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            startActivity(chooserIntent)

            LogManager.success(requireContext(), "APK zip shared", "App count: $appCount, Size: ${formatFileSize(zipFile.length())}")

            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()

            lifecycleScope.launch {
                delay(5000)
                cleanupTempFiles()
            }

        } catch (e: Exception) {
            SnackbarHelper.showSnackbar(binding.root, "Share failed: ${e.message}")
            LogManager.error(requireContext(), "Share zip failed", e.message)
            cleanupTempFiles()
        }
    }

    private fun formatFileSize(size: Long): String {
        return when {
            size < 1024 -> "$size B"
            size < 1024 * 1024 -> String.format("%.2f KB", size / 1024.0)
            size < 1024 * 1024 * 1024 -> String.format("%.2f MB", size / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", size / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun batchUninstall(apps: List<AppInfo>) {
        if (!checkShizuku()) return
        lifecycleScope.launch {
            var successCount = 0
            var failCount = 0
            for (app in apps) {
                val result = ShizukuManager.uninstallApp(app.packageName)
                if (result.success) successCount++ else failCount++
            }
            val msg = if (failCount == 0) {
                "All ${successCount} apps uninstalled"
            } else {
                "Uninstalled: $successCount, Failed: $failCount"
            }
            SnackbarHelper.showSnackbar(binding.root, msg)
            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()
            viewModel.loadApps()
        }
    }

    private fun batchForceStop(apps: List<AppInfo>) {
        if (!checkShizuku()) return
        lifecycleScope.launch {
            var successCount = 0
            var failCount = 0
            for (app in apps) {
                val result = ShizukuManager.forceStop(app.packageName)
                if (result.success) successCount++ else failCount++
            }
            val msg = if (failCount == 0) {
                "All ${successCount} apps force stopped"
            } else {
                "Force stopped: $successCount, Failed: $failCount"
            }
            SnackbarHelper.showSnackbar(binding.root, msg)
            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()
        }
    }

    private fun batchDisable(apps: List<AppInfo>) {
        if (!checkShizuku()) return
        lifecycleScope.launch {
            var successCount = 0
            var failCount = 0
            for (app in apps) {
                val result = ShizukuManager.disableApp(app.packageName)
                if (result.success) successCount++ else failCount++
            }
            val msg = if (failCount == 0) {
                "All ${successCount} apps disabled"
            } else {
                "Disabled: $successCount, Failed: $failCount"
            }
            SnackbarHelper.showSnackbar(binding.root, msg)
            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()
            viewModel.loadApps()
        }
    }

    private fun batchEnable(apps: List<AppInfo>) {
        if (!checkShizuku()) return
        lifecycleScope.launch {
            var successCount = 0
            var failCount = 0
            for (app in apps) {
                val result = ShizukuManager.enableApp(app.packageName)
                if (result.success) successCount++ else failCount++
            }
            val msg = if (failCount == 0) {
                "All ${successCount} apps enabled"
            } else {
                "Enabled: $successCount, Failed: $failCount"
            }
            SnackbarHelper.showSnackbar(binding.root, msg)
            adapter.clearSelection()
            adapter.setSelectionMode(false)
            hideBatchActionBar()
            viewModel.loadApps()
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

    private fun showBatchActionBar() {
        if (!isAdded || view == null) return
        if (binding.batchActionScroll.visibility != View.VISIBLE) {
            binding.batchActionScroll.visibility = View.VISIBLE
            binding.batchActionScroll.alpha = 0f
            binding.batchActionScroll.scaleX = 0.8f
            binding.batchActionScroll.scaleY = 0.8f
            binding.batchActionScroll.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(250)
                .setInterpolator(OvershootInterpolator())
                .start()
        }
    }

    private fun hideBatchActionBar() {
        if (!isAdded || view == null) return
        if (binding.batchActionScroll.visibility == View.VISIBLE) {
            binding.batchActionScroll.animate()
                .alpha(0f)
                .scaleX(0.8f)
                .scaleY(0.8f)
                .setDuration(200)
                .withEndAction {
                    if (isAdded && view != null) {
                        binding.batchActionScroll.visibility = View.GONE
                    }
                }
                .start()
        }
    }

    private fun updateSelectionUI(count: Int) {
        if (!isAdded || view == null) return
        if (count > 0) {
            binding.selectedCountText.text = getString(R.string.selected_count, count)
            adapter.setSelectionMode(true)
            showBatchActionBar()
        } else {
            adapter.setSelectionMode(false)
            hideBatchActionBar()
        }
    }

    private fun showSortDialog() {
        if (!isAdded || view == null) return
        val options = arrayOf(
            getString(R.string.sort_name),
            getString(R.string.sort_size),
            getString(R.string.sort_install_date)
        )
        val currentIndex = when (viewModel.currentSort) {
            AppSortOrder.NAME -> 0
            AppSortOrder.SIZE -> 1
            AppSortOrder.INSTALL_DATE -> 2
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sort_name)
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                if (adapter.isInSelectionMode()) {
                    adapter.clearSelection()
                    adapter.setSelectionMode(false)
                    hideBatchActionBar()
                }
                val sort = when (which) {
                    0 -> AppSortOrder.NAME
                    1 -> AppSortOrder.SIZE
                    2 -> AppSortOrder.INSTALL_DATE
                    else -> AppSortOrder.NAME
                }
                viewModel.setSort(sort)
                binding.recyclerView.post {
                    binding.recyclerView.scrollToPosition(0)
                }
                dialog.dismiss()
            }
            .show()
    }

    private fun observeViewModel() {
        viewModel.apps.observe(viewLifecycleOwner) { apps ->
            if (!isAdded || view == null) return@observe
            allApps = apps
            if (selectedLabelId != null) {
                applyLabelFilter(selectedLabelId!!)
            } else {
                applyFilter(currentFilter)
            }
            if (isRestoringScroll) {
                restoreScrollPosition()
            } else if (savedScrollPosition == 0) {
                binding.recyclerView.post {
                    binding.recyclerView.scrollToPosition(0)
                }
            } else {
                binding.recyclerView.post {
                    val layoutManager = binding.recyclerView.layoutManager as? LinearLayoutManager
                    layoutManager?.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
                }
            }
            binding.loadingOverlay.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            if (!isAdded || view == null) return@observe
            if (isLoading && allApps.isEmpty()) {
                binding.loadingOverlay.visibility = View.VISIBLE
                binding.recyclerView.visibility = View.GONE
                binding.emptyState.visibility = View.GONE
            } else {
                binding.loadingOverlay.visibility = View.GONE
            }
            if (!isLoading) binding.swipeRefresh.isRefreshing = false
        }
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
        if (savedScrollPosition > 0 && !isRestoringScroll) {
            isRestoringScroll = true
            binding.recyclerView.post {
                val layoutManager = binding.recyclerView.layoutManager as? LinearLayoutManager
                layoutManager?.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset)
                isRestoringScroll = false
            }
        }
    }

    private fun openAppDetail(app: AppInfo) {
        if (adapter.isInSelectionMode()) {
            adapter.toggleSelection(app.packageName)
            return
        }
        if (isTabletMode) {
            openDetailInPane(app.packageName)
        } else {
            saveScrollPosition()
            val intent = Intent(requireContext(), AppDetailActivity::class.java).apply {
                putExtra(AppDetailActivity.EXTRA_PACKAGE_NAME, app.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            startActivity(intent)
        }
    }
}
