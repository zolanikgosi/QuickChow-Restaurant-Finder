package com.example.foodletest.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RatingBar
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.foodletest.R
import com.google.android.libraries.places.api.net.PlacesClient
import com.example.foodletest.databinding.FragmentRestaurantsBinding
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.libraries.places.api.Places
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class RestaurantsFragment : Fragment(), OnMapReadyCallback {

    private var _binding: FragmentRestaurantsBinding? = null
    private val binding get() = _binding!!
    private val sharedVm: MapSearchSharedViewModel by activityViewModels()

    private lateinit var googleMap: GoogleMap
    private lateinit var placesClient: PlacesClient
    private val client = OkHttpClient()
    private val markers = mutableListOf<Marker>()

    data class RestaurantData(
        val name: String,
        val cuisine: String,
        val rating: Float,
        val lat: Double,
        val lon: Double,
        val placeId: String,
        val photoUrl: String? =null
    )

    data class OSMData(
        val name: String,
        val cuisine: String,
        val lat: Double,
        val lon: Double
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRestaurantsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Initialize Google Places
        if (!Places.isInitialized()) {
            Places.initialize(requireContext(), getString(R.string.google_maps_key))
        }
        placesClient = Places.createClient(requireContext())

        binding.tryAgainButton.setOnClickListener {
            if (isNetworkAvailable()) {
                hideNoInternetFrame()
                fetchUserLocationAndRestaurants()
            } else {
                showNoInternetFrame()
            }
        }

        setupMap()
        setupClickListeners()
    }

    private fun setupMap() {
        val mapFragment = childFragmentManager.findFragmentById(R.id.map) as? SupportMapFragment
        mapFragment?.getMapAsync(this)
    }

    private fun setupClickListeners() {
        binding.searchCard.setOnClickListener { switchToSearchFragment() }
        binding.locationFab.setOnClickListener { fetchUserLocationAndRestaurants() }
    }

    private fun switchToSearchFragment() {
        val bottomNav = requireActivity().findViewById<BottomNavigationView>(R.id.bottom_navigation)
        bottomNav.selectedItemId = R.id.nav_search
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap.uiSettings.isZoomControlsEnabled = true
        googleMap.uiSettings.isCompassEnabled = true
        googleMap.uiSettings.isMapToolbarEnabled = true

        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            googleMap.isMyLocationEnabled = true
            fetchUserLocationAndRestaurants()
        } else {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1001)
        }

        googleMap.setInfoWindowAdapter(object : GoogleMap.InfoWindowAdapter {
            override fun getInfoContents(marker: Marker): View? {
                val data = marker.tag as? RestaurantData ?: return null
                val infoView = layoutInflater.inflate(R.layout.custom_info_window, null)

                val title = infoView.findViewById<TextView>(R.id.title)
                val cuisineText = infoView.findViewById<TextView>(R.id.cuisine_text)
                val image = infoView.findViewById<ImageView>(R.id.image)
                val ratingBar = infoView.findViewById<RatingBar>(R.id.rating_bar)

                title.text = data.name
                cuisineText.text = if (data.cuisine != "Unknown Cuisine") {
                    "Cuisine: ${data.cuisine.replaceFirstChar { it.uppercase() }}"
                } else {
                    "Cuisine info unavailable"
                }

                if (data.rating > 0f) {
                    ratingBar.rating = data.rating
                    ratingBar.visibility = View.VISIBLE
                } else {
                    ratingBar.visibility = View.GONE
                }

                if (!data.photoUrl.isNullOrEmpty()) {
                    Glide.with(requireContext())
                        .load(data.photoUrl)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .placeholder(R.drawable.placeholder)
                        .error(R.drawable.placeholder)
                        .into(image)
                } else {
                    image.setImageResource(R.drawable.placeholder)
                }

                return infoView
            }

            override fun getInfoWindow(marker: Marker): View? = null
        })
    }

    private fun fetchUserLocationAndRestaurants() {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        if (ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1001)
            return
        }

        if (!isNetworkAvailable()) {
            showNoInternetFrame()
            return
        }


        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let {
                val userLatLng = LatLng(it.latitude, it.longitude)
                googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(userLatLng, 15f))
                fetchNearbyRestaurants(it.latitude, it.longitude)
            }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as android.net.ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun showNoInternetFrame() {
        binding.noInternetFrame.visibility = View.VISIBLE
    }

    private fun hideNoInternetFrame() {
        binding.noInternetFrame.visibility = View.GONE
    }

    private fun fetchNearbyRestaurants(lat: Double, lon: Double) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val googleDeferred = async { fetchGooglePlaces(lat, lon) }
                val osmDeferred = async { fetchOSMPlaces(lat, lon) }

                val googleResults = googleDeferred.await()
                val osmResults = osmDeferred.await()

                // data merge of results
                val merged = googleResults.map { gRes ->
                    val match = osmResults.minByOrNull { oRes ->
                        distanceBetween(gRes.lat, gRes.lon, oRes.lat, oRes.lon)
                    }?.takeIf { oRes ->
                        distanceBetween(gRes.lat, gRes.lon, oRes.lat, oRes.lon) < 50
                    }

                    if (match != null) gRes.copy(cuisine = match.cuisine) else gRes
                }

                withContext(Dispatchers.Main) {
                    updateMapMarkers(merged)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    println("❌ Error fetching restaurants: ${e.message}")
                }
            }
        }
    }

    private fun distanceBetween(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0]
    }


    private fun updateMapMarkers(restaurants: List<RestaurantData>) {
        markers.forEach { it.remove() }
        markers.clear()

        for (restaurant in restaurants) {
            restaurant.photoUrl?.let { url ->
                Glide.with(requireContext()).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .preload()
            }

            val marker = googleMap.addMarker(
                MarkerOptions()
                    .position(LatLng(restaurant.lat, restaurant.lon))
                    .title(restaurant.name)
                    .snippet("${restaurant.cuisine} • ⭐ ${restaurant.rating}")
            )
            marker?.tag = restaurant
            if (marker != null) markers.add(marker)
        }
    }

    private fun fetchGooglePlaces(lat: Double, lon: Double): List<RestaurantData> {
        val results = mutableListOf<RestaurantData>()
        val apiKey = getString(R.string.google_maps_key)
        val url =
            "https://maps.googleapis.com/maps/api/place/nearbysearch/json?location=$lat,$lon&radius=1500&type=restaurant&key=$apiKey"

        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            val jsonData = response.body?.string() ?: return results
            val arr = JSONObject(jsonData).getJSONArray("results")

            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name", "Unnamed Restaurant")
                val rating = obj.optDouble("rating", 0.0).toFloat()
                val placeId = obj.optString("place_id", "")
                val loc = obj.getJSONObject("geometry").getJSONObject("location")

                var photoUrl: String? = null
                if (obj.has("photos")) {
                    val photoRef = obj.getJSONArray("photos")
                        .optJSONObject(0)?.optString("photo_reference")
                    if (photoRef != null) {
                        photoUrl =
                            "https://maps.googleapis.com/maps/api/place/photo?maxwidth=300&photoreference=$photoRef&key=$apiKey"
                    }
                }

                results.add(
                    RestaurantData(
                        name,
                        "Unknown Cuisine",
                        rating,
                        loc.getDouble("lat"),
                        loc.getDouble("lng"),
                        placeId,
                        photoUrl
                    )
                )
            }
        }
        return results
    }

    private fun fetchOSMPlaces(lat: Double, lon: Double): List<OSMData> {
        val results = mutableListOf<OSMData>()
        try {
            // Properly URL-encode the query and ensure JSON format
            val query = """
            [out:json];
            node["amenity"="restaurant"](around:1500,$lat,$lon);
            out;
        """.trimIndent()

            // Encode query safely for URL
            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")

            val request = Request.Builder()
                .url("https://overpass-api.de/api/interpreter?data=$encodedQuery")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    println("⚠️ OSM request failed: ${response.code}")
                    return results
                }

                val jsonData = response.body?.string()
                if (jsonData.isNullOrBlank()) {
                    println("⚠️ OSM returned empty response")
                    return results
                }

                val root = JSONObject(jsonData)
                if (!root.has("elements")) {
                    println("⚠️ OSM response missing 'elements'")
                    return results
                }

                val elements = root.getJSONArray("elements")
                for (i in 0 until elements.length()) {
                    val elem = elements.getJSONObject(i)
                    val tags = elem.optJSONObject("tags")
                    val name = tags?.optString("name") ?: "Unnamed"
                    val cuisine = tags?.optString("cuisine") ?: "Unknown Cuisine"
                    val latRes = elem.optDouble("lat", Double.NaN)
                    val lonRes = elem.optDouble("lon", Double.NaN)

                    if (!latRes.isNaN() && !lonRes.isNaN()) {
                        results.add(OSMData(name, cuisine, latRes, lonRes))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            println("❌ Error fetching OSM data: ${e.message}")
        }

        return results
    }
}