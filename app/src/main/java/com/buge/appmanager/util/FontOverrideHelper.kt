// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

object FontOverrideHelper {

    private var isEnglishLocale: Boolean = true

    private val regularTypeface: Typeface? get() = AppGlobals.regularTypeface
    private val mediumTypeface: Typeface? get() = AppGlobals.mediumTypeface
    private val boldTypeface: Typeface? get() = AppGlobals.boldTypeface

    fun setEnglishLocaleFlag(isEnglish: Boolean) {
        isEnglishLocale = true
    }

    fun isEnglishLocale(): Boolean = true

    fun getTypefaceByStyle(style: Int): Typeface? {
        return when (style) {
            Typeface.BOLD -> boldTypeface
            Typeface.NORMAL -> regularTypeface
            else -> mediumTypeface
        }
    }

    fun applyGoogleSansToView(view: View) {
        when (view) {
            is TextView -> applyTypefaceToTextView(view)
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    applyGoogleSansToView(view.getChildAt(i))
                }
            }
        }
    }

    private fun applyTypefaceToTextView(textView: TextView) {
        val currentTypeface = textView.typeface
        val style = currentTypeface?.style ?: Typeface.NORMAL
        val weight = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            currentTypeface?.weight ?: 400
        } else {
            400
        }
        val isBold = (style and Typeface.BOLD) != 0 || weight >= 600
        val isMedium = !isBold && weight >= 500
        val targetTypeface = when {
            isBold -> boldTypeface ?: mediumTypeface ?: regularTypeface
            isMedium -> mediumTypeface ?: regularTypeface
            else -> regularTypeface
        }
        targetTypeface?.let {
            textView.typeface = it
        }
    }

    fun applyToActivity(activity: AppCompatActivity) {
        val decorView = activity.window.decorView
        applyGoogleSansToView(decorView)
    }
}
