package com.example.foodletest.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.foodletest.R
import com.example.foodletest.RestaurantDetailsActivity
import com.example.foodletest.databinding.FragmentSearchBinding
import com.example.foodletest.model.Restaurant
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class SearchFragment : Fragment() {

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var prefs: android.content.SharedPreferences
    private val client = OkHttpClient()

    private lateinit var restaurantAdapter: RestaurantAdapter
    private var allRestaurants: List<Restaurant> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)


        prefs = requireContext().getSharedPreferences("search_cache", Context.MODE_PRIVATE)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        setupRecyclerView()
        setupSearchInput()
        fetchUserLocationAndLoadRestaurants()

        binding.backButton.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        return binding.root
    }


    private fun setupRecyclerView() {
        restaurantAdapter = RestaurantAdapter { restaurant ->
            val intent = Intent(requireContext(), RestaurantDetailsActivity::class.java)
            intent.putExtra("restaurant", restaurant)
            startActivity(intent)
        }

        binding.restaurantRecycler.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = restaurantAdapter
        }
    }

    private fun setupSearchInput() {
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                performSearch(s.toString())
            }
        })
    }

    // Location stuffs

    private fun isNetworkAvailable(): Boolean {
        val cm = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE)
                as android.net.ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false

        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    private fun fetchUserLocationAndLoadRestaurants() {
        val hasFine =
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
        val hasCoarse =
            ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)

        if (hasFine != PackageManager.PERMISSION_GRANTED &&
            hasCoarse != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(requireContext(), "Location permission not granted", Toast.LENGTH_SHORT).show()
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            location?.let {
                fetchNearbyRestaurants(it.latitude, it.longitude)
            } ?: Toast.makeText(requireContext(), "Could not get location", Toast.LENGTH_SHORT).show()
        }
    }


    //  Online & OFFLINE resturant getting

    private fun fetchNearbyRestaurants(lat: Double, lon: Double) {

        if (!isNetworkAvailable()) {
            loadCachedRestaurants()
            Toast.makeText(requireContext(), "Offline: Loaded saved restaurants", Toast.LENGTH_LONG).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val googleDeferred = async { fetchGooglePlaces(lat, lon) }
                val osmDeferred = async { fetchOSMPlaces(lat, lon) }

                val googleResults = googleDeferred.await()
                val osmResults = osmDeferred.await()

                // Merge Google Places with OSM cuisine
                val mergedRestaurants = googleResults.map { gRes ->
                    val match = osmResults.minByOrNull { oRes ->
                        distanceBetween(gRes.latitude, gRes.longitude, oRes.lat, oRes.lon)
                    }?.takeIf { oRes ->
                        distanceBetween(gRes.latitude, gRes.longitude, oRes.lat, oRes.lon) < 50
                    }

                    if (match != null) gRes.copy(category = match.cuisine) else gRes
                }

                saveRestaurantsToCache(mergedRestaurants)

                withContext(Dispatchers.Main) {
                    allRestaurants = mergedRestaurants
                    restaurantAdapter.submitList(mergedRestaurants)
                    binding.resultCount.text = "${mergedRestaurants.size} restaurants nearby"
                }

            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Error fetching restaurants", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }


    private fun distanceBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0]
    }

    //  OSM data
    private fun fetchOSMPlaces(lat: Double, lon: Double): List<OSMData> {
        val results = mutableListOf<OSMData>()
        try {
            val query = """
            [out:json];
            node["amenity"="restaurant"](around:1500,$lat,$lon);
            out;
        """.trimIndent()

            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")

            val request = Request.Builder()
                .url("https://overpass-api.de/api/interpreter?data=$encodedQuery")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return results
                val jsonData = response.body?.string() ?: return results
                val root = JSONObject(jsonData)
                val elements = root.optJSONArray("elements") ?: return results

                for (i in 0 until elements.length()) {
                    val elem = elements.getJSONObject(i)
                    val tags = elem.optJSONObject("tags")
                    val name = tags?.optString("name") ?: "Unnamed"
                    val cuisine = tags?.optString("cuisine") ?: "Cuisine not specified"
                    val latRes = elem.optDouble("lat", Double.NaN)
                    val lonRes = elem.optDouble("lon", Double.NaN)

                    if (!latRes.isNaN() && !lonRes.isNaN()) {
                        results.add(OSMData(name, cuisine, latRes, lonRes))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return results
    }

    // OSMData class
    data class OSMData(
        val name: String,
        val cuisine: String,
        val lat: Double,
        val lon: Double
    )


    //  Offline storage


    private fun loadCachedRestaurants() {
        val jsonString = prefs.getString("cached_restaurants", null) ?: run {
            binding.resultCount.text = "Offline: No cached data"
            return
        }

        val jsonArray = JSONArray(jsonString)
        val list = mutableListOf<Restaurant>()

        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.getJSONObject(i)

            list.add(
                Restaurant(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    category = obj.getString("category"),
                    rating = obj.getDouble("rating"),
                    address = obj.getString("address"),
                    opens = obj.getString("opens"),
                    closes = obj.getString("closes"),
                    latitude = obj.getDouble("latitude"),
                    longitude = obj.getDouble("longitude")
                )
            )
        }

        allRestaurants = list
        restaurantAdapter.submitList(list)

        binding.resultCount.text = "Offline: ${list.size} restaurants found"
    }

    private fun saveRestaurantsToCache(restaurants: List<Restaurant>) {
        val jsonArray = JSONArray()

        for (r in restaurants) {
            jsonArray.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("category", r.category)
                    .put("rating", r.rating)
                    .put("address", r.address)
                    .put("opens", r.opens)
                    .put("closes", r.closes)
                    .put("latitude", r.latitude)
                    .put("longitude", r.longitude)
            )
        }

        prefs.edit().putString("cached_restaurants", jsonArray.toString()).apply()
    }


    //  Google API uses

    private fun fetchGooglePlaces(lat: Double, lon: Double): List<Restaurant> {
        val apiKey = getString(R.string.google_maps_key)
        val results = mutableListOf<Restaurant>()

        val url =
            "https://maps.googleapis.com/maps/api/place/nearbysearch/json?location=$lat,$lon&radius=1500&type=restaurant&key=$apiKey"

        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->

            val jsonData = response.body?.string() ?: return results
            if (!jsonData.trim().startsWith("{")) return results

            try {
                val arr = JSONObject(jsonData).getJSONArray("results")

                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)

                    // PHOTO
                    var photoUrl = ""
                    val photosArray = obj.optJSONArray("photos")
                    if (photosArray != null && photosArray.length() > 0) {
                        val firstPhoto = photosArray.getJSONObject(0)
                        val photoRef = firstPhoto.optString("photo_reference")
                        if (photoRef.isNotEmpty()) {
                            photoUrl =
                                "https://maps.googleapis.com/maps/api/place/photo?maxwidth=500&photo_reference=$photoRef&key=$apiKey"
                        }
                    }

                    val name = obj.optString("name", "Unnamed Restaurant")
                    val rating = obj.optDouble("rating", 0.0)
                    val placeId = obj.optString("place_id", "")
                    val loc = obj.getJSONObject("geometry").getJSONObject("location")
                    val address = obj.optString("vicinity", "Address unavailable")
                    val (opens, closes) = fetchOpeningHours(placeId, apiKey)

                    results.add(
                        Restaurant(
                            id = placeId,
                            name = name,
                            category = "Cuisine not specified 🍽️",
                            rating = rating,
                            address = address,
                            opens = opens,
                            closes = closes,
                            latitude = loc.getDouble("lat"),
                            longitude = loc.getDouble("lng"),
                            photoUrl = photoUrl //
                        )
                    )
                }


            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return results
    }

    private fun fetchOpeningHours(placeId: String, apiKey: String): Pair<String, String> {
        val url =
            "https://maps.googleapis.com/maps/api/place/details/json?place_id=$placeId&fields=opening_hours&key=$apiKey"

        val request = Request.Builder().url(url).build()

        client.newCall(request).execute().use { response ->

            val jsonData = response.body?.string() ?: return "" to ""

            try {
                val obj = JSONObject(jsonData)
                val result = obj.optJSONObject("result") ?: return "" to ""
                val openingHours = result.optJSONObject("opening_hours") ?: return "" to ""
                val periods = openingHours.optJSONArray("periods") ?: return "" to ""

                if (periods.length() > 0) {
                    val today = periods.getJSONObject(0)
                    val open = today.optJSONObject("open")?.optString("time") ?: ""
                    val close = today.optJSONObject("close")?.optString("time") ?: ""

                    if (open.isNotEmpty() && close.isNotEmpty()) {
                        return formatTime(open) to formatTime(close)
                    }
                }

            } catch (_: Exception) {
            }
        }
        return "" to ""
    }

    private fun formatTime(time: String): String {
        return try {
            val hours = time.substring(0, 2).toInt()
            val minutes = time.substring(2, 4).toInt()
            val ampm = if (hours >= 12) "PM" else "AM"
            val displayHour = if (hours % 12 == 0) 12 else hours % 12
            "%02d:%02d %s".format(displayHour, minutes, ampm)
        } catch (e: Exception) {
            "N/A"
        }
    }

    //  the actual resturant search


    private fun performSearch(query: String) {
        val searchQuery = query.trim()

        val filtered = if (searchQuery.isEmpty()) allRestaurants else
            allRestaurants.filter {
                it.name.contains(searchQuery, true) ||
                        it.category.contains(searchQuery, true) ||
                        it.address.contains(searchQuery, true)
            }

        restaurantAdapter.submitList(filtered)

        binding.resultCount.text =
            if (filtered.isEmpty()) "No results found"
            else "${filtered.size} restaurants found"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
