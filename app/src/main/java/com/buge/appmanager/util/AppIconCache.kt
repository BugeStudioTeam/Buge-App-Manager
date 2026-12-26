// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache

object AppIconCache {

    private const val MAX_ENTRIES = 160

    private val cache = object : LruCache<String, Drawable>(MAX_ENTRIES) {
        override fun sizeOf(key: String, value: Drawable): Int = 1
    }

    @Synchronized
    fun get(context: Context, packageName: String): Drawable? {
        cache.get(packageName)?.let { return it }
        val icon = try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (e: Exception) {
            null
        }
        if (icon != null) {
            cache.put(packageName, icon)
        }
        return icon
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
    }
}
