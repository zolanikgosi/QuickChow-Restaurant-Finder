package com.example.foodletest.ui

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.foodletest.R
import com.example.foodletest.model.Post
import com.example.foodletest.model.Restaurant
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class PostsFeedFragment : Fragment() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var postsRecyclerView: RecyclerView
    private lateinit var addPostButton: FloatingActionButton
    private lateinit var postsAdapter: PostsAdapter
    private val postsList = mutableListOf<Post>()
    private val restaurantsList = mutableListOf<Restaurant>()
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private val client = OkHttpClient()
    private val coroutineScope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_posts_feed, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance().reference
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        setupViews(view)
        loadPosts()
        loadRestaurantsFromAPI() // Load real restaurants from API
    }

    private fun setupViews(view: View) {
        postsRecyclerView = view.findViewById(R.id.posts_recycler_view)
        addPostButton = view.findViewById(R.id.add_post_button)

        postsAdapter = PostsAdapter(postsList)
        postsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = postsAdapter
            setBackgroundColor(resources.getColor(android.R.color.white, null))
        }

        addPostButton.setOnClickListener {
            showRestaurantSelectionDialog()
        }
    }

    private fun showRestaurantSelectionDialog() {
        if (restaurantsList.isEmpty()) {
            AlertDialog.Builder(requireContext())
                .setTitle("No Restaurants")
                .setMessage("Please wait while we load nearby restaurants, or add a post from a restaurant's details page.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val restaurantNames = restaurantsList.map { it.name }.toTypedArray()

        AlertDialog.Builder(requireContext())
            .setTitle("Select Restaurant")
            .setItems(restaurantNames) { _, which ->
                val selectedRestaurant = restaurantsList[which]
                showAddPostDialog(selectedRestaurant)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddPostDialog(restaurant: Restaurant) {
        val dialog = AddPostFragment.newInstance(restaurant)
        dialog.show(parentFragmentManager, "AddPostFragment")
    }

    private fun loadPosts() {
        database.child("posts")
            .orderByChild("timestamp")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    postsList.clear()
                    for (postSnapshot in snapshot.children) {
                        val post = postSnapshot.getValue(Post::class.java)
                        post?.let { postsList.add(it) }
                    }
                    // Sort by timestamp (newest first)
                    postsList.sortByDescending { it.timestamp }
                    postsAdapter.notifyDataSetChanged()
                }

                override fun onCancelled(error: DatabaseError) {
                    // Handle error
                }
            })
    }

    private fun loadRestaurantsFromAPI() {
        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1001)
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            location?.let {
                coroutineScope.launch {
                    fetchNearbyRestaurants(it.latitude, it.longitude)
                }
            } ?: run {
                // If location is null, show message
                AlertDialog.Builder(requireContext())
                    .setTitle("Location Unavailable")
                    .setMessage("Could not get your current location. Please try again.")
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    private suspend fun fetchNearbyRestaurants(lat: Double, lon: Double) {
        val apiKey = getString(R.string.google_maps_key)
        val restaurants = fetchGooglePlaces(lat, lon, apiKey)

        restaurantsList.clear()
        restaurantsList.addAll(restaurants)
    }

    private suspend fun fetchGooglePlaces(lat: Double, lon: Double, apiKey: String): List<Restaurant> {
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            val results = mutableListOf<Restaurant>()
            val url =
                "https://maps.googleapis.com/maps/api/place/nearbysearch/json?location=$lat,$lon&radius=1500&type=restaurant&key=$apiKey"

            try {
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { response ->
                    val jsonData = response.body?.string() ?: return@withContext results

                    // Defensive check
                    if (!jsonData.trim().startsWith("{")) {
                        return@withContext results
                    }

                    try {
                        val arr = JSONObject(jsonData).getJSONArray("results")
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val name = obj.optString("name", "Unnamed Restaurant")
                            val rating = obj.optDouble("rating", 0.0)
                            val placeId = obj.optString("place_id", "")
                            val loc = obj.getJSONObject("geometry").getJSONObject("location")
                            val address = obj.optString("vicinity", "Address unavailable")

                            // Get category from types array
                            val category = if (obj.has("types")) {
                                val types = obj.getJSONArray("types")
                                if (types.length() > 0) {
                                    types.getString(0).replace("_", " ").replaceFirstChar { it.uppercase() }
                                } else {
                                    "Restaurant"
                                }
                            } else {
                                "Restaurant"
                            }

                            // Get opening hours
                            val (opens, closes) = fetchOpeningHours(placeId, apiKey)

                            results.add(
                                Restaurant(
                                    id = placeId,
                                    name = name,
                                    category = category,
                                    rating = rating,
                                    address = address,
                                    opens = opens,
                                    closes = closes,
                                    latitude = loc.getDouble("lat"),
                                    longitude = loc.getDouble("lng")
                                )
                            )
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            return@withContext results
        }
    }

    private fun fetchOpeningHours(placeId: String, apiKey: String): Pair<String, String> {
        val url =
            "https://maps.googleapis.com/maps/api/place/details/json?place_id=$placeId&fields=opening_hours&key=$apiKey"

        return try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                val jsonData = response.body?.string() ?: return "Time not specified" to "Time not specified"
                try {
                    val obj = JSONObject(jsonData)
                    val result = obj.optJSONObject("result") ?: return "Time not specified" to "Time not specified"
                    val openingHours = result.optJSONObject("opening_hours") ?: return "Time not specified" to "Time not specified"
                    val periods = openingHours.optJSONArray("periods") ?: return "Time not specified" to "Time not specified"

                    if (periods.length() > 0) {
                        val today = periods.optJSONObject(0)
                        val open = today?.optJSONObject("open")?.optString("time") ?: ""
                        val close = today?.optJSONObject("close")?.optString("time") ?: ""
                        if (open.isNotEmpty() && close.isNotEmpty()) {
                            return "${formatTime(open)}" to "${formatTime(close)}"
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                return "Time not specified" to "Time not specified"
            }
        } catch (e: Exception) {
            "Time not specified" to "Time not specified"
        }
    }

    private fun formatTime(time: String): String {
        return try {
            val hours = time.substring(0, 2).toInt()
            val minutes = time.substring(2, 4).toInt()
            val ampm = if (hours >= 12) "PM" else "AM"
            val displayHour = if (hours % 12 == 0) 12 else hours % 12
            String.format("%02d:%02d %s", displayHour, minutes, ampm)
        } catch (e: Exception) {
            "Time not specified"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            loadRestaurantsFromAPI()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        coroutineScope.cancel()
    }
}