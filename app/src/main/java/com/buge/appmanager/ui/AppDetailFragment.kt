// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.buge.appmanager.ManifestViewerActivity
import com.buge.appmanager.R
import com.buge.appmanager.util.FontOverrideHelper
import com.buge.appmanager.util.MarqueeHelper
import com.buge.appmanager.adapter.PermissionDetailAdapter
import com.buge.appmanager.data.AppRepository
import com.buge.appmanager.databinding.FragmentAppDetailBinding
import com.buge.appmanager.model.PermissionInfo
import com.buge.appmanager.shizuku.ShizukuManager
import com.buge.appmanager.util.LocaleManager
import com.buge.appmanager.util.LogManager
import com.buge.appmanager.util.PreferencesManager
import com.buge.appmanager.util.SnackbarHelper
import com.buge.appmanager.util.SystemOpChecker
import com.buge.appmanager.viewmodel.AppDetailViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AppDetailFragment : Fragment() {

    interface OnDetailCloseListener {
        fun onDetailClose()
    }

    companion object {
        private const val ARG_PACKAGE_NAME = "arg_package_name"
        private const val FILE_PROVIDER_AUTHORITY = "com.buge.appmanager.fileprovider"
        fun newInstance(packageName: String): AppDetailFragment {
            val fragment = AppDetailFragment()
            fragment.arguments = Bundle().apply {
                putString(ARG_PACKAGE_NAME, packageName)
            }
            return fragment
        }
    }

    private var _binding: FragmentAppDetailBinding? = null
    private val binding get() = _binding!!
    private val viewModel: AppDetailViewModel by viewModels()
    private lateinit var permAdapter: PermissionDetailAdapter
    private var packageName: String = ""
    private var favoriteMenuItem: MenuItem? = null
    private var installerValueView: TextView? = null
    private var closeListener: OnDetailCloseListener? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        closeListener = parentFragment as? OnDetailCloseListener
    }

    override fun onDetach() {
        super.onDetach()
        closeListener = null
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAppDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        FontOverrideHelper.applyGoogleSansToView(binding.root)
        MarqueeHelper.apply(binding.root)
        packageName = arguments?.getString(ARG_PACKAGE_NAME) ?: run {
            closeListener?.onDetailClose()
            return
        }

        setupToolbar()
        setupPermissionsRecycler()
        setupActions()
        observeViewModel()

        LogManager.info(requireContext(), "AppDetailFragment opened", "Package: $packageName")
    }

    override fun onResume() {
        super.onResume()
        if (packageName.isNotEmpty()) {
            viewModel.loadApp(packageName)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupToolbar() {
        binding.detailToolbar.inflateMenu(R.menu.menu_app_detail)
        favoriteMenuItem = binding.detailToolbar.menu.findItem(R.id.action_favorite)
        updateFavoriteIcon()
        binding.detailToolbar.setNavigationOnClickListener {
            closeListener?.onDetailClose()
        }
        binding.detailToolbar.setOnMenuItemClickListener { item ->
            handleMenuItem(item)
        }
    }

    private fun handleMenuItem(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_favorite -> {
                toggleFavorite()
                return true
            }
            R.id.action_share_apk -> {
                shareApk()
                return true
            }
            R.id.action_view_manifest -> {
                startActivity(
                    Intent(requireContext(), ManifestViewerActivity::class.java)
                        .putExtra(ManifestViewerActivity.EXTRA_PACKAGE, packageName)
                )
                return true
            }
            R.id.action_grant_all_permissions -> {
                grantAllPermissions()
                return true
            }
            R.id.action_revoke_all_permissions -> {
                revokeAllPermissions()
                return true
            }
            R.id.action_google_play -> {
                openInGooglePlay()
                return true
            }
            R.id.action_f_droid -> {
                openInFDroid()
                return true
            }
        }
        return false
    }

    private fun setupPermissionsRecycler() {
        permAdapter = PermissionDetailAdapter(
            onToggle = { perm ->
                handlePermissionToggle(perm)
            }
        )
        binding.permissionsRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.permissionsRecycler.adapter = permAdapter
    }

    private fun setupActions() {
        binding.btnOpen.setOnClickListener {
            val launchIntent = requireContext().packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                startActivity(launchIntent)
                LogManager.info(requireContext(), "App opened", "Package: $packageName")
            } else {
                SnackbarHelper.showSnackbar(binding.root, "Cannot launch this app")
            }
        }

        binding.btnAppInfo.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        binding.btnForceStop.setOnClickListener {
            if (!checkShizuku()) return@setOnClickListener
            val app = viewModel.appInfo.value ?: return@setOnClickListener
            if (!SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
                showSystemOpBlockedDialog()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.force_stop)
                .setMessage(getString(R.string.force_stop_confirm, app.appName))
                .setPositiveButton(R.string.confirm) { _, _ ->
                    viewModel.forceStop()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnUninstall.setOnClickListener {
            if (!checkShizuku()) return@setOnClickListener
            val app = viewModel.appInfo.value ?: return@setOnClickListener
            if (!SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
                showSystemOpBlockedDialog()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.uninstall)
                .setMessage(getString(R.string.uninstall_confirm, app.appName))
                .setPositiveButton(R.string.confirm) { _, _ ->
                    viewModel.uninstallApp()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnClearData.setOnClickListener {
            if (!checkShizuku()) return@setOnClickListener
            val app = viewModel.appInfo.value ?: return@setOnClickListener
            if (!SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
                showSystemOpBlockedDialog()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.clear_data)
                .setMessage(getString(R.string.clear_data_confirm, app.appName))
                .setPositiveButton(R.string.confirm) { _, _ ->
                    viewModel.clearData()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        binding.btnDisableEnable.setOnClickListener {
            if (!checkShizuku()) return@setOnClickListener
            val app = viewModel.appInfo.value ?: return@setOnClickListener
            if (!SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
                showSystemOpBlockedDialog()
                return@setOnClickListener
            }
            if (app.isEnabled) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.disable_app)
                    .setMessage(getString(R.string.disable_app_confirm, app.appName))
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        viewModel.disableApp()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            } else {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.enable_app)
                    .setMessage(getString(R.string.enable_app_confirm, app.appName))
                    .setPositiveButton(R.string.confirm) { _, _ ->
                        viewModel.enableApp()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun handlePermissionToggle(perm: PermissionInfo) {
        if (!checkShizuku()) return

        if (ShizukuManager.isDhizukuMode() && perm.name in AppRepository.DHIZUKU_UNSUPPORTED_PERMISSIONS) {
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.dhizuku_unsupported_permission))
            return
        }

        val app = viewModel.appInfo.value
        if (app != null && !SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
            showSystemOpBlockedDialog()
            return
        }

        val action = if (perm.isGranted) getString(R.string.revoke_permission) else getString(R.string.grant_permission)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(action)
            .setMessage(perm.name)
            .setPositiveButton(R.string.confirm) { _, _ ->
                viewModel.togglePermission(perm.name, perm.isGranted)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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

    private fun showSystemOpBlockedDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.system_op_blocked_title)
            .setMessage(R.string.system_op_blocked_message)
            .setPositiveButton(R.string.confirm, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun toggleFavorite() {
        if (PreferencesManager.isFavoriteApp(requireContext(), packageName)) {
            PreferencesManager.removeFavoriteApp(requireContext(), packageName)
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.removed_from_favorites))
        } else {
            PreferencesManager.addFavoriteApp(requireContext(), packageName)
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.added_to_favorites))
        }
        updateFavoriteIcon()
    }

    private fun updateFavoriteIcon() {
        val isFavorite = PreferencesManager.isFavoriteApp(requireContext(), packageName)
        if (isFavorite) {
            favoriteMenuItem?.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_favorite_filled)
        } else {
            favoriteMenuItem?.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_favorite)
        }
    }

    private fun showShareMessage(message: String) {
        if (isAdded && _binding != null) {
            SnackbarHelper.showSnackbar(binding.root, message)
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
            LogManager.warning(requireContext(), "Failed to detect split APK", e.message)
            false
        }
    }

    private fun shareApk() {
        try {
            val appInfo = viewModel.appInfo.value
            if (appInfo == null) {
                showShareMessage("App info not loaded")
                return
            }

            val applicationInfo = requireContext().packageManager.getApplicationInfo(packageName, 0)
            val sourcePath = applicationInfo.sourceDir

            if (sourcePath.isNullOrEmpty()) {
                showShareMessage("APK path not found")
                LogManager.error(requireContext(), "APK share failed", "APK path not found for $packageName")
                return
            }

            val appName = appInfo.appName
            val isSplit = isSplitApk(packageName)

            if (isSplit) {
                shareSplitApk(packageName, appName)
            } else {
                shareSingleApk(sourcePath, appName)
            }

        } catch (e: Exception) {
            e.printStackTrace()
            showShareMessage("Share failed: ${e.message}")
            LogManager.error(requireContext(), "APK share failed", e.message)
        }
    }

    private fun shareSingleApk(sourcePath: String, appName: String) {
        val context = requireContext()
        try {
            val baseCacheDir = context.externalCacheDir
            if (baseCacheDir == null) {
                showShareMessage("Cannot access cache directory")
                return
            }

            val cacheDir = File(baseCacheDir, "apk_cache").apply { mkdirs() }
            cleanupTempApkFiles(context, cacheDir)

            val safeAppName = appName
                .replace("/", "_")
                .replace("\\", "_")
                .replace(":", "_")
                .replace("?", "_")
                .replace("*", "_")
                .replace(" ", "_")
                .replace("'", "_")
                .replace("\"", "_")

            val tempFile = File(cacheDir, "${safeAppName}.apk")
            if (tempFile.exists()) {
                tempFile.delete()
            }

            val sourceFile = File(sourcePath)
            if (!sourceFile.exists()) {
                showShareMessage("APK file does not exist")
                return
            }

            FileInputStream(sourceFile).use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                FILE_PROVIDER_AUTHORITY,
                tempFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, appName)
                putExtra(Intent.EXTRA_TEXT, "$appName shared from Buge App Manager")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = android.content.ClipData.newRawUri(appName, apkUri)
            }

            val chooserIntent = Intent.createChooser(
                shareIntent,
                "Share APK: $appName"
            )
            chooserIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            chooserIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            startActivity(chooserIntent)
            LogManager.success(context, "APK shared", "Package: $packageName")

            lifecycleScope.launch {
                kotlinx.coroutines.delay(30000)
                cleanupTempApkFiles(context, cacheDir)
            }

        } catch (e: Exception) {
            showShareMessage("Share failed: ${e.message}")
            LogManager.error(context, "APK share failed", e.message)
        }
    }

    private fun shareSplitApk(packageName: String, appName: String) {
        val context = requireContext()
        lifecycleScope.launch {
            try {
                val result = ShizukuManager.executeCommand("pm path $packageName")
                if (!result.success) {
                    showShareMessage("Failed to get APK paths: ${result.error}")
                    LogManager.error(context, "Split APK share failed", result.error)
                    return@launch
                }

                val apkPaths = result.output.lines()
                    .filter { it.startsWith("package:") }
                    .map { it.removePrefix("package:").trim() }
                    .filter { it.isNotEmpty() }

                if (apkPaths.isEmpty()) {
                    showShareMessage("No APK files found")
                    return@launch
                }

                val baseCacheDir = context.externalCacheDir
                if (baseCacheDir == null) {
                    showShareMessage("Cannot access cache directory")
                    return@launch
                }

                val cacheDir = File(baseCacheDir, "apk_cache").apply { mkdirs() }
                cleanupTempApkFiles(context, cacheDir)

                val safeAppName = appName
                    .replace("/", "_")
                    .replace("\\", "_")
                    .replace(":", "_")
                    .replace("?", "_")
                    .replace("*", "_")
                    .replace(" ", "_")
                    .replace("'", "_")
                    .replace("\"", "_")

                val tempFile = File(cacheDir, "${safeAppName}.apks")
                if (tempFile.exists()) {
                    tempFile.delete()
                }

                ZipOutputStream(FileOutputStream(tempFile)).use { zos ->
                    for (path in apkPaths) {
                        val sourceFile = File(path)
                        if (!sourceFile.exists()) {
                            LogManager.warning(context, "Split APK file does not exist", sourceFile.absolutePath)
                            continue
                        }

                        val originalFileName = sourceFile.name
                        val entry = ZipEntry(originalFileName)
                        zos.putNextEntry(entry)

                        FileInputStream(sourceFile).use { input ->
                            val buffer = ByteArray(8192)
                            var length: Int
                            while (input.read(buffer).also { length = it } != -1) {
                                zos.write(buffer, 0, length)
                            }
                        }
                        zos.closeEntry()
                        LogManager.debug(context, "Added to .apks", originalFileName)
                    }
                }

                val apkUri = FileProvider.getUriForFile(
                    context,
                    FILE_PROVIDER_AUTHORITY,
                    tempFile
                )

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, apkUri)
                    putExtra(Intent.EXTRA_SUBJECT, "APK: $appName (split)")
                    putExtra(Intent.EXTRA_TEXT, "$appName (split) shared from Buge App Manager")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    clipData = android.content.ClipData.newRawUri(appName, apkUri)
                }

                val chooserIntent = Intent.createChooser(
                    shareIntent,
                    "Share APK: $appName (split)"
                )
                chooserIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                chooserIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                startActivity(chooserIntent)
                LogManager.success(context, "Split APK shared", "Package: $packageName, Splits: ${apkPaths.size}")

                kotlinx.coroutines.delay(30000)
                cleanupTempApkFiles(context, cacheDir)

            } catch (e: Exception) {
                LogManager.error(context, "Split APK share failed", e.message)
                showShareMessage("Share failed: ${e.message}")
            }
        }
    }

    private fun cleanupTempApkFiles(context: Context, cacheDir: File) {
        try {
            val files = cacheDir.listFiles { file ->
                (file.name.endsWith(".apk") || file.name.endsWith(".apks")) &&
                file.lastModified() < System.currentTimeMillis() - (30 * 60 * 1000)
            }
            files?.forEach { file ->
                if (file.exists()) {
                    file.delete()
                    LogManager.debug(context, "Cleaned up temp APK file", file.name)
                }
            }
        } catch (e: Exception) {
            LogManager.warning(context, "Failed to cleanup temp APK files", e.message)
        }
    }

    private fun openInGooglePlay() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
            } catch (e2: Exception) {
                SnackbarHelper.showSnackbar(binding.root, "Cannot open Google Play")
            }
        }
    }

    private fun openInFDroid() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/$packageName/")))
        } catch (e: Exception) {
            SnackbarHelper.showSnackbar(binding.root, "Cannot open F-Droid")
        }
    }

    private fun grantAllPermissions() {
        val permissions = viewModel.permissions.value ?: emptyList()
        val targetPermissions = if (ShizukuManager.isDhizukuMode()) {
            permissions.filter { it.isDangerous && !it.isGranted && it.name !in AppRepository.DHIZUKU_UNSUPPORTED_PERMISSIONS }
        } else {
            permissions.filter { it.isDangerous && !it.isGranted }
        }

        if (targetPermissions.isEmpty()) {
            SnackbarHelper.showSnackbar(binding.root, "All dangerous permissions are already granted")
            return
        }

        val app = viewModel.appInfo.value
        if (app != null && !SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
            showSystemOpBlockedDialog()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Grant All Permissions")
            .setMessage("Grant ${targetPermissions.size} dangerous permission(s) to ${app?.appName ?: packageName}?")
            .setPositiveButton(R.string.confirm) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    var successCount = 0
                    var failCount = 0
                    for (perm in targetPermissions) {
                        val result = ShizukuManager.grantPermission(packageName, perm.name)
                        if (result.success) successCount++ else failCount++
                    }
                    val msg = if (failCount == 0) {
                        "All ${successCount} permissions granted"
                    } else {
                        "Granted: $successCount, Failed: $failCount"
                    }
                    SnackbarHelper.showSnackbar(binding.root, msg)
                    viewModel.loadApp(packageName)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun revokeAllPermissions() {
        val permissions = viewModel.permissions.value ?: emptyList()
        val targetPermissions = if (ShizukuManager.isDhizukuMode()) {
            permissions.filter { it.isDangerous && it.isGranted && it.name !in AppRepository.DHIZUKU_UNSUPPORTED_PERMISSIONS }
        } else {
            permissions.filter { it.isDangerous && it.isGranted }
        }

        if (targetPermissions.isEmpty()) {
            SnackbarHelper.showSnackbar(binding.root, "No granted dangerous permissions to revoke")
            return
        }

        val app = viewModel.appInfo.value
        if (app != null && !SystemOpChecker.canOperate(requireContext(), app.isSystemApp)) {
            showSystemOpBlockedDialog()
            return
        }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Revoke All Permissions")
            .setMessage("Revoke ${targetPermissions.size} dangerous permission(s) from ${app?.appName ?: packageName}?")
            .setPositiveButton(R.string.confirm) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    var successCount = 0
                    var failCount = 0
                    for (perm in targetPermissions) {
                        val result = ShizukuManager.revokePermission(packageName, perm.name)
                        if (result.success) successCount++ else failCount++
                    }
                    val msg = if (failCount == 0) {
                        "All ${successCount} permissions revoked"
                    } else {
                        "Revoked: $successCount, Failed: $failCount"
                    }
                    SnackbarHelper.showSnackbar(binding.root, msg)
                    viewModel.loadApp(packageName)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun observeViewModel() {
        viewModel.appInfo.observe(viewLifecycleOwner) { app ->
            app ?: return@observe
            if (app.icon != null) {
                binding.appIcon.setImageDrawable(app.icon)
            } else {
                try {
                    binding.appIcon.setImageDrawable(requireContext().packageManager.getApplicationIcon(app.packageName))
                } catch (e: Exception) {
                    binding.appIcon.setImageResource(android.R.drawable.ic_dialog_info)
                }
            }
            binding.appName.text = app.appName
            binding.packageName.text = app.packageName
            binding.appVersion.text = "v${app.versionName} (${app.versionCode})"

            binding.btnDisableEnable.text = if (app.isEnabled) {
                getString(R.string.disable_app)
            } else {
                getString(R.string.enable_app)
            }

            renderInfoRows()
        }

        viewModel.installerAppName.observe(viewLifecycleOwner) { installerName ->
            val value = installerName?.takeIf { it.isNotBlank() } ?: getString(R.string.none)
            val view = installerValueView
            if (view != null) {
                view.text = value
            } else {
                renderInfoRows()
            }
        }

        viewModel.permissions.observe(viewLifecycleOwner) { perms ->
            val filtered = if (ShizukuManager.isDhizukuMode()) {
                perms.filter { it.name !in AppRepository.DHIZUKU_UNSUPPORTED_PERMISSIONS }
            } else {
                perms
            }
            if (filtered.isNotEmpty()) {
                permAdapter.submitList(filtered)
                binding.permCount.text = "${filtered.count { it.isGranted }}/${filtered.size}"
            } else {
                permAdapter.submitList(emptyList())
                binding.permCount.text = "0/0"
            }
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        }

        viewModel.operationResult.observe(viewLifecycleOwner) { result ->
            result ?: return@observe
            val msg = if (result.success) {
                getString(R.string.operation_success)
            } else {
                val errorMsg = result.error.ifEmpty { "Operation failed" }
                getString(R.string.operation_failed, errorMsg)
            }
            SnackbarHelper.showSnackbar(binding.root, msg)
            viewModel.clearOperationResult()
        }

        viewModel.uninstallCompleted.observe(viewLifecycleOwner) { completed ->
            if (completed == true) {
                viewModel.clearUninstallCompleted()
                closeListener?.onDetailClose()
            }
        }
    }

    private fun getCurrentLocale(): Locale {
        val savedLanguage = LocaleManager.getLanguage(requireContext())
        return if (savedLanguage.isEmpty()) {
            Locale.getDefault()
        } else {
            Locale(savedLanguage)
        }
    }

    private fun renderInfoRows() {
        val app = viewModel.appInfo.value ?: return
        installerValueView = null
        binding.infoContainer.removeAllViews()
        val currentLocale = getCurrentLocale()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", currentLocale)
        addInfoRow(getString(R.string.install_date), dateFormat.format(Date(app.installTime)))
        addInfoRow(getString(R.string.update_date), dateFormat.format(Date(app.updateTime)))
        addInfoRow(getString(R.string.target_sdk), "API ${app.targetSdkVersion}")
        addInfoRow(getString(R.string.min_sdk), "API ${app.minSdkVersion}")
        addInfoRow(getString(R.string.package_name), app.packageName)
        val installer = viewModel.installerAppName.value?.takeIf { it.isNotBlank() }
            ?: getString(R.string.none)
        installerValueView = addInfoRow(getString(R.string.installer_app), installer)
    }

    private fun addInfoRow(label: String, value: String): TextView {
        val row = LayoutInflater.from(requireContext()).inflate(R.layout.item_info_row, binding.infoContainer, false)
        FontOverrideHelper.applyGoogleSansToView(row)
        MarqueeHelper.apply(row)
        row.findViewById<TextView>(R.id.label).text = label
        val valueView = row.findViewById<TextView>(R.id.value)
        valueView.text = value
        binding.infoContainer.addView(row)
        return valueView
    }
}
