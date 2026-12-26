// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.buge.appmanager.R
import com.buge.appmanager.util.MarqueeHelper
import com.buge.appmanager.model.AppInfo
import com.buge.appmanager.util.AppIconCache
import com.buge.appmanager.util.CornerPressAnimator

class ActivitiesAppAdapter(
    private val onAppClick: (AppInfo) -> Unit
) : ListAdapter<AppInfo, ActivitiesAppAdapter.AppViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_activity_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        MarqueeHelper.apply(holder.itemView)
        holder.bind(getItem(position))

        val size = itemCount
        val topRadius = if (position == 0) 24f else 4f
        val bottomRadius = if (position == size - 1) 24f else 4f
        CornerPressAnimator.apply(holder.container, topRadius, bottomRadius)
    }

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val container: FrameLayout = itemView.findViewById(R.id.item_container)
        private val appIcon: ImageView = itemView.findViewById(R.id.app_icon)
        private val appName: TextView = itemView.findViewById(R.id.app_name)
        private val packageName: TextView = itemView.findViewById(R.id.package_name)
        private val systemAppBadge: View = itemView.findViewById(R.id.system_app_badge)

        fun bind(app: AppInfo) {
            val icon = app.icon ?: AppIconCache.get(itemView.context, app.packageName)
            if (icon != null) {
                appIcon.setImageDrawable(icon)
            } else {
                appIcon.setImageResource(android.R.drawable.sym_def_app_icon)
            }
            appName.text = app.appName
            packageName.text = app.packageName

            if (app.isSystemApp) {
                systemAppBadge.visibility = View.VISIBLE
            } else {
                systemAppBadge.visibility = View.GONE
            }

            itemView.setOnClickListener { onAppClick(app) }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<AppInfo>() {
        override fun areItemsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.packageName == newItem.packageName
        }

        override fun areContentsTheSame(oldItem: AppInfo, newItem: AppInfo): Boolean {
            return oldItem.appName == newItem.appName &&
                oldItem.versionName == newItem.versionName &&
                oldItem.isSystemApp == newItem.isSystemApp &&
                oldItem.isEnabled == newItem.isEnabled
        }
    }
}
