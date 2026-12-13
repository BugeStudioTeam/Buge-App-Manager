// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object IconManager {

    private const val NEW_ICON_SUFFIX = ".MainActivityNewIcon"
    private const val OLD_ICON_SUFFIX = ".MainActivityOldIcon"
    private const val DEFAULT_NEW_ICON_ENABLED = true
    private const val DEFAULT_OLD_ICON_ENABLED = false

    fun applyIcon(context: Context, useNewIcon: Boolean) {
        val packageManager = context.packageManager
        packageManager.setComponentEnabledSetting(
            ComponentName(context, context.packageName + NEW_ICON_SUFFIX),
            if (useNewIcon) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP
        )
        packageManager.setComponentEnabledSetting(
            ComponentName(context, context.packageName + OLD_ICON_SUFFIX),
            if (useNewIcon) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            },
            PackageManager.DONT_KILL_APP
        )
    }

    fun applyIconIfNeeded(context: Context) {
        val useNewIcon = PreferencesManager.getNewIcon(context)
        val packageManager = context.packageManager
        val newState = packageManager.getComponentEnabledSetting(
            ComponentName(context, context.packageName + NEW_ICON_SUFFIX)
        )
        val oldState = packageManager.getComponentEnabledSetting(
            ComponentName(context, context.packageName + OLD_ICON_SUFFIX)
        )
        val newEnabled = when (newState) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> DEFAULT_NEW_ICON_ENABLED
        }
        val oldEnabled = when (oldState) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> DEFAULT_OLD_ICON_ENABLED
        }
        if (newEnabled != useNewIcon || oldEnabled != !useNewIcon) {
            applyIcon(context, useNewIcon)
        }
    }
}
