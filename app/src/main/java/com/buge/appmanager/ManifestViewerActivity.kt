// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager

import android.content.res.XmlResourceParser
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.MenuItem
import android.view.View
import androidx.lifecycle.lifecycleScope
import com.buge.appmanager.databinding.ActivityManifestViewerBinding
import com.buge.appmanager.util.SnackbarHelper
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

class ManifestViewerActivity : BaseActivity() {

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
    }

    private lateinit var binding: ActivityManifestViewerBinding
    private var packageName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityManifestViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: ""

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)
        supportActionBar?.title = getString(R.string.manifest_title)
        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        loadManifest()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun loadManifest() {
        if (packageName.isEmpty()) {
            binding.manifestProgress.visibility = View.GONE
            SnackbarHelper.showSnackbar(binding.root, getString(R.string.manifest_load_failed))
            return
        }

        lifecycleScope.launch {
            binding.manifestProgress.visibility = View.VISIBLE
            val xml = withContext(Dispatchers.IO) {
                runCatching { readManifest(packageName) }.getOrNull()
            }
            binding.manifestProgress.visibility = View.GONE
            if (xml != null) {
                binding.manifestText.text = highlightXml(xml)
            } else {
                SnackbarHelper.showSnackbar(binding.root, getString(R.string.manifest_load_failed))
            }
        }
    }

    private fun readManifest(packageName: String): String {
        val parser = packageManager.getResourcesForApplication(packageName)
            .assets.openXmlResourceParser("AndroidManifest.xml")
        try {
            return buildXml(parser)
        } finally {
            parser.close()
        }
    }

    private fun buildXml(parser: XmlResourceParser): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")

        val androidNs = "http://schemas.android.com/apk/res/android"
        val toolsNs = "http://schemas.android.com/tools"
        val appNs = "http://schemas.android.com/apk/res-auto"
        val knownNamespaces = setOf(androidNs, toolsNs, appNs)

        val prefixMap = mutableMapOf(
            androidNs to "android",
            toolsNs to "tools",
            appNs to "app"
        )
        var unknownIndex = 0
        var indent = 0
        var firstTag = true
        val indentUnit = "    "

        fun prefixFor(uri: String?, unknown: MutableSet<String>): String? {
            if (uri.isNullOrEmpty()) return null
            if (uri in knownNamespaces) return prefixMap[uri]
            val prefix = prefixMap.getOrPut(uri) { "ns${unknownIndex++}" }
            unknown.add(uri)
            return prefix
        }

        var event = parser.getEventType()
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val unknown = mutableSetOf<String>()
                    val tagPrefix = prefixFor(parser.getNamespace(), unknown)
                    val tagName = parser.getName()
                    val attributes = mutableListOf<Pair<String, String>>()

                    for (index in 0 until parser.getAttributeCount()) {
                        val attrPrefix = prefixFor(parser.getAttributeNamespace(index), unknown)
                        val attrName = parser.getAttributeName(index)
                        val fullName = if (attrPrefix != null) "$attrPrefix:$attrName" else attrName
                        attributes.add(fullName to (parser.getAttributeValue(index) ?: ""))
                    }

                    out.append(indentUnit.repeat(indent))
                    out.append('<')
                    if (tagPrefix != null) out.append(tagPrefix).append(':')
                    out.append(tagName)

                    if (firstTag) {
                        out.append(" xmlns:android=\"").append(androidNs).append('"')
                        out.append(" xmlns:tools=\"").append(toolsNs).append('"')
                        out.append(" xmlns:app=\"").append(appNs).append('"')
                    }
                    for (uri in unknown) {
                        val prefix = prefixMap[uri] ?: continue
                        out.append(" xmlns:").append(prefix).append("=\"").append(escapeXml(uri)).append('"')
                    }
                    for ((name, value) in attributes) {
                        out.append(' ').append(name).append("=\"").append(escapeXml(value)).append('"')
                    }

                    if (parser.isEmptyElementTag()) {
                        out.append(" />\n")
                    } else {
                        out.append(">\n")
                        indent++
                    }
                    firstTag = false
                }

                XmlPullParser.END_TAG -> {
                    indent = (indent - 1).coerceAtLeast(0)
                    out.append(indentUnit.repeat(indent)).append("</")
                    val tagNamespace = parser.getNamespace()
                    val tagPrefix = if (tagNamespace != null) prefixMap[tagNamespace] else null
                    if (tagPrefix != null) out.append(tagPrefix).append(':')
                    out.append(parser.getName()).append(">\n")
                }

                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    val text = parser.getText()
                    if (!text.isNullOrBlank()) {
                        out.append(indentUnit.repeat(indent)).append(escapeXml(text.trim())).append('\n')
                    }
                }

                XmlPullParser.COMMENT -> {
                    out.append(indentUnit.repeat(indent)).append("<!--").append(parser.getText()).append("-->\n")
                }

                XmlPullParser.PROCESSING_INSTRUCTION -> {
                    out.append(indentUnit.repeat(indent)).append("<?").append(parser.getText()).append("?>\n")
                }
            }
            event = parser.next()
        }

        return out.toString().trimEnd()
    }

    private fun escapeXml(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun highlightXml(xml: String): CharSequence {
        val span = SpannableStringBuilder(xml)
        val tagColor = MaterialColors.getColor(binding.manifestText, androidx.appcompat.R.attr.colorPrimary)
        val attributeNameColor = MaterialColors.getColor(binding.manifestText, com.google.android.material.R.attr.colorTertiary)
        val attributeValueColor = MaterialColors.getColor(binding.manifestText, com.google.android.material.R.attr.colorSecondary)
        val commentColor = MaterialColors.getColor(binding.manifestText, com.google.android.material.R.attr.colorOnSurfaceVariant)

        Regex("<\\?xml[^>]*\\?>").findAll(xml).forEach { match ->
            span.setSpan(
                ForegroundColorSpan(tagColor),
                match.range.first,
                match.range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        Regex("<\\/?[\\w:.-]+").findAll(xml).forEach { match ->
            span.setSpan(
                ForegroundColorSpan(tagColor),
                match.range.first,
                match.range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        Regex("[\\w:.-]+(?=\\s*=)").findAll(xml).forEach { match ->
            span.setSpan(
                ForegroundColorSpan(attributeNameColor),
                match.range.first,
                match.range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        Regex("\"[^\"]*\"").findAll(xml).forEach { match ->
            span.setSpan(
                ForegroundColorSpan(attributeValueColor),
                match.range.first,
                match.range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        Regex("<!--[\\s\\S]*?-->").findAll(xml).forEach { match ->
            span.setSpan(
                ForegroundColorSpan(commentColor),
                match.range.first,
                match.range.last + 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return span
    }
}
