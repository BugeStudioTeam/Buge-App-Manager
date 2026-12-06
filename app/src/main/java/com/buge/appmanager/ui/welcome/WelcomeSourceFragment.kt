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
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

class WelcomeSourceFragment : Fragment() {

    private var selected: String = "GitHub"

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
        val cardGithub = view.findViewById<MaterialCardView>(R.id.card_github)
        val cardFdroid = view.findViewById<MaterialCardView>(R.id.card_fdroid)
        val cardOther = view.findViewById<MaterialCardView>(R.id.card_other)
        val radioGithub = view.findViewById<RadioButton>(R.id.radio_github)
        val radioFdroid = view.findViewById<RadioButton>(R.id.radio_fdroid)
        val radioOther = view.findViewById<RadioButton>(R.id.radio_other)

        val accent = MaterialColors.getColor(view, com.google.android.material.R.attr.colorPrimary)
        val selectedBackground = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSecondaryContainer)
        val defaultBackground = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurfaceContainerLow)
        val outline = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOutlineVariant)

        val cards = listOf(
            "GitHub" to cardGithub,
            "F-Droid" to cardFdroid,
            "Other" to cardOther
        )

        fun update(source: String) {
            selected = source
            radioGithub.isChecked = source == "GitHub"
            radioFdroid.isChecked = source == "F-Droid"
            radioOther.isChecked = source == "Other"
            cards.forEach { (value, card) ->
                val isSelected = value == source
                card.strokeColor = if (isSelected) accent else outline
                card.setCardBackgroundColor(if (isSelected) selectedBackground else defaultBackground)
            }
            (activity as? WelcomeActivity)?.onSourceSelected(source)
        }

        cardGithub.setOnClickListener { update("GitHub") }
        cardFdroid.setOnClickListener { update("F-Droid") }
        cardOther.setOnClickListener { update("Other") }

        update((activity as? WelcomeActivity)?.getSelectedSource() ?: "GitHub")
    }
}