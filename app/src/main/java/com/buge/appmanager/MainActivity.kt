// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.buge.appmanager.databinding.ActivityMainBinding
import com.buge.appmanager.ui.ActivitiesFragment
import com.buge.appmanager.ui.AppsFragment
import com.buge.appmanager.ui.PermissionsFragment
import com.buge.appmanager.ui.SettingsFragment
import com.buge.appmanager.ui.SignatureWarningDialog
import com.buge.appmanager.util.FontOverrideHelper
import com.buge.appmanager.util.IconManager
import com.buge.appmanager.util.LocaleManager
import com.buge.appmanager.util.LogManager
import com.buge.appmanager.util.PreferencesManager
import com.buge.appmanager.util.SignatureValidator
import com.buge.appmanager.util.ThemeManager
import com.buge.appmanager.util.UpdateChecker
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigationrail.NavigationRailView
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.util.Locale

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentFragment: Fragment? = null
    private var hasCheckedUpdate = false

    private val requestPermissionResultListener = Shizuku.OnRequestPermissionResultListener { _, _ -> }

    private val navLabelsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == "com.buge.appmanager.ACTION_NAV_LABELS_CHANGED") {
                applyHideNavLabels()
            }
        }
    }

    override fun attachBaseContext(newBase: Context?) {
        if (newBase != null) {
            val savedLanguage = LocaleManager.getLanguage(newBase)
            val context = LocaleManager.createContextWithLocale(newBase, savedLanguage)
            super.attachBaseContext(context)

            val currentLocale = if (savedLanguage.isEmpty()) {
                Locale.getDefault()
            } else {
                Locale(savedLanguage)
            }
            val isEnglish = currentLocale.language == "en"
            FontOverrideHelper.setEnglishLocaleFlag(isEnglish)
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyColorTheme(this)

        val savedTheme = PreferencesManager.getThemeMode(this)
        AppCompatDelegate.setDefaultNightMode(savedTheme)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            PreferencesManager.getDynamicColor(this)) {
            com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this)
        }

        super.onCreate(savedInstanceState)

        IconManager.applyIconIfNeeded(this)

        if (!PreferencesManager.isWelcomeCompleted(this)) {
            val welcomeIntent = Intent(this, WelcomeActivity::class.java)
            welcomeIntent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK
            )
            startActivity(welcomeIntent)
            finish()
            return
        }

        LogManager.init(this)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupWindowInsets()

        Shizuku.addRequestPermissionResultListener(requestPermissionResultListener)

        setupNavigation()
        applyHideNavLabels()

        val filter = IntentFilter("com.buge.appmanager.ACTION_NAV_LABELS_CHANGED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(navLabelsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(navLabelsReceiver, filter)
        }

        if (savedInstanceState == null) {
            loadDefaultPage()
        }

        Handler(Looper.getMainLooper()).postDelayed({
            checkSignature()
        }, 300)

        checkForUpdateOnStart()
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            if (currentFragment is ActivitiesFragment) {
                (currentFragment as? ActivitiesFragment)?.refresh()
            }
            applyHideNavLabels()
        }

        if (!SignatureWarningDialog.isShowing()) {
            checkSignature()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(navLabelsReceiver)
        } catch (e: Exception) {
        }
        Shizuku.removeRequestPermissionResultListener(requestPermissionResultListener)
    }

    private var signatureCheckDone = false

    private fun checkSignature() {
        if (signatureCheckDone) return
        if (SignatureWarningDialog.isShowing()) return

        if (SignatureValidator.isDebugBuild(this)) {
            LogManager.debug(this, "Signature check skipped (debug build)")
            signatureCheckDone = true
            return
        }

        val isValid = SignatureValidator.isSignatureValid(this)

        if (!isValid) {
            LogManager.error(
                this,
                "Signature validation FAILED!",
                "Expected: ${SignatureValidator.EXPECTED_SHA256}, " +
                "Got: ${SignatureValidator.getSignatureFingerprint(this)}"
            )

            SignatureWarningDialog.show(this) {
                finishAffinity()
            }
        } else {
            LogManager.success(this, "Signature validation passed")
            signatureCheckDone = true
        }
    }

    private fun isLargeScreen(): Boolean {
        val displayMetrics = resources.displayMetrics
        val widthDp = displayMetrics.widthPixels / displayMetrics.density
        return widthDp >= 600
    }

    private fun getNavigationRailWidth(): Int {
        return resources.getDimensionPixelSize(R.dimen.nav_rail_width)
    }

    private fun isRtl(): Boolean {
        return resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    }

    private fun setupNavigation() {
        val useRail = isLargeScreen()
        val isRtl = isRtl()

        if (useRail) {
            binding.navRail.visibility = View.VISIBLE
            binding.bottomNav.visibility = View.GONE

            if (isRtl) {
                binding.navRail.layoutParams = (binding.navRail.layoutParams as ViewGroup.MarginLayoutParams).apply {
                    (this as ViewGroup.MarginLayoutParams).marginStart = 0
                }
                val params = binding.navRail.layoutParams as ViewGroup.MarginLayoutParams
                params.marginStart = 0
                binding.navRail.layoutParams = params

                val containerParams = binding.fragmentContainerWrapper.layoutParams as ViewGroup.MarginLayoutParams
                containerParams.rightMargin = getNavigationRailWidth()
                containerParams.leftMargin = 0
                binding.fragmentContainerWrapper.layoutParams = containerParams
            } else {
                val params = binding.navRail.layoutParams as ViewGroup.MarginLayoutParams
                params.marginStart = 0
                binding.navRail.layoutParams = params

                val containerParams = binding.fragmentContainerWrapper.layoutParams as ViewGroup.MarginLayoutParams
                containerParams.leftMargin = getNavigationRailWidth()
                containerParams.rightMargin = 0
                binding.fragmentContainerWrapper.layoutParams = containerParams
            }

            val selectedId = binding.bottomNav.selectedItemId
            if (selectedId != 0) {
                binding.navRail.selectedItemId = selectedId
            }

            binding.navRail.setOnItemSelectedListener { item ->
                when (item.itemId) {
                    R.id.nav_apps -> {
                        loadFragment(AppsFragment())
                        supportActionBar?.title = getString(R.string.nav_apps)
                        true
                    }
                    R.id.nav_permissions -> {
                        loadFragment(PermissionsFragment())
                        supportActionBar?.title = getString(R.string.nav_permissions)
                        true
                    }
                    R.id.nav_activities -> {
                        loadFragment(ActivitiesFragment())
                        supportActionBar?.title = getString(R.string.nav_activities)
                        true
                    }
                    R.id.nav_settings -> {
                        loadFragment(SettingsFragment())
                        supportActionBar?.title = getString(R.string.nav_settings)
                        true
                    }
                    else -> false
                }
            }
        } else {
            binding.navRail.visibility = View.GONE
            binding.bottomNav.visibility = View.VISIBLE

            val containerParams = binding.fragmentContainerWrapper.layoutParams as ViewGroup.MarginLayoutParams
            containerParams.leftMargin = 0
            containerParams.rightMargin = 0
            binding.fragmentContainerWrapper.layoutParams = containerParams

            val selectedId = binding.navRail.selectedItemId
            if (selectedId != 0) {
                binding.bottomNav.selectedItemId = selectedId
            }

            binding.bottomNav.setOnItemSelectedListener { item ->
                when (item.itemId) {
                    R.id.nav_apps -> {
                        loadFragment(AppsFragment())
                        supportActionBar?.title = getString(R.string.nav_apps)
                        true
                    }
                    R.id.nav_permissions -> {
                        loadFragment(PermissionsFragment())
                        supportActionBar?.title = getString(R.string.nav_permissions)
                        true
                    }
                    R.id.nav_activities -> {
                        loadFragment(ActivitiesFragment())
                        supportActionBar?.title = getString(R.string.nav_activities)
                        true
                    }
                    R.id.nav_settings -> {
                        loadFragment(SettingsFragment())
                        supportActionBar?.title = getString(R.string.nav_settings)
                        true
                    }
                    else -> false
                }
            }
        }

        applyHideNavLabels()
    }

    private fun applyHideNavLabels() {
        if (!::binding.isInitialized) return
        val hideLabels = PreferencesManager.getHideNavLabels(this)

        binding.bottomNav.labelVisibilityMode = if (hideLabels) {
            BottomNavigationView.LABEL_VISIBILITY_SELECTED
        } else {
            BottomNavigationView.LABEL_VISIBILITY_LABELED
        }

        binding.navRail.labelVisibilityMode = if (hideLabels) {
            NavigationRailView.LABEL_VISIBILITY_SELECTED
        } else {
            NavigationRailView.LABEL_VISIBILITY_LABELED
        }

        binding.bottomNav.post { applyMarqueeToNavLabels(binding.bottomNav) }
        binding.navRail.post { applyMarqueeToNavLabels(binding.navRail) }
    }

    private fun applyMarqueeToNavLabels(view: View) {
        if (view is TextView) {
            val width = resources.getDimensionPixelSize(R.dimen.nav_label_width)
            view.ellipsize = TextUtils.TruncateAt.MARQUEE
            view.isSingleLine = true
            view.maxLines = 1
            view.marqueeRepeatLimit = -1
            view.isSelected = true
            view.minWidth = width
            view.maxWidth = width
            val textWidth = view.paint.measureText(view.text?.toString() ?: "")
            val availableWidth = width - view.paddingLeft - view.paddingRight
            view.gravity = if (textWidth <= availableWidth) {
                Gravity.CENTER
            } else {
                Gravity.START or Gravity.CENTER_VERTICAL
            }
        } else if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyMarqueeToNavLabels(view.getChildAt(index))
            }
        }
    }

    private fun checkForUpdateOnStart() {
        if (!PreferencesManager.getAutoUpdate(this)) {
            LogManager.info(this, "Auto update is disabled, skipping check")
            return
        }

        if (hasCheckedUpdate) return

        lifecycleScope.launch {
            try {
                val releaseInfo = UpdateChecker.checkForUpdates(this@MainActivity)
                if (releaseInfo != null) {
                    hasCheckedUpdate = true
                    UpdateChecker.showUpdateDialog(
                        this@MainActivity,
                        releaseInfo,
                        onDownload = {
                            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(releaseInfo.apkDownloadUrl))
                            startActivity(intent)
                        }
                    )
                }
            } catch (e: Exception) {
                LogManager.warning(this@MainActivity, "Auto update check failed: ${e.message}")
            }
        }
    }

    private fun loadDefaultPage() {
        val defaultPage = PreferencesManager.getDefaultPage(this)
        val fragment = when (defaultPage) {
            "apps" -> AppsFragment()
            "permissions" -> PermissionsFragment()
            "activities" -> ActivitiesFragment()
            "settings" -> SettingsFragment()
            else -> AppsFragment()
        }
        val navId = when (defaultPage) {
            "apps" -> R.id.nav_apps
            "permissions" -> R.id.nav_permissions
            "activities" -> R.id.nav_activities
            "settings" -> R.id.nav_settings
            else -> R.id.nav_apps
        }

        if (isLargeScreen()) {
            binding.navRail.selectedItemId = navId
        } else {
            binding.bottomNav.selectedItemId = navId
        }

        loadFragment(fragment)
        LogManager.info(this, "App started, default page: $defaultPage")
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            view.setPadding(
                view.paddingLeft,
                view.paddingTop + systemBars.top,
                view.paddingRight,
                view.paddingBottom + systemBars.bottom
            )

            insets
        }
    }

    private fun loadFragment(fragment: Fragment) {
        currentFragment = fragment
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .commit()
        binding.bottomNav.post { applyMarqueeToNavLabels(binding.bottomNav) }
        binding.navRail.post { applyMarqueeToNavLabels(binding.navRail) }
    }
}