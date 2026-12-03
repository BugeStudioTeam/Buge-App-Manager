// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.util

import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

object MarqueeHelper {
    fun apply(root: View) {
        when (root) {
            is TextView -> {
                if (root.ellipsize == TextUtils.TruncateAt.MARQUEE) {
                    root.isSelected = true
                }
            }
            is ViewGroup -> {
                for (index in 0 until root.childCount) {
                    apply(root.getChildAt(index))
                }
            }
        }
    }
}
