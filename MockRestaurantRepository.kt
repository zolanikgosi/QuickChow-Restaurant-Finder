package com.example.foodletest.data

import android.content.Context
import com.example.foodletest.model.Restaurant
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray

class MockRestaurantRepository(
    private val context: Context
) : RestaurantRepository {

    @Volatile
    private var cache: List<Restaurant>? = null

    private val sharedPrefs = context.getSharedPreferences("favorites_prefs", Context.MODE_PRIVATE)
    private val firebaseAuth = FirebaseAuth.getInstance()
    private val database = FirebaseDatabase.getInstance().reference.child("favourites")

    private suspend fun loadAll(): List<Restaurant> = withContext(Dispatchers.IO) {
        cache?.let { return@withContext it }

        val loaded = try {
            val json = context.assets.open("restaurants.json")
                .bufferedReader()
                .use { it.readText() }

            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        Restaurant(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            address = o.optString("address"),
                            category = o.optString("category"),
                            rating = o.optDouble("rating", 0.0),
                            opens = o.optString("opens"),
                            closes = o.optString("closes"),
                            latitude = o.optDouble("latitude", 0.0),
                            longitude = o.optDouble("longitude", 0.0)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // Return some default restaurants if the JSON file is not found
            listOf(
                Restaurant(
                    id = "1",
                    name = "Sample Restaurant",
                    category = "International",
                    rating = 4.5,
                    address = "123 Main Street",
                    opens = "09:00",
                    closes = "22:00",
                    latitude = 0.0,
                    longitude = 0.0
                )
            )
        }

        cache = loaded
        loaded
    }

    override fun getAll(): Flow<List<Restaurant>> = flow {
        emit(loadAll())
    }.flowOn(Dispatchers.IO)

    override fun search(query: String, category: String?): Flow<List<Restaurant>> = flow {
        val all = loadAll()
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        val cat = category?.trim().orEmpty()

        fun matchesText(r: Restaurant) = terms.all { t ->
            r.name.contains(t, ignoreCase = true) ||
                    r.category.contains(t, ignoreCase = true) ||
                    r.address.contains(t, ignoreCase = true)
        }

        fun matchesCategory(r: Restaurant) = cat.isBlank() || r.category.contains(cat, ignoreCase = true)

        val filtered = all.asSequence()
            .filter { r -> matchesText(r) && matchesCategory(r) }
            .sortedByDescending { it.rating }
            .toList()

        emit(filtered)
    }.flowOn(Dispatchers.Default)

    // ---- Favorites logic ----
    fun toggleFavorite(restaurant: Restaurant): Boolean {
        val current = getFavorites().toMutableSet()
        val added = if (current.contains(restaurant.id)) {
            current.remove(restaurant.id)
            removeFromFirebase(restaurant)
            false
        } else {
            current.add(restaurant.id)
            addToFirebase(restaurant)
            true
        }
        sharedPrefs.edit().putStringSet("favorites", current).apply()
        return added
    }

    fun getFavorites(): Set<String> =
        sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()

    fun getFavoriteRestaurants(): List<Restaurant> =
        cache?.filter { getFavorites().contains(it.id) } ?: emptyList()

    private fun addToFirebase(restaurant: Restaurant) {
        firebaseAuth.currentUser?.uid?.let { uid ->
            database.child(uid).child(restaurant.id).setValue(restaurant)
        }
    }

    private fun removeFromFirebase(restaurant: Restaurant) {
        firebaseAuth.currentUser?.uid?.let { uid ->
            database.child(uid).child(restaurant.id).removeValue()
        }
    }
}