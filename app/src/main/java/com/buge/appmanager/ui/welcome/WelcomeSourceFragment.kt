// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui.welcome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import androidx.fragment.app.Fragment
import com.buge.appmanager.R
import com.buge.appmanager.WelcomeActivity
import com.buge.appmanager.util.CornerPressAnimator

class WelcomeSourceFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_welcome_source, container, false)
        setupSourceOptions(view)
        return view
    }

    private fun setupSourceOptions(view: View) {
        val cardGithub = view.findViewById<View>(R.id.card_github)
        val cardFdroid = view.findViewById<View>(R.id.card_fdroid)
        val cardOther = view.findViewById<View>(R.id.card_other)
        val radioGithub = view.findViewById<RadioButton>(R.id.radio_github)
        val radioFdroid = view.findViewById<RadioButton>(R.id.radio_fdroid)
        val radioOther = view.findViewById<RadioButton>(R.id.radio_other)

        CornerPressAnimator.apply(cardGithub, 24f, 4f)
        CornerPressAnimator.apply(cardFdroid, 4f, 4f)
        CornerPressAnimator.apply(cardOther, 4f, 24f)

        fun update(source: String) {
            radioGithub.isChecked = source == "GitHub"
            radioFdroid.isChecked = source == "F-Droid"
            radioOther.isChecked = source == "Other"
            (activity as? WelcomeActivity)?.onSourceSelected(source)
        }

        cardGithub.setOnClickListener { update("GitHub") }
        cardFdroid.setOnClickListener { update("F-Droid") }
        cardOther.setOnClickListener { update("Other") }

        update((activity as? WelcomeActivity)?.getSelectedSource() ?: "GitHub")
    }
}
