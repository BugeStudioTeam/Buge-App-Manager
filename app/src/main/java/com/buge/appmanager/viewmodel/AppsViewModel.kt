// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Buge Studio

package com.buge.appmanager.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.buge.appmanager.data.AppRepository
import com.buge.appmanager.model.AppFilter
import com.buge.appmanager.model.AppInfo
import com.buge.appmanager.model.AppSortOrder
import com.buge.appmanager.util.LogManager
import com.buge.appmanager.util.PreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class AppsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application)

    private val _apps = MutableLiveData<List<AppInfo>>()
    val apps: LiveData<List<AppInfo>> = _apps

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    private var loadJob: Job? = null
    private var loadSignature: String? = null

    var currentFilter = AppFilter.ALL
    var currentSort = AppSortOrder.NAME
    var searchQuery = ""

    // Fuck: Save sort order persistently
    private val SORT_PREF_KEY = "app_sort_order"

    init {
        // Fuck: Restore sort order from preferences
        currentSort = loadSortOrder()
        loadApps()
    }

    private fun loadSortOrder(): AppSortOrder {
        val prefs = getApplication<Application>().getSharedPreferences("app_preferences", Application.MODE_PRIVATE)
        val sortName = prefs.getString(SORT_PREF_KEY, AppSortOrder.NAME.name) ?: AppSortOrder.NAME.name
        return try {
            AppSortOrder.valueOf(sortName)
        } catch (e: Exception) {
            AppSortOrder.NAME
        }
    }

    private fun saveSortOrder() {
        val prefs = getApplication<Application>().getSharedPreferences("app_preferences", Application.MODE_PRIVATE)
        prefs.edit().putString(SORT_PREF_KEY, currentSort.name).apply()
    }

    fun loadApps() {
        val showDisabledApps = PreferencesManager.getShowDisabledApps(getApplication())
        val signature = "$currentFilter|$currentSort|$searchQuery|$showDisabledApps"
        if (loadJob?.isActive == true && loadSignature == signature) {
            return
        }
        loadJob?.cancel()
        loadSignature = signature
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                val result = repository.getInstalledApps(currentFilter, currentSort, searchQuery, true, showDisabledApps)
                _apps.value = result
                LogManager.info(getApplication(), "Apps loaded", "Count: ${result.size}, Filter: $currentFilter, Sort: $currentSort, Search: $searchQuery")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message
                LogManager.error(getApplication(), "Failed to load apps", e.message)
            } finally {
                if (loadSignature == signature) {
                    loadSignature = null
                    _isLoading.value = false
                }
            }
        }
    }

    fun setFilter(filter: AppFilter) {
        currentFilter = filter
        loadApps()
    }

    fun setSort(sort: AppSortOrder) {
        currentSort = sort
        saveSortOrder()  // Fuck: Persist sort order
        loadApps()
    }

    fun setSearch(query: String) {
        searchQuery = query
        loadApps()
    }

    // Fuck: Reset to default state when fragment is recreated
    fun resetToDefaultState() {
        // Keep the current sort from preferences, but reset filter and search
        currentFilter = AppFilter.ALL
        searchQuery = ""
        // Fuck: Reload sort from preferences in case it was changed elsewhere
        currentSort = loadSortOrder()
        loadApps()
    }
}