package com.example.foodletest.data

import com.example.foodletest.model.Restaurant
import kotlinx.coroutines.flow.Flow

interface RestaurantRepository {
    fun search(query: String, category: String? = null): Flow<List<Restaurant>>
    fun getAll(): Flow<List<Restaurant>>
}
