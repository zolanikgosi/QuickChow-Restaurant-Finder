package com.example.foodletest.ui

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.example.foodletest.model.Restaurant

class MapSearchSharedViewModel : ViewModel() {

    private val _query = MutableLiveData("")
    val query: LiveData<String> = _query

    private val _selectedCategory = MutableLiveData<String?>(null)
    val selectedCategory: LiveData<String?> = _selectedCategory

    private val _filtered = MutableLiveData<List<Restaurant>?>(null)
    val filtered: LiveData<List<Restaurant>?> = _filtered

    private val _searchActive = MutableLiveData(false)
    val searchActive: LiveData<Boolean> = _searchActive

    fun setQuery(q: String) {
        _query.value = q
        updateSearchActive()
    }

    fun setSelectedCategory(category: String?) {
        _selectedCategory.value = category
        updateSearchActive()
    }

    // MAKE SURE THIS METHOD NAME MATCHES
    fun setFilteredResults(list: List<Restaurant>) {
        _filtered.value = list
    }

    fun clearFilters() {
        _query.value = ""
        _selectedCategory.value = null
        _filtered.value = null
        _searchActive.value = false
    }

    private fun updateSearchActive() {
        _searchActive.value = _query.value?.isNotBlank() == true || _selectedCategory.value != null
    }
}