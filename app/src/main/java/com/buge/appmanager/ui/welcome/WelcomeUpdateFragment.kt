// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.ui.welcome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.buge.appmanager.R
import com.buge.appmanager.WelcomeActivity
import com.buge.appmanager.util.CornerPressAnimator
import com.google.android.material.materialswitch.MaterialSwitch

class WelcomeUpdateFragment : Fragment() {

    private lateinit var switch: MaterialSwitch
    private lateinit var statusText: TextView

    private val changeListener =
        CompoundButton.OnCheckedChangeListener { _, isChecked ->
            updateStatus(isChecked)
            (activity as? WelcomeActivity)?.onAutoUpdateChanged(isChecked)
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_welcome_update, container, false)
        switch = view.findViewById(R.id.auto_update_switch)
        statusText = view.findViewById(R.id.auto_update_status)

        val updateCard = view.findViewById<View>(R.id.update_card)
        CornerPressAnimator.apply(updateCard, 24f, 24f)
        updateCard.setOnClickListener { switch.toggle() }

        val activity = activity as? WelcomeActivity
        val enabled = activity?.getSelectedAutoUpdate() ?: true
        switch.isChecked = enabled
        updateStatus(enabled)
        switch.setOnCheckedChangeListener(changeListener)

        return view
    }

    override fun onResume() {
        super.onResume()
        val activity = activity as? WelcomeActivity ?: return
        val expected = activity.getSelectedAutoUpdate()
        if (switch.isChecked != expected) {
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = expected
            updateStatus(expected)
            switch.setOnCheckedChangeListener(changeListener)
        }
    }

    private fun updateStatus(enabled: Boolean) {
        statusText.text = if (enabled) {
            getString(R.string.welcome_update_enabled)
        } else {
            getString(R.string.welcome_update_disabled)
        }
    }
}
