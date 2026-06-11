package com.example.foodletest.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodletest.data.RestaurantRepository
import com.example.foodletest.model.Restaurant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

class SearchViewModel(private val repo: RestaurantRepository) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val categoryFlow = MutableStateFlow<String?>(null)

    val results: StateFlow<List<Restaurant>> =
        queryFlow.flatMapLatest { q ->
            repo.search(q, categoryFlow.value)
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun setQuery(q: String) { queryFlow.value = q }
    fun setCategory(cat: String?) { categoryFlow.value = cat }
}
