// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui.welcome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.buge.appmanager.R
import com.buge.appmanager.util.CornerPressAnimator

class WelcomeIntroFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_welcome_intro, container, false)
        CornerPressAnimator.apply(view.findViewById<View>(R.id.intro_hero), 24f, 24f)
        CornerPressAnimator.apply(view.findViewById<View>(R.id.feature_apps), 24f, 4f)
        CornerPressAnimator.apply(view.findViewById<View>(R.id.feature_permissions), 4f, 4f)
        CornerPressAnimator.apply(view.findViewById<View>(R.id.feature_backup), 4f, 24f)
        return view
    }
}
